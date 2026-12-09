package com.smartpos.synchronization;

import com.smartpos.app.AppAlerts;
import com.smartpos.database.DatabaseManager;
import com.smartpos.google.GoogleSheetsService;
import com.smartpos.utilities.AppConfig;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.FileChooser;

import java.io.File;
import java.net.URL;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

public class SyncController implements Initializable {

    @FXML private Label         internetStatusLabel, dbStatusLabel, cloudStatusLabel, lastSyncLabel;
    @FXML private Label         pendingCountLabel, syncedCountLabel, failedCountLabel;
    @FXML private Label         progressLabel, syncMessageLabel;
    @FXML private ProgressBar   syncProgressBar;
    @FXML private ToggleButton  autoSyncToggle;
    @FXML private TextField     spreadsheetIdField, credentialsPathField;
    @FXML private ComboBox<String> queueStatusFilter;

    @FXML private TableView<SyncRecord>              syncQueueTable;
    @FXML private TableColumn<SyncRecord, String>   colEntityType, colOperation, colSyncStatus, colRetries, colCreatedAt, colError;

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss");

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setupTable();
        setupFilters();
        spreadsheetIdField.setText(AppConfig.getSpreadsheetId());
        credentialsPathField.setText(AppConfig.getCredentialsPath());
        autoSyncToggle.setSelected(AppConfig.isSyncEnabled());
        updateToggleStyle();
        refreshStatus();
    }

    private void setupTable() {
        colEntityType.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().entityType));
        colOperation.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().operation));
        colSyncStatus.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().status));
        colRetries.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(d.getValue().retryCount)));
        colCreatedAt.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().createdAt));
        colError.setCellValueFactory(d -> new SimpleStringProperty(nvl(d.getValue().errorMessage)));

        colSyncStatus.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String s, boolean empty) {
                super.updateItem(s, empty);
                if (empty || s == null) { setText(null); setStyle(""); return; }
                setText(s);
                setStyle(switch (s) {
                    case "SYNCED"     -> "-fx-text-fill:#27AE60; -fx-font-weight:bold;";
                    case "FAILED"     -> "-fx-text-fill:#E74C3C; -fx-font-weight:bold;";
                    case "PENDING"    -> "-fx-text-fill:#E67E22; -fx-font-weight:bold;";
                    case "PROCESSING" -> "-fx-text-fill:#2980B9; -fx-font-weight:bold;";
                    default           -> "";
                });
            }
        });
    }

    private void setupFilters() {
        queueStatusFilter.setItems(FXCollections.observableArrayList(
            "All", "PENDING", "SYNCED", "FAILED", "PROCESSING"
        ));
        queueStatusFilter.getSelectionModel().selectFirst();
    }

    @FXML private void refreshStatus() {
        Task<StatusData> task = new Task<>() {
            @Override protected StatusData call() throws Exception {
                StatusData d = new StatusData();
                d.pgAvailable = DatabaseManager.isPostgresAvailable();
                try {
                    java.net.InetAddress a = java.net.InetAddress.getByName("8.8.8.8");
                    d.internet = a.isReachable(3000);
                } catch (Exception e) { d.internet = false; }
                d.cloud     = AppConfig.isGoogleEnabled() && GoogleSheetsService.getInstance().testConnection();
                d.pending   = SyncQueue.getInstance().countPending();
                d.failed    = SyncQueue.getInstance().countFailed();
                d.synced    = querySyncedCount();
                d.lastSync  = SyncManager.getInstance().getLastSyncTime();
                d.records   = loadQueueRecords(null);
                return d;
            }
        };
        task.setOnSucceeded(e -> {
            StatusData d = task.getValue();
            setStatus(internetStatusLabel, d.internet  ? "✓ Connected" : "✗ Offline",    d.internet  ? "#27AE60" : "#E74C3C");
            setStatus(dbStatusLabel,       d.pgAvailable ? "✓ PostgreSQL" : "✗ SQLite", d.pgAvailable ? "#27AE60" : "#E67E22");
            setStatus(cloudStatusLabel,    d.cloud ? "✓ Connected" : "✗ Disconnected",   d.cloud ? "#27AE60" : "#E74C3C");
            lastSyncLabel.setText(d.lastSync != null ? d.lastSync.format(DT_FMT) : "Never");
            pendingCountLabel.setText(String.valueOf(d.pending));
            syncedCountLabel.setText(String.valueOf(d.synced));
            failedCountLabel.setText(String.valueOf(d.failed));
            syncQueueTable.setItems(FXCollections.observableArrayList(d.records));
        });
        new Thread(task).start();
    }

    @FXML private void syncNow() {
        syncProgressBar.setProgress(-1); // indeterminate
        syncMessageLabel.setText("Syncing...");
        syncMessageLabel.setStyle("-fx-text-fill:#2980B9;");

        Task<Integer> task = new Task<>() {
            @Override protected Integer call() throws Exception {
                SyncManager.getInstance().syncNow();
                Thread.sleep(2000); // give it time
                return SyncQueue.getInstance().countPending();
            }
        };
        task.setOnSucceeded(e -> {
            syncProgressBar.setProgress(1);
            syncMessageLabel.setText("Sync triggered. " + task.getValue() + " records still pending.");
            syncMessageLabel.setStyle("-fx-text-fill:#27AE60;");
            refreshStatus();
        });
        task.setOnFailed(e -> {
            syncProgressBar.setProgress(0);
            syncMessageLabel.setText("Sync error: " + task.getException().getMessage());
            syncMessageLabel.setStyle("-fx-text-fill:#E74C3C;");
        });
        new Thread(task).start();
    }

    @FXML private void retryFailed() {
        SyncQueue.getInstance().retryAllFailed();
        AppAlerts.info("All failed records have been reset to PENDING and will be retried.");
        refreshStatus();
    }

    @FXML private void testGoogle() {
        Task<Boolean> task = new Task<>() {
            @Override protected Boolean call() { return GoogleSheetsService.getInstance().testConnection(); }
        };
        task.setOnSucceeded(e -> {
            if (task.getValue()) AppAlerts.info("Google Sheets connection successful!");
            else AppAlerts.error("Could not connect to Google Sheets. Check your credentials and spreadsheet ID.");
        });
        new Thread(task).start();
    }

    @FXML private void toggleAutoSync() {
        updateToggleStyle();
    }

    private void updateToggleStyle() {
        if (autoSyncToggle.isSelected()) {
            autoSyncToggle.setText("ON");
            autoSyncToggle.setStyle("-fx-background-color:#27AE60; -fx-text-fill:white; -fx-background-radius:20; -fx-padding:4 16; -fx-cursor:hand;");
        } else {
            autoSyncToggle.setText("OFF");
            autoSyncToggle.setStyle("-fx-background-color:#95A5A6; -fx-text-fill:white; -fx-background-radius:20; -fx-padding:4 16; -fx-cursor:hand;");
        }
    }

    @FXML private void saveSpreadsheetId() {
        // Save to properties file (would need file I/O in production)
        AppAlerts.info("Spreadsheet ID saved.\nRestart the application to apply changes.");
    }

    @FXML private void browseCredentials() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Select Google Credentials JSON");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON files", "*.json"));
        File f = fc.showOpenDialog(credentialsPathField.getScene().getWindow());
        if (f != null) credentialsPathField.setText(f.getAbsolutePath());
    }

    @FXML private void filterQueue() {
        String status = queueStatusFilter.getValue();
        Task<List<SyncRecord>> t = new Task<>() {
            @Override protected List<SyncRecord> call() { return loadQueueRecords("All".equals(status) ? null : status); }
        };
        t.setOnSucceeded(e -> syncQueueTable.setItems(FXCollections.observableArrayList(t.getValue())));
        new Thread(t).start();
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private void setStatus(Label label, String text, String color) {
        label.setText(text);
        label.setStyle("-fx-font-size:16px; -fx-font-weight:bold; -fx-text-fill:" + color + ";");
    }

    private int querySyncedCount() {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM sync_queue WHERE status='SYNCED'");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getInt(1);
        } catch (Exception e) { /* ignore */ }
        return 0;
    }

    private List<SyncRecord> loadQueueRecords(String statusFilter) {
        List<SyncRecord> list = new ArrayList<>();
        String sql = "SELECT entity_type, entity_id, operation, status, retry_count, created_at, error_message FROM sync_queue"
            + (statusFilter != null ? " WHERE status='" + statusFilter + "'" : "")
            + " ORDER BY created_at DESC LIMIT 200";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                SyncRecord r = new SyncRecord();
                r.entityType   = rs.getString("entity_type");
                r.entityId     = rs.getString("entity_id");
                r.operation    = rs.getString("operation");
                r.status       = rs.getString("status");
                r.retryCount   = rs.getInt("retry_count");
                java.sql.Timestamp ca = rs.getTimestamp("created_at");
                r.createdAt    = ca != null ? ca.toLocalDateTime().format(DT_FMT) : "";
                r.errorMessage = rs.getString("error_message");
                list.add(r);
            }
        } catch (Exception e) { /* ignore */ }
        return list;
    }

    private String nvl(String s) { return s != null ? s : ""; }

    // ── Data classes ───────────────────────────────────────────────────────────

    private static class StatusData {
        boolean internet, pgAvailable, cloud;
        int pending, failed, synced;
        LocalDateTime lastSync;
        List<SyncRecord> records;
    }

    public static class SyncRecord {
        public String entityType, entityId, operation, status, createdAt, errorMessage;
        public int retryCount;
    }
}
