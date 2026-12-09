package com.smartpos.security;

import javafx.application.Application;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

import java.io.*;
import java.nio.file.Files;
import java.security.Security;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * SmartPOS License Key Generator – Standalone Vendor Tool.
 *
 * <p>This JavaFX application is a SEPARATE tool for the software vendor.
 * Run it with:
 *   {@code java -cp SmartPOS-KeyGen.jar com.smartpos.security.KeyGenApp}
 *
 * <p>It is NOT part of the main SmartPOS application and must NOT be
 * distributed to customers.
 *
 * <p>Features:
 * <ul>
 *   <li>Generate Starter / Professional / Enterprise keys</li>
 *   <li>Batch generation (1–100 keys)</li>
 *   <li>Validate existing keys</li>
 *   <li>Export keys to text file</li>
 *   <li>Copy to clipboard</li>
 * </ul>
 */
public class KeyGenApp extends Application {

    private static final String[] EDITIONS = { "Professional (5 terminals, Perpetual)", "Starter (1 terminal, 1-year)", "Enterprise (Unlimited, Perpetual)" };
    private static final int[]    EDITION_CODES = { 2, 1, 3 };

    static {
        Security.addProvider(new BouncyCastleProvider());
    }

    private ObservableList<String> generatedKeys = FXCollections.observableArrayList();
    private ComboBox<String>       editionCombo;
    private Spinner<Integer>       countSpinner;
    private ListView<String>       keyList;
    private Label                  statusLabel;
    private TextField              validateField;
    private Label                  validateResult;

    @Override
    public void start(Stage stage) {
        stage.setTitle("SmartPOS License Key Generator — Vendor Tool");
        stage.setWidth(820);
        stage.setHeight(680);

        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color:#F0F4F8;");

        // ── Header ──────────────────────────────────────────────────────────────
        HBox header = new HBox();
        header.setStyle("-fx-background-color:#1A2340; -fx-padding:16 24;");
        header.setAlignment(Pos.CENTER_LEFT);
        VBox headerText = new VBox(4);
        Label title   = new Label("SmartPOS License Key Generator");
        title.setStyle("-fx-font-size:20px; -fx-font-weight:bold; -fx-text-fill:white;");
        Label subtitle = new Label("⚠  VENDOR TOOL – Do NOT distribute to customers");
        subtitle.setStyle("-fx-font-size:12px; -fx-text-fill:#E74C3C; -fx-font-weight:bold;");
        headerText.getChildren().addAll(title, subtitle);
        header.getChildren().add(headerText);
        root.setTop(header);

        // ── Main content ────────────────────────────────────────────────────────
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(
            buildGenerateTab(),
            buildValidateTab(),
            buildAboutTab()
        );
        root.setCenter(tabs);

        // ── Status bar ──────────────────────────────────────────────────────────
        statusLabel = new Label("Ready. Select an edition and click Generate.");
        statusLabel.setStyle("-fx-padding:6 16; -fx-background-color:white; -fx-border-color:#DEE2E6; -fx-border-width:1 0 0 0;");
        root.setBottom(statusLabel);

        Scene scene = new Scene(root);
        stage.setScene(scene);
        stage.show();
    }

    // ── Generate Tab ────────────────────────────────────────────────────────────

    private Tab buildGenerateTab() {
        Tab tab = new Tab("🔑  Generate Keys");
        VBox content = new VBox(16);
        content.setPadding(new Insets(20));

        // Controls card
        VBox controlCard = card();
        Label cardTitle = boldLabel("Generation Settings");
        GridPane controls = new GridPane();
        controls.setHgap(16);
        controls.setVgap(10);

        editionCombo = new ComboBox<>(FXCollections.observableArrayList(EDITIONS));
        editionCombo.getSelectionModel().selectFirst();
        editionCombo.setMaxWidth(Double.MAX_VALUE);

        countSpinner = new Spinner<>(1, 100, 1);
        countSpinner.setEditable(true);
        countSpinner.setPrefWidth(120);

        Button generateBtn = new Button("⚡  Generate Keys");
        generateBtn.setStyle("-fx-background-color:#2980B9; -fx-text-fill:white; -fx-font-size:14px; -fx-font-weight:bold; -fx-background-radius:8; -fx-padding:10 24; -fx-cursor:hand;");
        generateBtn.setOnAction(e -> generateKeys());

        controls.add(formLabel("Edition:"), 0, 0);
        controls.add(editionCombo, 1, 0);
        controls.add(formLabel("Count:"), 0, 1);
        controls.add(countSpinner, 1, 1);

        controlCard.getChildren().addAll(cardTitle, controls, generateBtn);

        // Keys list card
        VBox keysCard = card();
        HBox keysHeader = new HBox(10);
        keysHeader.setAlignment(Pos.CENTER_LEFT);
        Label keysTitle = boldLabel("Generated Keys");
        HBox.setHgrow(keysTitle, Priority.ALWAYS);
        Button copyAllBtn = actionButton("📋 Copy All", "#27AE60");
        Button exportBtn  = actionButton("💾 Export TXT", "#E67E22");
        Button clearBtn   = actionButton("🗑 Clear", "#E74C3C");
        copyAllBtn.setOnAction(e -> copyAllKeys());
        exportBtn.setOnAction(e  -> exportKeys());
        clearBtn.setOnAction(e   -> clearKeys());
        keysHeader.getChildren().addAll(keysTitle, copyAllBtn, exportBtn, clearBtn);

        keyList = new ListView<>(generatedKeys);
        keyList.setPrefHeight(300);
        keyList.setStyle("-fx-font-family:'Courier New'; -fx-font-size:14px;");
        keyList.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(String key, boolean empty) {
                super.updateItem(key, empty);
                if (empty || key == null) { setText(null); setStyle(""); return; }
                setText(key);
                boolean valid = LicenseManager.isValidKeyFormat(key) && LicenseManager.verifyKeyChecksum(key);
                setStyle(valid ?
                    "-fx-text-fill:#27AE60; -fx-font-weight:bold;" :
                    "-fx-text-fill:#E74C3C;");
            }
        });

        // Right-click context menu
        ContextMenu ctx = new ContextMenu();
        MenuItem copyItem = new MenuItem("Copy Key");
        copyItem.setOnAction(e -> {
            String selected = keyList.getSelectionModel().getSelectedItem();
            if (selected != null) copyToClipboard(selected);
        });
        ctx.getItems().add(copyItem);
        keyList.setContextMenu(ctx);

        keysCard.getChildren().addAll(keysHeader, keyList);
        content.getChildren().addAll(controlCard, keysCard);

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background:transparent; -fx-background-color:transparent;");
        tab.setContent(scroll);
        return tab;
    }

    // ── Validate Tab ────────────────────────────────────────────────────────────

    private Tab buildValidateTab() {
        Tab tab = new Tab("✅  Validate Key");
        VBox content = new VBox(16);
        content.setPadding(new Insets(20));

        VBox validateCard = card();
        validateCard.getChildren().add(boldLabel("Validate a Serial Key"));

        VBox vField = new VBox(6);
        vField.getChildren().add(formLabel("SERIAL KEY"));
        validateField = new TextField();
        validateField.setPromptText("SPOS-XXXX-XXXX-XXXX-XXXX");
        validateField.setStyle("-fx-font-family:'Courier New'; -fx-font-size:16px; -fx-pref-height:46px;");
        vField.getChildren().add(validateField);

        Button validateBtn = new Button("🔍  Validate Key");
        validateBtn.setStyle("-fx-background-color:#2980B9; -fx-text-fill:white; -fx-font-size:14px; -fx-font-weight:bold; -fx-background-radius:8; -fx-padding:10 24; -fx-cursor:hand;");
        validateBtn.setOnAction(e -> validateKey());

        validateResult = new Label("");
        validateResult.setWrapText(true);
        validateResult.setVisible(false);
        validateResult.setManaged(false);

        validateCard.getChildren().addAll(vField, validateBtn, validateResult);

        // Decode section
        VBox decodeCard = card();
        decodeCard.getChildren().add(boldLabel("Key Structure"));
        TextArea decodeArea = new TextArea(
            "Serial Key Format: SPOS-TTTT-RRRR-RRRR-CCCC\n\n" +
            "SPOS = SmartPOS prefix\n" +
            "T    = Edition digit (position 5):\n" +
            "         1 = Starter     (1 terminal, 1-year subscription)\n" +
            "         2 = Professional (5 terminals, perpetual)\n" +
            "         3 = Enterprise   (unlimited, perpetual)\n" +
            "RRR  = Random hex digits\n" +
            "CCCC = HMAC-SHA256 checksum of body (first 4 hex chars)\n\n" +
            "Example:\n" +
            "  SPOS-2A4F-B3C8-D7E1-9F2A\n" +
            "         ↑ Edition 2 = Professional\n" +
            "              ↑↑↑↑↑↑↑↑↑↑↑↑ Random\n" +
            "                             ↑↑↑↑ Checksum\n\n" +
            "Keys are bound to the customer's machine via hardware fingerprint\n" +
            "embedded in the encrypted license file."
        );
        decodeArea.setEditable(false);
        decodeArea.setPrefHeight(200);
        decodeArea.setStyle("-fx-font-family:'Courier New'; -fx-font-size:12px;");
        decodeCard.getChildren().add(decodeArea);

        content.getChildren().addAll(validateCard, decodeCard);
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background:transparent; -fx-background-color:transparent;");
        tab.setContent(scroll);
        return tab;
    }

    // ── About Tab ───────────────────────────────────────────────────────────────

    private Tab buildAboutTab() {
        Tab tab = new Tab("ℹ  About");
        VBox content = new VBox(16);
        content.setPadding(new Insets(20));

        VBox infoCard = card();
        infoCard.getChildren().add(boldLabel("About SmartPOS Licensing"));

        TextArea info = new TextArea(
            "SmartPOS License System v1.0\n" +
            "════════════════════════════════════════\n\n" +
            "SECURITY MODEL:\n" +
            "  • Serial keys are validated with HMAC-SHA256 checksums\n" +
            "  • License files are encrypted with AES-256-GCM\n" +
            "  • Key derivation uses hardware fingerprint + master secret\n" +
            "  • License is machine-tied (fingerprint in encrypted payload)\n" +
            "  • Trial state also encrypted to prevent date rollback\n\n" +
            "LICENSE TYPES:\n" +
            "  Starter     (1) – 1 terminal,  1-year, annual renewal\n" +
            "  Professional(2) – 5 terminals, perpetual\n" +
            "  Enterprise  (3) – unlimited,   perpetual\n\n" +
            "TRIAL:\n" +
            "  • 7-day trial starts on first run\n" +
            "  • Trial state stored encrypted in config/.trial\n" +
            "  • Trial tied to machine via hardware fingerprint\n\n" +
            "LICENSE FILES:\n" +
            "  config/smartpos.lic  – Encrypted license payload\n" +
            "  config/.trial        – Encrypted trial start date\n\n" +
            "DISTRIBUTION:\n" +
            "  This KeyGen tool must NEVER be shipped with the application.\n" +
            "  Compile it separately and keep it on the vendor's machine only.\n\n" +
            "CUSTOMIZATION:\n" +
            "  Change MASTER_SECRET in LicenseManager.java and KeyGenerator.java\n" +
            "  before building your release. Use a strong random 40+ char string."
        );
        info.setEditable(false);
        info.setPrefHeight(380);
        info.setStyle("-fx-font-family:'Courier New'; -fx-font-size:12px;");
        infoCard.getChildren().add(info);

        content.getChildren().add(infoCard);
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background:transparent; -fx-background-color:transparent;");
        tab.setContent(scroll);
        return tab;
    }

    // ── Actions ─────────────────────────────────────────────────────────────────

    private void generateKeys() {
        int idx    = editionCombo.getSelectionModel().getSelectedIndex();
        int edition = EDITION_CODES[Math.max(0, idx)];
        int count  = countSpinner.getValue();

        List<String> newKeys = new ArrayList<>();
        int failed = 0;
        for (int i = 0; i < count; i++) {
            try {
                newKeys.add(KeyGenerator.generateKey(edition));
            } catch (Exception e) {
                failed++;
            }
        }
        generatedKeys.addAll(newKeys);
        statusLabel.setText("Generated " + newKeys.size() + " key(s)" +
            (failed > 0 ? " (" + failed + " failed)" : "") +
            ". Total: " + generatedKeys.size());
        keyList.scrollTo(generatedKeys.size() - 1);
    }

    private void validateKey() {
        String key = validateField.getText().trim();
        boolean formatOk = LicenseManager.isValidKeyFormat(key);
        boolean checksumOk = false;
        if (formatOk) {
            try { checksumOk = LicenseManager.verifyKeyChecksum(key); }
            catch (Exception ignored) {}
        }

        validateResult.setVisible(true);
        validateResult.setManaged(true);

        if (!formatOk) {
            validateResult.setText("❌  INVALID FORMAT\n\nExpected: SPOS-XXXX-XXXX-XXXX-XXXX\nReceived: " + key);
            validateResult.setStyle("-fx-background-color:#FDEDEC; -fx-text-fill:#922B21; -fx-background-radius:8; -fx-padding:12 16;");
        } else if (!checksumOk) {
            validateResult.setText("❌  CHECKSUM FAILED\n\nThe format is correct but the checksum is invalid.\nThis key may be forged or mistyped.");
            validateResult.setStyle("-fx-background-color:#FDEDEC; -fx-text-fill:#922B21; -fx-background-radius:8; -fx-padding:12 16;");
        } else {
            char typeChar = key.toUpperCase().charAt(5);
            String edition = switch(typeChar) {
                case '1' -> "Starter (1 terminal, 1-year)";
                case '2' -> "Professional (5 terminals, perpetual)";
                case '3' -> "Enterprise (unlimited, perpetual)";
                default  -> "Unknown";
            };
            validateResult.setText(
                "✅  VALID KEY\n\n" +
                "Serial Key: " + key + "\n" +
                "Edition:    " + edition + "\n" +
                "Checksum:   PASS\n\n" +
                "This key is genuine and can be activated on a customer machine.");
            validateResult.setStyle("-fx-background-color:#EAFAF1; -fx-text-fill:#1E8449; -fx-background-radius:8; -fx-padding:12 16; -fx-font-family:'Courier New';");
        }
    }

    private void copyAllKeys() {
        if (generatedKeys.isEmpty()) { statusLabel.setText("No keys to copy."); return; }
        copyToClipboard(String.join("\n", generatedKeys));
        statusLabel.setText("Copied " + generatedKeys.size() + " key(s) to clipboard.");
    }

    private void clearKeys() {
        generatedKeys.clear();
        statusLabel.setText("Cleared.");
    }

    private void exportKeys() {
        if (generatedKeys.isEmpty()) { statusLabel.setText("No keys to export."); return; }
        FileChooser fc = new FileChooser();
        fc.setTitle("Export Keys");
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        fc.setInitialFileName("smartpos_keys_" + ts + ".txt");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Text files", "*.txt"));
        File f = fc.showSaveDialog(null);
        if (f == null) return;
        try (PrintWriter pw = new PrintWriter(new FileWriter(f))) {
            pw.println("SmartPOS License Keys – Generated " + LocalDateTime.now());
            pw.println("Edition: " + editionCombo.getValue());
            pw.println("═".repeat(60));
            for (String key : generatedKeys) pw.println(key);
            statusLabel.setText("Exported " + generatedKeys.size() + " key(s) to " + f.getName());
        } catch (Exception e) {
            statusLabel.setText("Export failed: " + e.getMessage());
        }
    }

    private void copyToClipboard(String text) {
        ClipboardContent cc = new ClipboardContent();
        cc.putString(text);
        Clipboard.getSystemClipboard().setContent(cc);
    }

    // ── UI helpers ───────────────────────────────────────────────────────────────

    private VBox card() {
        VBox v = new VBox(12);
        v.setStyle("-fx-background-color:white; -fx-background-radius:12; " +
                   "-fx-padding:20; -fx-effect:dropshadow(gaussian,rgba(0,0,0,0.08),8,0,0,2);");
        return v;
    }

    private Label boldLabel(String text) {
        Label l = new Label(text);
        l.setStyle("-fx-font-size:15px; -fx-font-weight:bold; -fx-text-fill:#2C3E50;");
        return l;
    }

    private Label formLabel(String text) {
        Label l = new Label(text);
        l.setStyle("-fx-font-size:11px; -fx-font-weight:bold; -fx-text-fill:#7F8C8D;");
        return l;
    }

    private Button actionButton(String text, String color) {
        Button b = new Button(text);
        b.setStyle("-fx-background-color:" + color + "; -fx-text-fill:white; " +
                   "-fx-font-size:12px; -fx-font-weight:bold; " +
                   "-fx-background-radius:6; -fx-padding:6 12; -fx-cursor:hand;");
        return b;
    }

    public static void main(String[] args) {
        launch(args);
    }
}
