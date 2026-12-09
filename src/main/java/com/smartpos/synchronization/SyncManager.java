package com.smartpos.synchronization;

import com.smartpos.database.DatabaseManager;
import com.smartpos.google.GoogleSheetsService;
import com.smartpos.utilities.AppConfig;
import javafx.beans.property.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * SyncManager orchestrates:
 * <ul>
 *   <li>Internet connectivity checking</li>
 *   <li>PostgreSQL connectivity checking</li>
 *   <li>Periodic Google Sheets synchronization</li>
 *   <li>Offline SQLite to PostgreSQL catch-up</li>
 *   <li>UI status property updates (observable for status bar)</li>
 * </ul>
 *
 * <p>All operations run in background threads – never on the JavaFX thread.
 */
public final class SyncManager {

    private static final Logger log = LoggerFactory.getLogger(SyncManager.class);
    private static final SyncManager INSTANCE = new SyncManager();

    // Observable properties for the UI status bar
    private final SimpleStringProperty  statusText      = new SimpleStringProperty("Initializing...");
    private final SimpleStringProperty  statusColor     = new SimpleStringProperty("gray");
    private final SimpleIntegerProperty pendingCount    = new SimpleIntegerProperty(0);
    private final SimpleObjectProperty<LocalDateTime> lastSyncTime = new SimpleObjectProperty<>();
    private final SimpleBooleanProperty internetAvailable = new SimpleBooleanProperty(false);
    private final SimpleBooleanProperty postgresAvailable  = new SimpleBooleanProperty(false);
    private final SimpleBooleanProperty syncInProgress     = new SimpleBooleanProperty(false);

    private ScheduledExecutorService scheduler;
    private final AtomicBoolean running = new AtomicBoolean(false);

    private SyncManager() {}

    public static SyncManager getInstance() { return INSTANCE; }

    // ── Lifecycle ──────────────────────────────────────────────────────────────

    public void start() {
        if (running.getAndSet(true)) return;

        scheduler = Executors.newScheduledThreadPool(2,
            r -> { Thread t = new Thread(r, "sync-thread"); t.setDaemon(true); return t; }
        );

        // Check connectivity every 30 seconds
        scheduler.scheduleAtFixedRate(this::checkConnectivity, 0, 30, TimeUnit.SECONDS);

        // Sync every N seconds (configurable)
        int interval = AppConfig.getSyncInterval();
        scheduler.scheduleAtFixedRate(this::performSync, interval, interval, TimeUnit.SECONDS);

        log.info("SyncManager started (interval: {}s)", interval);
    }

    public void shutdown() {
        running.set(false);
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.shutdownNow();
        }
        log.info("SyncManager stopped");
    }

    /** Trigger an immediate sync (called from UI). */
    public void syncNow() {
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.submit(this::performSync);
        }
    }

    // ── Connectivity check ─────────────────────────────────────────────────────

    private void checkConnectivity() {
        // Check PostgreSQL
        boolean pgOk = false;
        try {
            DatabaseManager.recheckPostgres();
            pgOk = DatabaseManager.isPostgresAvailable();
        } catch (Exception e) { /* ignore */ }
        final boolean pgFinal = pgOk;
        javafx.application.Platform.runLater(() -> postgresAvailable.set(pgFinal));

        // Check internet (try reaching Google's DNS)
        boolean netOk = false;
        try {
            java.net.InetAddress address = java.net.InetAddress.getByName("8.8.8.8");
            netOk = address.isReachable(3000);
        } catch (Exception e) { /* no internet */ }
        final boolean netFinal = netOk;
        javafx.application.Platform.runLater(() -> {
            internetAvailable.set(netFinal);
            updateStatusDisplay();
        });
    }

    private void updateStatusDisplay() {
        int pending = SyncQueue.getInstance().countPending();
        pendingCount.set(pending);

        if (!internetAvailable.get()) {
            statusText.set("⚫ Offline");
            statusColor.set("#E74C3C"); // red
        } else if (syncInProgress.get()) {
            statusText.set("🔵 Syncing...");
            statusColor.set("#3498DB"); // blue
        } else if (pending > 0) {
            statusText.set("🟠 Sync Pending (" + pending + ")");
            statusColor.set("#F39C12"); // orange
        } else {
            statusText.set("🟢 Synced");
            statusColor.set("#27AE60"); // green
        }
    }

    // ── Sync execution ─────────────────────────────────────────────────────────

    private void performSync() {
        if (!AppConfig.isSyncEnabled()) return;
        if (!AppConfig.isGoogleEnabled()) return;
        if (!internetAvailable.get()) return;
        if (syncInProgress.get()) return;

        javafx.application.Platform.runLater(() -> syncInProgress.set(true));

        try {
            log.debug("Starting sync cycle...");
            SyncWorker worker = new SyncWorker(SyncQueue.getInstance(), GoogleSheetsService.getInstance());
            int synced = worker.processPending(AppConfig.getSyncBatchSize());

            if (synced > 0) {
                log.info("Sync cycle complete: {} records uploaded", synced);
                javafx.application.Platform.runLater(() -> lastSyncTime.set(LocalDateTime.now()));
            }

        } catch (Exception e) {
            log.warn("Sync cycle error: {}", e.getMessage());
        } finally {
            javafx.application.Platform.runLater(() -> {
                syncInProgress.set(false);
                updateStatusDisplay();
            });
        }
    }

    // ── Observable properties for UI binding ───────────────────────────────────

    public StringProperty  statusTextProperty()     { return statusText; }
    public StringProperty  statusColorProperty()    { return statusColor; }
    public IntegerProperty pendingCountProperty()   { return pendingCount; }
    public ObjectProperty<LocalDateTime> lastSyncTimeProperty() { return lastSyncTime; }
    public BooleanProperty internetAvailableProperty() { return internetAvailable; }
    public BooleanProperty postgresAvailableProperty() { return postgresAvailable; }
    public BooleanProperty syncInProgressProperty()    { return syncInProgress; }

    public LocalDateTime getLastSyncTime() { return lastSyncTime.get(); }
    public int getPendingCount()           { return pendingCount.get(); }
    public boolean isInternetAvailable()   { return internetAvailable.get(); }
}
