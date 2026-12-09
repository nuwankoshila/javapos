package com.smartpos.app;

import com.smartpos.pos.POSController;
import com.smartpos.security.SessionManager;
import com.smartpos.synchronization.SyncManager;
import com.smartpos.utilities.AppConfig;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import java.net.URL;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;

public class MainShellController implements Initializable {

    @FXML private Label     shopNameLabel;
    @FXML private Label     userInitialLabel;
    @FXML private Label     userNameLabel;
    @FXML private Label     userRoleLabel;
    @FXML private Label     pageTitle;
    @FXML private Label     terminalLabel;
    @FXML private Label     syncStatusLabel;
    @FXML private Label     clockLabel;
    @FXML private StackPane contentArea;
    @FXML private javafx.scene.layout.HBox  trialTopBanner;
    @FXML private Label     trialDaysTopLabel;

    @FXML private Label adminSection;
    @FXML private Button navDashboard, navPos, navSalesHistory;
    @FXML private Button navProducts, navInventory, navBarcodes, navPurchases, navSuppliers;
    @FXML private Button navCustomers, navExpenses, navCash, navReports;
    @FXML private Button navUsers, navSync, navLicense, navHardware, navSettings;

    private Button activeNavButton;
    private final Map<String, Node> pageCache = new HashMap<>();
    private POSController posController;
    private static final DateTimeFormatter CLOCK_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setupUserInfo();
        setupSyncBinding();
        setupLicenseBanner();
        startClock();
        hideAdminIfNeeded();
        navigate(null, "Dashboard", navDashboard);
    }

    private void setupLicenseBanner() {
        com.smartpos.security.LicenseManager.LicenseInfo info = com.smartpos.security.LicenseManager.validate();
        if (info.status == com.smartpos.security.LicenseManager.LicenseStatus.TRIAL_ACTIVE) {
            trialTopBanner.setVisible(true);
            trialTopBanner.setManaged(true);
            trialDaysTopLabel.setText(info.trialDaysRemaining + " day"
                + (info.trialDaysRemaining == 1 ? "" : "s") + " remaining in your trial");
        }
    }

    @FXML
    private void openLicenseScreen() {
        navigate(null, "License", navLicense);
    }

    private void setupUserInfo() {
        var user = SessionManager.getInstance().getCurrentUser();
        if (user != null) {
            userNameLabel.setText(user.getFullName());
            userRoleLabel.setText(user.getRoleName() != null ? user.getRoleName() : "User");
            String initial = user.getFullName().isEmpty() ? "?" : String.valueOf(user.getFullName().charAt(0)).toUpperCase();
            userInitialLabel.setText(initial);
        }
        shopNameLabel.setText(AppConfig.getShopName());
        terminalLabel.setText(AppConfig.getTerminalId());
    }

    private void setupSyncBinding() {
        SyncManager sm = SyncManager.getInstance();
        sm.statusTextProperty().addListener((obs, old, val) -> syncStatusLabel.setText(val));
        sm.statusColorProperty().addListener((obs, old, val) ->
            syncStatusLabel.setStyle("-fx-background-color:" + val + "; -fx-background-radius:20; -fx-padding:4 12; -fx-text-fill:white; -fx-font-size:12px;")
        );
        syncStatusLabel.setText(sm.statusTextProperty().get());
    }

    private void startClock() {
        Timeline clock = new Timeline(new KeyFrame(Duration.seconds(1), e ->
            clockLabel.setText(LocalDateTime.now().format(CLOCK_FMT))
        ));
        clock.setCycleCount(Animation.INDEFINITE);
        clock.play();
    }

    private void hideAdminIfNeeded() {
        if (!SessionManager.getInstance().isAdmin()) {
            navUsers.setVisible(false);  navUsers.setManaged(false);
            navSync.setVisible(false);   navSync.setManaged(false);
            adminSection.setVisible(false); adminSection.setManaged(false);
        }
        if (!SessionManager.getInstance().isManagerOrAbove()) {
            navReports.setVisible(false); navReports.setManaged(false);
            navPurchases.setVisible(false); navPurchases.setManaged(false);
            navSuppliers.setVisible(false); navSuppliers.setManaged(false);
            navInventory.setVisible(false); navInventory.setManaged(false);
        }
    }

    // ── Navigation ─────────────────────────────────────────────────────────────

    @FXML
    private void navigate(ActionEvent event) {
        Button btn = (Button) event.getSource();
        String page = (String) btn.getUserData();
        navigate(event, page, btn);
    }

    private void navigate(ActionEvent event, String page, Button btn) {
        if (activeNavButton != null) {
            activeNavButton.getStyleClass().removeAll("nav-button-active");
            activeNavButton.getStyleClass().add("nav-button");
        }
        btn.getStyleClass().add("nav-button-active");
        activeNavButton = btn;
        pageTitle.setText(toTitle(page));
        loadPage(page);
    }

    private void loadPage(String page) {
        try {
            Node cached = pageCache.get(page);
            if (cached != null) {
                contentArea.getChildren().setAll(cached);
                if ("POS".equals(page) && posController != null) posController.refreshCustomers();
                return;
            }
            String fxmlPath = "/com/smartpos/fxml/" + page + ".fxml";
            URL resource = getClass().getResource(fxmlPath);
            if (resource == null) {
                contentArea.getChildren().setAll(buildPlaceholder(page));
                return;
            }
            FXMLLoader loader = new FXMLLoader(resource);
            Node node = loader.load();
            if ("POS".equals(page)) posController = loader.getController();
            pageCache.put(page, node);
            contentArea.getChildren().setAll(node);
        } catch (Exception e) {
            contentArea.getChildren().setAll(buildPlaceholder(page + " (error: " + e.getMessage() + ")"));
        }
    }

    private Node buildPlaceholder(String page) {
        Label lbl = new Label("📄  " + page + "\n\nThis module is loading...");
        lbl.setStyle("-fx-font-size:18px; -fx-text-fill:#7F8C8D; -fx-alignment:center; -fx-text-alignment:center;");
        lbl.setWrapText(true);
        StackPane sp = new StackPane(lbl);
        sp.setStyle("-fx-padding:60;");
        return sp;
    }

    private String toTitle(String page) {
        return switch (page) {
            case "Dashboard"    -> "Dashboard";
            case "POS"          -> "Point of Sale";
            case "SalesHistory" -> "Sales History";
            case "Products"     -> "Products";
            case "Inventory"    -> "Inventory Management";
            case "Purchases"    -> "Purchase Orders";
            case "Suppliers"    -> "Suppliers";
            case "Customers"    -> "Customers";
            case "Expenses"     -> "Expenses";
            case "Cash"         -> "Cash Sessions";
            case "Reports"      -> "Reports";
            case "Users"        -> "User Management";
            case "Sync"         -> "Synchronization";
            case "License"          -> "License & Activation";
            case "BarcodePrint"     -> "Barcode Manager";
            case "HardwareSettings" -> "Hardware Settings (Printers & Scanners)";
            case "Settings"         -> "System Settings";
            default             -> page;
        };
    }

    @FXML
    private void onLogout() {
        if (AppAlerts.confirm("Sign Out", "Are you sure you want to sign out?")) {
            pageCache.clear();
            MainApp.showLoginScreen();
        }
    }
}
