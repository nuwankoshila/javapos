package com.smartpos.app;

import com.smartpos.database.DatabaseManager;
import com.smartpos.security.LicenseManager;
import com.smartpos.security.LicenseManager.LicenseInfo;
import com.smartpos.security.LicenseManager.LicenseStatus;
import com.smartpos.security.SessionManager;
import com.smartpos.synchronization.SyncManager;
import com.smartpos.utilities.AppConfig;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Objects;

/**
 * SmartPOS – Main Application Entry Point
 * Offline-first, multi-cashier retail POS system.
 */
public class MainApp extends Application {

    private static final Logger log = LoggerFactory.getLogger(MainApp.class);
    private static Stage primaryStage;

    @Override
    public void init() throws Exception {
        log.info("=== SmartPOS v{} Starting ===", AppConfig.getVersion());

        // Load configuration
        AppConfig.load();

        // Initialize database (PostgreSQL primary, SQLite fallback)
        DatabaseManager.initialize();
        log.info("Database initialized successfully");

        // Auto-assign barcodes to any products that don't have one
        int assigned = com.smartpos.utilities.BarcodeService.assignMissingBarcodes();
        if (assigned > 0) log.info("Auto-assigned {} barcodes on startup", assigned);
    }

    @Override
    public void start(Stage stage) throws IOException {
        primaryStage = stage;
        stage.setMinWidth(800);
        stage.setMinHeight(500);

        try {
            stage.getIcons().add(
                new Image(Objects.requireNonNull(
                    getClass().getResourceAsStream("/com/smartpos/icons/app-icon.png")
                ))
            );
        } catch (Exception e) {
            log.warn("Could not load application icon");
        }

        // ── License check ───────────────────────────────────────────────────────
        LicenseInfo license = LicenseManager.validate();
        log.info("License status: {}", license.status);

        if (license.status == LicenseStatus.VALID) {
            // Licensed – go straight to login
            showLoginScene(stage);
        } else {
            // Trial / expired / invalid → show activation screen
            showLicenseScene(stage);
        }

        stage.show();
        log.info("Application started. License: {}", license.status);
    }

    private void showLoginScene(Stage stage) throws IOException {
        FXMLLoader loader = new FXMLLoader(
            getClass().getResource("/com/smartpos/fxml/Login.fxml"));
        Scene scene = new Scene(loader.load(), 900, 600);
        scene.getStylesheets().add(Objects.requireNonNull(
            getClass().getResource("/com/smartpos/css/smartpos.css")).toExternalForm());
        stage.setTitle("SmartPOS – Login");
        stage.setScene(scene);
        stage.centerOnScreen();
    }

    private void showLicenseScene(Stage stage) throws IOException {
        FXMLLoader loader = new FXMLLoader(
            getClass().getResource("/com/smartpos/fxml/LicenseActivation.fxml"));
        Scene scene = new Scene(loader.load(), 900, 650);
        scene.getStylesheets().add(Objects.requireNonNull(
            getClass().getResource("/com/smartpos/css/smartpos.css")).toExternalForm());
        stage.setTitle("SmartPOS – License Activation");
        stage.setScene(scene);
        stage.centerOnScreen();
    }

    @Override
    public void stop() {
        log.info("SmartPOS shutting down...");
        SyncManager.getInstance().shutdown();
        SessionManager.getInstance().logout();
        DatabaseManager.shutdown();
        log.info("Shutdown complete.");
        Platform.exit();
    }

    // ── Static helpers ──────────────────────────────────────────────────────────

    public static Stage getPrimaryStage() { return primaryStage; }

    /**
     * Navigate to the main POS shell after successful login.
     */
    public static void showMainWindow() {
        try {
            FXMLLoader loader = new FXMLLoader(
                MainApp.class.getResource("/com/smartpos/fxml/MainShell.fxml")
            );
            Scene scene = new Scene(loader.load());
            scene.getStylesheets().add(
                Objects.requireNonNull(
                    MainApp.class.getResource("/com/smartpos/css/smartpos.css")
                ).toExternalForm()
            );

            primaryStage.setScene(scene);
            primaryStage.setTitle("SmartPOS – " + AppConfig.getShopName());
            primaryStage.setMaximized(true);
            primaryStage.setMinWidth(1024);
            primaryStage.setMinHeight(600);

            // Start sync manager after login
            SyncManager.getInstance().start();

        } catch (IOException e) {
            log.error("Failed to load main window", e);
            AppAlerts.error("Failed to load main window: " + e.getMessage());
        }
    }

    /**
     * Return to login screen (logout).
     */
    public static void showLoginScreen() {
        try {
            FXMLLoader loader = new FXMLLoader(
                MainApp.class.getResource("/com/smartpos/fxml/Login.fxml")
            );
            Scene scene = new Scene(loader.load(), 900, 600);
            scene.getStylesheets().add(
                Objects.requireNonNull(
                    MainApp.class.getResource("/com/smartpos/css/smartpos.css")
                ).toExternalForm()
            );

            primaryStage.setScene(scene);
            primaryStage.setTitle("SmartPOS – Login");
            primaryStage.setMaximized(false);
            primaryStage.setWidth(900);
            primaryStage.setHeight(600);
            primaryStage.centerOnScreen();

            SyncManager.getInstance().shutdown();

        } catch (IOException e) {
            log.error("Failed to load login screen", e);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
