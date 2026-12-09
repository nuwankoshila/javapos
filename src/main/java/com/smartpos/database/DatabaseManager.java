package com.smartpos.database;

import com.smartpos.utilities.AppConfig;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.sql.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Central database manager.
 *
 * <p>Provides connections from either:
 * <ul>
 *   <li>PostgreSQL (primary – shared across all terminals via LAN)</li>
 *   <li>SQLite   (fallback – local emergency offline mode per terminal)</li>
 * </ul>
 *
 * <p>The POS never blocks checkout because of database unavailability;
 * if PostgreSQL is unreachable, it transparently falls back to SQLite.
 */
public final class DatabaseManager {

    private static final Logger log = LoggerFactory.getLogger(DatabaseManager.class);

    private static HikariDataSource pgDataSource;
    private static final AtomicBoolean pgAvailable  = new AtomicBoolean(false);
    private static final AtomicBoolean initialized  = new AtomicBoolean(false);

    private DatabaseManager() {}

    // ── Initialisation ─────────────────────────────────────────────────────────

    public static synchronized void initialize() {
        if (initialized.get()) return;

        // 1. Try PostgreSQL
        initPostgres();

        // 2. Always initialize SQLite as fallback / offline cache
        initSQLite();

        initialized.set(true);
    }

    private static void initPostgres() {
        try {
            HikariConfig cfg = new HikariConfig();
            cfg.setJdbcUrl(String.format(
                "jdbc:postgresql://%s:%d/%s",
                AppConfig.getPgHost(), AppConfig.getPgPort(), AppConfig.getPgDatabase()
            ));
            cfg.setUsername(AppConfig.getPgUser());
            cfg.setPassword(AppConfig.getPgPassword());
            cfg.setMinimumIdle(AppConfig.getPgPoolMin());
            cfg.setMaximumPoolSize(AppConfig.getPgPoolMax());
            cfg.setConnectionTimeout(AppConfig.getPgTimeout());
            cfg.setIdleTimeout(600_000);
            cfg.setMaxLifetime(1_800_000);
            cfg.setPoolName("SmartPOS-PG");
            cfg.addDataSourceProperty("cachePrepStmts", "true");
            cfg.addDataSourceProperty("prepStmtCacheSize", "250");
            cfg.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
            cfg.addDataSourceProperty("useServerPrepStmts", "true");

            pgDataSource = new HikariDataSource(cfg);

            // Test connection
            try (Connection c = pgDataSource.getConnection();
                 Statement  s = c.createStatement()) {
                s.execute("SELECT 1");
            }
            pgAvailable.set(true);
            log.info("PostgreSQL connected: {}:{}/{}",
                AppConfig.getPgHost(), AppConfig.getPgPort(), AppConfig.getPgDatabase());

        } catch (Exception e) {
            pgAvailable.set(false);
            log.warn("PostgreSQL unavailable – will use SQLite fallback. Reason: {}", e.getMessage());
        }
    }

    private static void initSQLite() {
        try {
            String path = AppConfig.getSqlitePath();
            File dir = new File(path).getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();

            Class.forName("org.sqlite.JDBC");
            try (Connection c = getSQLiteConnection()) {
                SQLiteSchemaManager.createSchema(c);
            }
            log.info("SQLite initialized: {}", path);
        } catch (Exception e) {
            log.error("SQLite initialization failed", e);
        }
    }

    // ── Connection Acquisition ──────────────────────────────────────────────────

    /**
     * Returns the best available connection.
     * Prefers PostgreSQL; falls back to SQLite transparently.
     */
    public static Connection getConnection() throws SQLException {
        if (pgAvailable.get() && pgDataSource != null) {
            try {
                Connection c = pgDataSource.getConnection();
                pgAvailable.set(true);
                return c;
            } catch (SQLException e) {
                pgAvailable.set(false);
                log.warn("PostgreSQL connection failed – switching to SQLite: {}", e.getMessage());
            }
        }
        return getSQLiteConnection();
    }

    public static Connection getPostgresConnection() throws SQLException {
        if (pgDataSource == null) throw new SQLException("PostgreSQL not configured");
        return pgDataSource.getConnection();
    }

    public static Connection getSQLiteConnection() throws SQLException {
        return DriverManager.getConnection(
            "jdbc:sqlite:" + AppConfig.getSqlitePath() +
            "?journal_mode=WAL&synchronous=NORMAL&foreign_keys=ON"
        );
    }

    // ── Status ──────────────────────────────────────────────────────────────────

    public static boolean isPostgresAvailable() { return pgAvailable.get(); }

    /**
     * Re-test PostgreSQL connectivity (called by connectivity monitor thread).
     */
    public static void recheckPostgres() {
        if (pgDataSource == null) {
            initPostgres();
            return;
        }
        try (Connection c = pgDataSource.getConnection();
             Statement s  = c.createStatement()) {
            s.execute("SELECT 1");
            if (!pgAvailable.get()) {
                pgAvailable.set(true);
                log.info("PostgreSQL reconnected");
            }
        } catch (Exception e) {
            if (pgAvailable.get()) {
                pgAvailable.set(false);
                log.warn("PostgreSQL lost: {}", e.getMessage());
            }
        }
    }

    // ── Utility helpers ─────────────────────────────────────────────────────────

    public static void closeQuietly(AutoCloseable... resources) {
        for (AutoCloseable r : resources) {
            if (r != null) {
                try { r.close(); } catch (Exception e) { /* ignore */ }
            }
        }
    }

    /** Execute within a transaction; rolls back on exception. */
    @FunctionalInterface
    public interface TransactionBlock {
        void execute(Connection c) throws Exception;
    }

    public static void inTransaction(TransactionBlock block) throws Exception {
        try (Connection c = getConnection()) {
            c.setAutoCommit(false);
            try {
                block.execute(c);
                c.commit();
            } catch (Exception e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        }
    }

    // ── Shutdown ────────────────────────────────────────────────────────────────

    public static void shutdown() {
        if (pgDataSource != null && !pgDataSource.isClosed()) {
            pgDataSource.close();
            log.info("PostgreSQL connection pool closed");
        }
    }
}
