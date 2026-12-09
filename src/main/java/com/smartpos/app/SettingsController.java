package com.smartpos.app;

import com.smartpos.database.DatabaseManager;
import com.smartpos.utilities.AppConfig;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.FileChooser;

import java.io.*;
import java.net.URL;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Properties;
import java.util.ResourceBundle;

public class SettingsController implements Initializable {

    @FXML private TextField shopNameField, shopPhoneField, taxNumberField, currencySymbolField;
    @FXML private TextField shopAddressField, receiptFooterField;
    @FXML private TextField taxRateField, lowStockThresholdField, saleNoPrefixField;
    @FXML private TextField terminalIdField, terminalNameField;
    @FXML private TextField pgHostField, pgPortField, pgDatabaseField, pgUserField;
    @FXML private PasswordField pgPasswordField;
    @FXML private Label dbTestLabel;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        loadCurrentValues();
    }

    private void loadCurrentValues() {
        shopNameField.setText(AppConfig.getShopName());
        shopPhoneField.setText(AppConfig.getShopPhone());
        taxNumberField.setText(AppConfig.getShopTaxNo());
        currencySymbolField.setText(AppConfig.getCurrencySymbol());
        shopAddressField.setText(AppConfig.getShopAddress());
        receiptFooterField.setText(AppConfig.getReceiptFooter());
        taxRateField.setText(String.valueOf(AppConfig.getTaxRate()));
        lowStockThresholdField.setText(String.valueOf(AppConfig.getLowStockThreshold()));
        saleNoPrefixField.setText(AppConfig.get("sale.no.prefix", "INV"));
        terminalIdField.setText(AppConfig.getTerminalId());
        terminalNameField.setText(AppConfig.get("app.terminal.name", ""));
        pgHostField.setText(AppConfig.getPgHost());
        pgPortField.setText(String.valueOf(AppConfig.getPgPort()));
        pgDatabaseField.setText(AppConfig.getPgDatabase());
        pgUserField.setText(AppConfig.getPgUser());
        // Don't pre-fill password
    }

    @FXML private void saveSettings() {
        try {
            File configFile = new File("config/application.properties");
            Properties props = new Properties();

            // Load existing
            if (configFile.exists()) {
                try (FileInputStream fis = new FileInputStream(configFile)) {
                    props.load(fis);
                }
            }

            // Update values
            props.setProperty("app.shop.name",       shopNameField.getText().trim());
            props.setProperty("app.shop.phone",      shopPhoneField.getText().trim());
            props.setProperty("app.shop.tax.number", taxNumberField.getText().trim());
            props.setProperty("app.shop.address",    shopAddressField.getText().trim());
            props.setProperty("pos.currency.symbol", currencySymbolField.getText().trim());
            props.setProperty("pos.receipt.footer",  receiptFooterField.getText().trim());
            props.setProperty("pos.tax.rate",        taxRateField.getText().trim());
            props.setProperty("pos.low.stock.threshold", lowStockThresholdField.getText().trim());
            props.setProperty("sale.no.prefix",      saleNoPrefixField.getText().trim());
            props.setProperty("app.terminal.id",     terminalIdField.getText().trim());
            props.setProperty("app.terminal.name",   terminalNameField.getText().trim());
            props.setProperty("db.postgres.host",    pgHostField.getText().trim());
            props.setProperty("db.postgres.port",    pgPortField.getText().trim());
            props.setProperty("db.postgres.name",    pgDatabaseField.getText().trim());
            props.setProperty("db.postgres.username",pgUserField.getText().trim());
            String pwd = pgPasswordField.getText();
            if (!pwd.isEmpty()) props.setProperty("db.postgres.password", pwd);

            configFile.getParentFile().mkdirs();
            try (FileOutputStream fos = new FileOutputStream(configFile)) {
                props.store(fos, "SmartPOS Configuration – Updated " + LocalDateTime.now());
            }

            AppAlerts.info("Settings saved successfully.\nSome settings require a restart to take effect.");
        } catch (Exception e) {
            AppAlerts.error("Failed to save settings: " + e.getMessage());
        }
    }

    @FXML private void reloadSettings() {
        AppConfig.load();
        loadCurrentValues();
        AppAlerts.info("Settings reloaded from file.");
    }

    @FXML private void testConnection() {
        dbTestLabel.setText("Testing...");
        dbTestLabel.setStyle("-fx-text-fill:#7F8C8D;");

        Task<Boolean> task = new Task<>() {
            @Override protected Boolean call() {
                DatabaseManager.recheckPostgres();
                return DatabaseManager.isPostgresAvailable();
            }
        };
        task.setOnSucceeded(e -> {
            if (task.getValue()) {
                dbTestLabel.setText("✓ Connected to PostgreSQL");
                dbTestLabel.setStyle("-fx-text-fill:#27AE60; -fx-font-weight:bold;");
            } else {
                dbTestLabel.setText("✗ Connection failed");
                dbTestLabel.setStyle("-fx-text-fill:#E74C3C; -fx-font-weight:bold;");
            }
        });
        new Thread(task).start();
    }

    @FXML private void backupDatabase() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Save Database Backup");
        fc.setInitialFileName("smartpos_backup_" +
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".sql");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("SQL Files", "*.sql"));
        File file = fc.showSaveDialog(shopNameField.getScene().getWindow());
        if (file == null) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                // pg_dump command – requires pg_dump in PATH
                ProcessBuilder pb = new ProcessBuilder(
                    "pg_dump",
                    "-h", AppConfig.getPgHost(),
                    "-p", String.valueOf(AppConfig.getPgPort()),
                    "-U", AppConfig.getPgUser(),
                    "-d", AppConfig.getPgDatabase(),
                    "-f", file.getAbsolutePath()
                );
                pb.environment().put("PGPASSWORD", AppConfig.getPgPassword());
                pb.redirectErrorStream(true);
                Process p = pb.start();
                p.waitFor();
                return null;
            }
        };
        task.setOnSucceeded(e -> AppAlerts.info("Database backup saved to: " + file.getAbsolutePath()));
        task.setOnFailed(e -> AppAlerts.error("Backup failed: " + task.getException().getMessage()));
        new Thread(task).start();
    }

    @FXML private void restoreDatabase() {
        if (!AppAlerts.confirm("Restore Database",
                "WARNING: This will overwrite the current database with the backup.\nAre you absolutely sure?")) return;

        FileChooser fc = new FileChooser();
        fc.setTitle("Select Backup SQL File");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("SQL Files", "*.sql"));
        File file = fc.showOpenDialog(shopNameField.getScene().getWindow());
        if (file == null) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                ProcessBuilder pb = new ProcessBuilder(
                    "psql",
                    "-h", AppConfig.getPgHost(),
                    "-p", String.valueOf(AppConfig.getPgPort()),
                    "-U", AppConfig.getPgUser(),
                    "-d", AppConfig.getPgDatabase(),
                    "-f", file.getAbsolutePath()
                );
                pb.environment().put("PGPASSWORD", AppConfig.getPgPassword());
                pb.redirectErrorStream(true);
                Process p = pb.start();
                p.waitFor();
                return null;
            }
        };
        task.setOnSucceeded(e -> AppAlerts.info("Database restored successfully. Please restart the application."));
        task.setOnFailed(e -> AppAlerts.error("Restore failed: " + task.getException().getMessage()));
        new Thread(task).start();
    }
}
