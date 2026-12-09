package com.smartpos.security;

import com.smartpos.app.AppAlerts;
import com.smartpos.security.LicenseManager.LicenseInfo;
import com.smartpos.security.LicenseManager.LicenseStatus;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.net.URL;
import java.time.format.DateTimeFormatter;
import java.util.ResourceBundle;

/**
 * License information screen accessible from the main app navigation.
 * Shows license status, details, and allows re-activation or revocation.
 */
public class LicenseInfoController implements Initializable {

    @FXML private VBox  statusCard, activatePanel;
    @FXML private Label statusIconLabel, statusTitleLabel, statusSubLabel;
    @FXML private Label licensedToLabel, serialKeyLabel, editionLabel, terminalsLabel;
    @FXML private Label issuedLabel, expiryLabel, machineIdLabel;
    @FXML private TextField keyField, nameField, emailField;
    @FXML private Label activateErrorLabel;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy");

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        machineIdLabel.setText(LicenseManager.getHardwareFingerprint());
        refreshDisplay();
    }

    private void refreshDisplay() {
        LicenseInfo info = LicenseManager.validate();

        switch (info.status) {
            case VALID -> {
                setStatusCard("✅", "SmartPOS is Fully Activated",
                    "Licensed to: " + info.licensedTo + " · " + info.edition + " Edition",
                    "#EAFAF1", "#1E8449");
                populateDetails(info);
                activatePanel.setVisible(false); activatePanel.setManaged(false);
            }
            case TRIAL_ACTIVE -> {
                setStatusCard("🕐", "Trial Version – " + info.trialDaysRemaining + " Days Remaining",
                    "Activate SmartPOS to remove the trial limit and unlock all features.",
                    "#EBF5FB", "#2980B9");
                populateTrialDetails();
                activatePanel.setVisible(true); activatePanel.setManaged(true);
            }
            case TRIAL_EXPIRED -> {
                setStatusCard("⏰", "Trial Expired",
                    "Your 7-day trial has ended. Enter a serial key to continue using SmartPOS.",
                    "#FEF9E7", "#E67E22");
                populateTrialDetails();
                activatePanel.setVisible(true); activatePanel.setManaged(true);
            }
            case EXPIRED -> {
                setStatusCard("📅", "License Expired",
                    "Your license expired on " + (info.expiryDate != null ? info.expiryDate.format(DATE_FMT) : "unknown") + ". Please renew.",
                    "#FDEDEC", "#E74C3C");
                populateDetails(info);
                activatePanel.setVisible(true); activatePanel.setManaged(true);
            }
            default -> {
                setStatusCard("🚫", "License Invalid",
                    info.errorMessage != null ? info.errorMessage : "License file is missing or corrupted.",
                    "#FDEDEC", "#E74C3C");
                activatePanel.setVisible(true); activatePanel.setManaged(true);
            }
        }
    }

    private void setStatusCard(String icon, String title, String sub, String bgColor, String textColor) {
        statusIconLabel.setText(icon);
        statusTitleLabel.setText(title);
        statusTitleLabel.setStyle("-fx-font-size:22px;-fx-font-weight:bold;-fx-text-fill:" + textColor + ";");
        statusSubLabel.setText(sub);
        statusCard.setStyle("-fx-background-color:" + bgColor + "; -fx-background-radius:12; " +
            "-fx-effect:dropshadow(gaussian,rgba(0,0,0,0.08),8,0,0,2); -fx-padding:20;");
    }

    private void populateDetails(LicenseInfo info) {
        licensedToLabel.setText(nvl(info.licensedTo, "—"));
        serialKeyLabel.setText(maskKey(info.serialKey));
        editionLabel.setText(nvl(info.edition, "—"));
        terminalsLabel.setText(info.maxTerminals >= 999 ? "Unlimited" : String.valueOf(info.maxTerminals));
        issuedLabel.setText(info.issuedDate != null ? info.issuedDate.format(DATE_FMT) : "—");
        expiryLabel.setText(info.expiryDate != null ? info.expiryDate.format(DATE_FMT) : "Perpetual (No Expiry)");
    }

    private void populateTrialDetails() {
        licensedToLabel.setText("Trial Version");
        serialKeyLabel.setText("—");
        editionLabel.setText("Trial");
        terminalsLabel.setText("1");
        issuedLabel.setText("—");
        expiryLabel.setText("7 days from first run");
    }

    @FXML private void changeLicense() {
        activatePanel.setVisible(true);
        activatePanel.setManaged(true);
        keyField.requestFocus();
    }

    @FXML private void activateNow() {
        String key   = keyField.getText().trim();
        String name  = nameField.getText().trim();
        String email = emailField.getText().trim();

        hideError();

        if (key.isEmpty())   { showError("Serial key is required."); return; }
        if (name.isEmpty())  { showError("Business name is required."); return; }
        if (email.isEmpty()) { showError("Email is required."); return; }

        if (!LicenseManager.isValidKeyFormat(key))   { showError("Invalid key format: SPOS-XXXX-XXXX-XXXX-XXXX"); return; }
        if (!LicenseManager.verifyKeyChecksum(key))  { showError("Key checksum failed – the key may be invalid."); return; }

        Task<LicenseInfo> task = new Task<>() {
            @Override protected LicenseInfo call() throws Exception {
                return LicenseManager.activate(key, name, email);
            }
        };
        task.setOnSucceeded(e -> {
            LicenseInfo result = task.getValue();
            if (result.status == LicenseStatus.VALID) {
                AppAlerts.info("🎉  License Activated!", "SmartPOS " + result.edition +
                    " activated for " + result.licensedTo + ".\n\nThank you for your purchase!");
                refreshDisplay();
            } else {
                showError("Activation failed: " + result.errorMessage);
            }
        });
        task.setOnFailed(e -> showError("Error: " + task.getException().getMessage()));
        new Thread(task).start();
    }

    @FXML private void revokeLicense() {
        if (!AppAlerts.confirm("Revoke License",
                "This will delete the current license file.\n" +
                "You will need to re-activate or enter a new serial key.\n\nContinue?")) return;
        LicenseManager.revoke();
        AppAlerts.info("License revoked. The application will now show the trial/activation screen on next start.");
        refreshDisplay();
    }

    private void showError(String msg) {
        activateErrorLabel.setText("⚠  " + msg);
        activateErrorLabel.setVisible(true);
        activateErrorLabel.setManaged(true);
    }

    private void hideError() {
        activateErrorLabel.setVisible(false);
        activateErrorLabel.setManaged(false);
    }

    private String nvl(String s, String def) { return s != null && !s.isBlank() ? s : def; }

    private String maskKey(String key) {
        if (key == null) return "—";
        // Show first group and last group, mask middle
        String[] parts = key.split("-");
        if (parts.length == 5) return parts[0] + "-" + parts[1] + "-****-****-" + parts[4];
        return key;
    }
}
