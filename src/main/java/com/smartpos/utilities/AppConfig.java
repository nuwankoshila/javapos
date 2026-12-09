package com.smartpos.utilities;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Loads and provides access to application.properties configuration.
 * Looks first in the external config/ directory, then on the classpath.
 */
public final class AppConfig {

    private static final Logger log = LoggerFactory.getLogger(AppConfig.class);
    private static final Properties props = new Properties();

    private AppConfig() {}

    public static void load() {
        // Try external config file first (allows overriding without repackaging)
        File external = new File("config/application.properties");
        if (external.exists()) {
            try (FileInputStream fis = new FileInputStream(external)) {
                props.load(fis);
                log.info("Loaded external config: {}", external.getAbsolutePath());
                return;
            } catch (IOException e) {
                log.warn("Could not read external config: {}", e.getMessage());
            }
        }

        // Fall back to classpath resource
        try (InputStream is = AppConfig.class.getResourceAsStream("/config/application.properties")) {
            if (is != null) {
                props.load(is);
                log.info("Loaded classpath config");
            } else {
                log.warn("No application.properties found – using defaults");
            }
        } catch (IOException e) {
            log.error("Failed to load config", e);
        }
    }

    public static String get(String key) {
        return props.getProperty(key, "");
    }

    public static String get(String key, String defaultValue) {
        return props.getProperty(key, defaultValue);
    }

    public static int getInt(String key, int defaultValue) {
        try { return Integer.parseInt(props.getProperty(key)); }
        catch (Exception e) { return defaultValue; }
    }

    public static boolean getBool(String key, boolean defaultValue) {
        String v = props.getProperty(key);
        if (v == null) return defaultValue;
        return "true".equalsIgnoreCase(v.trim());
    }

    // ── Convenience getters ────────────────────────────────────────────────────

    public static String getVersion()       { return get("app.version", "1.0.0"); }
    public static String getTerminalId()    { return get("app.terminal.id", "TERMINAL-01"); }
    public static String getShopName()      { return get("app.shop.name", "SmartPOS"); }
    public static String getShopAddress()   { return get("app.shop.address", ""); }
    public static String getShopPhone()     { return get("app.shop.phone", ""); }
    public static String getShopTaxNo()     { return get("app.shop.tax.number", ""); }

    public static String getPgHost()        { return get("db.postgres.host", "localhost"); }
    public static int    getPgPort()        { return getInt("db.postgres.port", 5432); }
    public static String getPgDatabase()    { return get("db.postgres.name", "smartpos"); }
    public static String getPgUser()        { return get("db.postgres.username", "smartpos_user"); }
    public static String getPgPassword()    { return get("db.postgres.password", ""); }
    public static int    getPgPoolMin()     { return getInt("db.postgres.pool.min", 2); }
    public static int    getPgPoolMax()     { return getInt("db.postgres.pool.max", 10); }
    public static int    getPgTimeout()     { return getInt("db.postgres.connection.timeout", 5000); }

    public static String getSqlitePath()    { return get("db.sqlite.path", "data/smartpos_offline.db"); }

    public static boolean isSyncEnabled()   { return getBool("sync.enabled", true); }
    public static int getSyncInterval()     { return getInt("sync.interval.seconds", 300); }
    public static int getSyncBatchSize()    { return getInt("sync.batch.size", 100); }
    public static int getSyncMaxRetries()   { return getInt("sync.max.retries", 5); }

    public static boolean isGoogleEnabled() { return getBool("google.sheets.enabled", false); }
    public static String getSpreadsheetId(){ return get("google.sheets.spreadsheet.id", ""); }
    public static String getCredentialsPath(){ return get("google.credentials.path", "config/google-credentials.json"); }

    public static String getCurrencySymbol(){ return get("pos.currency.symbol", "Rs."); }
    public static String getCurrencyCode()  { return get("pos.currency.code", "LKR"); }
    public static double getTaxRate()       {
        try { return Double.parseDouble(get("pos.tax.rate", "0")); }
        catch (Exception e) { return 0.0; }
    }
    public static int getLowStockThreshold(){ return getInt("pos.low.stock.threshold", 10); }
    public static String getReceiptFooter() { return get("pos.receipt.footer", "Thank you!"); }
}
