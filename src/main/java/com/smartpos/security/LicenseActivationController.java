package com.smartpos.security;

import com.smartpos.app.MainApp;
import com.smartpos.security.LicenseManager.LicenseInfo;
import com.smartpos.security.LicenseManager.LicenseStatus;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.net.URL;
import java.util.ResourceBundle;

/**
 * License Activation Screen.
 * Shown before login when:
 *   a) Trial is active (banner shows days remaining, can skip)
 *   b) Trial expired (must activate to proceed)
 *   c) License file invalid/tampered
 */
public class LicenseActivationController implements Initializable {

    @FXML private HBox  trialBanner, expiredBanner;
    @FXML private Label trialDaysLabel, messageLabel, fingerprintLabel, licenseDetailLabel;
    @FXML private VBox  licenseInfoBox;
    @FXML private TextField serialKeyField, businessNameField, emailField;
    @FXML private Button continueTrialBtn;

    private LicenseInfo licenseInfo;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        licenseInfo = LicenseManager.validate();
        applyState();

        // Show machine fingerprint for support
        fingerprintLabel.setText("Machine ID: " + LicenseManager.getHardwareFingerprint());

        // Auto-format serial key as user types
        serialKeyField.textProperty().addListener((obs, old, val) -> formatSerialKey(val));
    }

    private void applyState() {
        switch (licenseInfo.status) {
            case TRIAL_ACTIVE -> {
                trialBanner.setVisible(true); trialBanner.setManaged(true);
                expiredBanner.setVisible(false); expiredBanner.setManaged(false);
                trialDaysLabel.setText(licenseInfo.trialDaysRemaining + " day"
                    + (licenseInfo.trialDaysRemaining == 1 ? "" : "s") + " remaining in your free trial");
                continueTrialBtn.setVisible(true); continueTrialBtn.setManaged(true);
            }
            case TRIAL_EXPIRED, EXPIRED, INVALID -> {
                trialBanner.setVisible(false); trialBanner.setManaged(false);
                expiredBanner.setVisible(true); expiredBanner.setManaged(true);
                continueTrialBtn.setVisible(false); continueTrialBtn.setManaged(false);
            }
            case VALID -> {
                // Already licensed – show info and proceed automatically
                showLicensedState();
            }
            default -> {
                trialBanner.setVisible(false); trialBanner.setManaged(false);
                expiredBanner.setVisible(false); expiredBanner.setManaged(false);
            }
        }
    }

    private void showLicensedState() {
        licenseInfoBox.setVisible(true); licenseInfoBox.setManaged(true);
        licenseDetailLabel.setText("Licensed to: " + licenseInfo.licensedTo +
            " | Edition: " + licenseInfo.edition +
            " | Terminals: " + licenseInfo.maxTerminals +
            (licenseInfo.expiryDate != null ? " | Expires: " + licenseInfo.expiryDate : " | Perpetual"));
        // Auto-proceed after showing license info briefly
        javafx.animation.PauseTransition pause = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(2));
        pause.setOnFinished(e -> proceedToLogin());
        pause.play();
    }

    @FXML private void continueTrial() {
        if (licenseInfo.status == LicenseStatus.TRIAL_ACTIVE) {
            proceedToLogin();
        }
    }

    @FXML private void activateLicense() {
        String key      = serialKeyField.getText().trim();
        String name     = businessNameField.getText().trim();
        String email    = emailField.getText().trim();

        hideMessage();

        if (key.isEmpty())   { showError("Please enter your serial key."); return; }
        if (name.isEmpty())  { showError("Please enter your business name."); return; }
        if (email.isEmpty()) { showError("Please enter your email address."); return; }

        if (!LicenseManager.isValidKeyFormat(key)) {
            showError("Invalid key format. Expected: SPOS-XXXX-XXXX-XXXX-XXXX");
            return;
        }

        Task<LicenseInfo> task = new Task<>() {
            @Override protected LicenseInfo call() throws Exception {
                return LicenseManager.activate(key, name, email);
            }
        };

        task.setOnSucceeded(e -> {
            LicenseInfo result = task.getValue();
            if (result.status == LicenseStatus.VALID) {
                showSuccess("🎉  License activated successfully! Welcome to SmartPOS " + result.edition + ".");
                javafx.animation.PauseTransition pause = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(2));
                pause.setOnFinished(ev -> proceedToLogin());
                pause.play();
            } else {
                showError("Activation failed: " + result.errorMessage);
            }
        });

        task.setOnFailed(e -> showError("Activation error: " + task.getException().getMessage()));

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    private void proceedToLogin() {
        try {
            javafx.fxml.FXMLLoader loader = new javafx.fxml.FXMLLoader(
                getClass().getResource("/com/smartpos/fxml/Login.fxml"));
            javafx.scene.Scene scene = new javafx.scene.Scene(loader.load(), 900, 600);
            scene.getStylesheets().add(
                java.util.Objects.requireNonNull(
                    getClass().getResource("/com/smartpos/css/smartpos.css")).toExternalForm());
            MainApp.getPrimaryStage().setScene(scene);
            MainApp.getPrimaryStage().setTitle("SmartPOS – Login");
        } catch (Exception e) {
            showError("Could not load login screen: " + e.getMessage());
        }
    }

    // ── Auto-format key ─────────────────────────────────────────────────────────

    private void formatSerialKey(String raw) {
        String clean = raw.toUpperCase().replaceAll("[^A-Z0-9]", "");
        // Insert dashes at correct positions
        if (clean.startsWith("SPOS")) {
            clean = clean.substring(0, Math.min(clean.length(), 20));
            StringBuilder formatted = new StringBuilder();
            String[] sections = {
                clean.substring(0, Math.min(4, clean.length())),
                clean.length() > 4 ? clean.substring(4, Math.min(8, clean.length())) : "",
                clean.length() > 8 ? clean.substring(8, Math.min(12, clean.length())) : "",
                clean.length() > 12 ? clean.substring(12, Math.min(16, clean.length())) : "",
                clean.length() > 16 ? clean.substring(16, Math.min(20, clean.length())) : ""
            };
            for (int i = 0; i < sections.length; i++) {
                if (!sections[i].isEmpty()) {
                    if (i > 0) formatted.append("-");
                    formatted.append(sections[i]);
                }
            }
            String result = formatted.toString();
            if (!result.equals(raw)) {
                serialKeyField.setText(result);
                serialKeyField.positionCaret(result.length());
            }
        }
    }

    // ── Message helpers ─────────────────────────────────────────────────────────

    private void showError(String msg) {
        messageLabel.setText("⚠  " + msg);
        messageLabel.setStyle("-fx-background-color:#FDEDEC;-fx-text-fill:#922B21;-fx-background-radius:8;-fx-padding:10 14;-fx-font-size:13px;");
        messageLabel.setVisible(true); messageLabel.setManaged(true);
    }

    private void showSuccess(String msg) {
        messageLabel.setText(msg);
        messageLabel.setStyle("-fx-background-color:#EAFAF1;-fx-text-fill:#1E8449;-fx-background-radius:8;-fx-padding:10 14;-fx-font-size:13px;");
        messageLabel.setVisible(true); messageLabel.setManaged(true);
    }

    private void hideMessage() {
        messageLabel.setVisible(false); messageLabel.setManaged(false);
    }
}
