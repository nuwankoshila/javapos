package com.smartpos.database;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Creates and maintains the SQLite schema used for offline / emergency operation.
 * Mirrors the core PostgreSQL tables needed to continue selling when the LAN is down.
 */
public final class SQLiteSchemaManager {

    private static final Logger log = LoggerFactory.getLogger(SQLiteSchemaManager.class);

    private SQLiteSchemaManager() {}

    public static void createSchema(Connection c) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.execute("PRAGMA journal_mode = WAL");
            s.execute("PRAGMA foreign_keys = ON");

            // Products cache
            s.execute("""
                CREATE TABLE IF NOT EXISTS products (
                    id              TEXT PRIMARY KEY,
                    name            TEXT NOT NULL,
                    code            TEXT,
                    barcode         TEXT,
                    category_id     INTEGER,
                    unit            TEXT DEFAULT 'pcs',
                    purchase_price  REAL DEFAULT 0,
                    selling_price   REAL NOT NULL,
                    tax_rate        REAL DEFAULT 0,
                    stock_quantity  REAL DEFAULT 0,
                    min_stock_level REAL DEFAULT 0,
                    is_active       INTEGER DEFAULT 1,
                    track_stock     INTEGER DEFAULT 1,
                    allow_negative_stock INTEGER DEFAULT 0,
                    barcode_generated    INTEGER DEFAULT 0,
                    updated_at      TEXT
                )""");

            s.execute("CREATE INDEX IF NOT EXISTS idx_sqlite_products_barcode ON products(barcode)");
            s.execute("CREATE INDEX IF NOT EXISTS idx_sqlite_products_name    ON products(LOWER(name))");

            // Categories cache
            s.execute("""
                CREATE TABLE IF NOT EXISTS categories (
                    id      INTEGER PRIMARY KEY,
                    name    TEXT NOT NULL,
                    color   TEXT DEFAULT '#3498DB',
                    is_active INTEGER DEFAULT 1
                )""");

            // Offline sales
            s.execute("""
                CREATE TABLE IF NOT EXISTS sales (
                    id              TEXT PRIMARY KEY,
                    sale_no         TEXT UNIQUE NOT NULL,
                    terminal_id     TEXT NOT NULL,
                    cashier_id      TEXT NOT NULL,
                    cashier_name    TEXT,
                    customer_id     TEXT,
                    customer_name   TEXT,
                    sale_date       TEXT NOT NULL,
                    sale_time       TEXT NOT NULL,
                    subtotal        REAL NOT NULL DEFAULT 0,
                    tax_amount      REAL DEFAULT 0,
                    discount_amount REAL DEFAULT 0,
                    total_amount    REAL NOT NULL DEFAULT 0,
                    paid_amount     REAL DEFAULT 0,
                    change_amount   REAL DEFAULT 0,
                    profit_amount   REAL DEFAULT 0,
                    status          TEXT DEFAULT 'COMPLETED',
                    is_offline_sale INTEGER DEFAULT 1,
                    created_at      TEXT,
                    synced_at       TEXT
                )""");

            s.execute("CREATE INDEX IF NOT EXISTS idx_sqlite_sales_date    ON sales(sale_date)");
            s.execute("CREATE INDEX IF NOT EXISTS idx_sqlite_sales_synced  ON sales(synced_at) WHERE synced_at IS NULL");

            // Offline sale items
            s.execute("""
                CREATE TABLE IF NOT EXISTS sale_items (
                    id              TEXT PRIMARY KEY,
                    sale_id         TEXT NOT NULL REFERENCES sales(id) ON DELETE CASCADE,
                    product_id      TEXT NOT NULL,
                    product_name    TEXT NOT NULL,
                    barcode         TEXT,
                    unit            TEXT,
                    quantity        REAL NOT NULL,
                    unit_price      REAL NOT NULL,
                    purchase_price  REAL DEFAULT 0,
                    discount_pct    REAL DEFAULT 0,
                    discount_amount REAL DEFAULT 0,
                    tax_rate        REAL DEFAULT 0,
                    tax_amount      REAL DEFAULT 0,
                    subtotal        REAL NOT NULL,
                    profit_amount   REAL DEFAULT 0
                )""");

            // Offline payments
            s.execute("""
                CREATE TABLE IF NOT EXISTS payments (
                    id              TEXT PRIMARY KEY,
                    sale_id         TEXT NOT NULL REFERENCES sales(id) ON DELETE CASCADE,
                    payment_method  TEXT NOT NULL,
                    amount          REAL NOT NULL,
                    reference_no    TEXT,
                    created_at      TEXT
                )""");

            // Sync queue (offline records waiting to be pushed to PostgreSQL)
            s.execute("""
                CREATE TABLE IF NOT EXISTS sync_queue (
                    id              TEXT PRIMARY KEY,
                    entity_type     TEXT NOT NULL,
                    entity_id       TEXT NOT NULL,
                    operation       TEXT NOT NULL,
                    payload         TEXT,
                    idempotency_key TEXT UNIQUE NOT NULL,
                    created_at      TEXT,
                    retry_count     INTEGER DEFAULT 0,
                    last_attempt    TEXT,
                    status          TEXT DEFAULT 'PENDING',
                    error_message   TEXT
                )""");

            s.execute("CREATE INDEX IF NOT EXISTS idx_sqlite_sync_status ON sync_queue(status)");

            // User cache (for offline login)
            s.execute("""
                CREATE TABLE IF NOT EXISTS users (
                    id            TEXT PRIMARY KEY,
                    username      TEXT UNIQUE NOT NULL,
                    password_hash TEXT NOT NULL,
                    full_name     TEXT NOT NULL,
                    role_id       INTEGER NOT NULL,
                    is_active     INTEGER DEFAULT 1,
                    pin           TEXT
                )""");

            // Stock movements (offline)
            s.execute("""
                CREATE TABLE IF NOT EXISTS stock_movements (
                    id              TEXT PRIMARY KEY,
                    product_id      TEXT NOT NULL,
                    movement_type   TEXT NOT NULL,
                    reference_id    TEXT,
                    quantity_before REAL NOT NULL,
                    quantity_change REAL NOT NULL,
                    quantity_after  REAL NOT NULL,
                    created_at      TEXT,
                    created_by      TEXT,
                    synced_at       TEXT
                )""");

            log.info("SQLite schema verified/created");
        }
    }
}
