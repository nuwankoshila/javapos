package com.smartpos.utilities;

import com.smartpos.models.Models.Sale;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;

import javax.imageio.ImageIO;
// FIX 1: Removed "import javax.print.PrintService" — it clashes with
//         com.smartpos.utilities.PrintService which is in the same package.
//         The javax.print API is only used via fully-qualified names where needed.
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * PrintDialog - Reusable print/save dialog shown before printing any document.
 */
public final class PrintDialog {

    private PrintDialog() {}

    public enum DocumentType { RECEIPT, INVOICE, REPORT, BARCODE_LABELS }

    public static class PrintOptions {
        public String  printerName;
        public String  pageSize    = "80mm";
        public int     copies      = 1;
        public boolean savePdf     = false;
        public String  pdfPath;
        public boolean openAfterSave = true;
    }

    public static PrintOptions showReceiptDialog(Sale sale) {
        return showDialog(DocumentType.RECEIPT, sale, null, null);
    }

    public static PrintOptions showInvoiceDialog(Sale sale) {
        return showDialog(DocumentType.INVOICE, sale, null, null);
    }

    public static PrintOptions showReportDialog(String reportTitle) {
        return showDialog(DocumentType.REPORT, null, reportTitle, null);
    }

    public static PrintOptions showDialog(DocumentType docType, Sale sale,
                                           String title, List<BarcodeService.BarcodeEntry> barcodes) {
        AtomicBoolean confirmed = new AtomicBoolean(false);
        PrintOptions[] result   = {null};

        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.setTitle("Print / Save - " + docTypeLabel(docType));
        stage.setResizable(false);

        VBox root = new VBox(0);
        root.setStyle("-fx-background-color:#F0F4F8;");

        // Header
        HBox header = new HBox();
        header.setStyle("-fx-background-color:#1A2340; -fx-padding:14 20;");
        Label titleLbl = new Label("Print  " + docTypeLabel(docType));
        titleLbl.setStyle("-fx-font-size:16px; -fx-font-weight:bold; -fx-text-fill:white;");
        header.getChildren().add(titleLbl);
        root.getChildren().add(header);

        HBox body = new HBox(16);
        body.setPadding(new Insets(16));
        body.setStyle("-fx-background-color:#F0F4F8;");

        // Left: Preview
        VBox previewBox = new VBox(8);
        previewBox.setAlignment(Pos.TOP_CENTER);
        previewBox.setStyle("-fx-background-color:white; -fx-background-radius:8; -fx-padding:12; "
            + "-fx-effect:dropshadow(gaussian,rgba(0,0,0,0.1),6,0,0,2);");
        previewBox.setPrefWidth(220);

        Label previewTitle = new Label("Preview");
        previewTitle.setStyle("-fx-font-size:12px; -fx-font-weight:bold; -fx-text-fill:#7F8C8D;");

        ScrollPane previewScroll = new ScrollPane();
        previewScroll.setStyle("-fx-background:transparent;");
        previewScroll.setPrefHeight(400);
        previewScroll.setPrefWidth(200);

        ImageView previewImg = new ImageView();
        previewImg.setFitWidth(190);
        previewImg.setPreserveRatio(true);

        if (sale != null) {
            Task<Image> previewTask = new Task<>() {
                @Override protected Image call() throws Exception {
                    BufferedImage bi = renderPreview(sale, docType);
                    if (bi == null) return null;
                    // FIX 2: Use fully-qualified SwingFXUtils to avoid any import conflicts
                    return javafx.embed.swing.SwingFXUtils.toFXImage(bi, null);
                }
            };
            previewTask.setOnSucceeded(e -> {
                if (previewTask.getValue() != null) previewImg.setImage(previewTask.getValue());
            });
            new Thread(previewTask).start();
        }

        previewScroll.setContent(previewImg);
        previewBox.getChildren().addAll(previewTitle, previewScroll);

        // Right: Options
        VBox optionsBox = new VBox(16);
        optionsBox.setPrefWidth(300);

        // Printer selection
        VBox printerSection = section("Printer");
        ComboBox<String> printerCombo = new ComboBox<>();
        printerCombo.setMaxWidth(Double.MAX_VALUE);

        // FIX 3: Use fully-qualified java.awt.print.PrinterJob so it cannot
        //         clash with javax.print.PrintService or our own PrintService class.
        List<String> printers = Arrays.stream(java.awt.print.PrinterJob.lookupPrintServices())
            .map(javax.print.PrintService::getName)
            .collect(Collectors.toList());
        printers.add(0, "Default Printer");
        printerCombo.getItems().addAll(printers);
        printerCombo.getSelectionModel().selectFirst();
        printerCombo.setStyle("-fx-pref-height:36px;");
        printerSection.getChildren().add(printerCombo);

        // Page size
        VBox sizeSection = section("Page Size / Paper");
        ComboBox<String> sizeCombo = new ComboBox<>();
        switch (docType) {
            case RECEIPT -> sizeCombo.getItems().addAll("80mm Thermal", "58mm Thermal");
            case INVOICE, REPORT -> sizeCombo.getItems().addAll("A4 (210x297mm)", "Letter (216x279mm)", "A5 (148x210mm)");
            case BARCODE_LABELS  -> sizeCombo.getItems().addAll("A4 Labels", "Letter Labels", "Custom Label Roll");
        }
        sizeCombo.getSelectionModel().selectFirst();
        sizeCombo.setStyle("-fx-pref-height:36px;");
        sizeSection.getChildren().add(sizeCombo);

        // Copies
        VBox copiesSection = section("Copies");
        Spinner<Integer> copiesSpinner = new Spinner<>(1, 20, 1);
        copiesSpinner.setEditable(true);
        copiesSpinner.setPrefWidth(100);
        copiesSection.getChildren().add(copiesSpinner);

        // PDF save option
        VBox pdfSection = section("Save as PDF");
        CheckBox savePdfCheck   = new CheckBox("Also save as PDF");
        CheckBox openAfterCheck = new CheckBox("Open PDF after saving");
        openAfterCheck.setSelected(true);
        openAfterCheck.setDisable(true);

        Button browsePdfBtn = new Button("Choose Folder...");
        browsePdfBtn.setVisible(false);
        browsePdfBtn.setManaged(false);

        Label pdfPathLabel = new Label();
        pdfPathLabel.setStyle("-fx-font-size:10px; -fx-text-fill:#7F8C8D;");
        pdfPathLabel.setVisible(false);
        pdfPathLabel.setManaged(false);

        String[] pdfDir = { System.getProperty("user.home") + "/SmartPOS_PDFs" };

        savePdfCheck.setOnAction(e -> {
            boolean checked = savePdfCheck.isSelected();
            openAfterCheck.setDisable(!checked);
            browsePdfBtn.setVisible(checked); browsePdfBtn.setManaged(checked);
            pdfPathLabel.setVisible(checked); pdfPathLabel.setManaged(checked);
            if (checked) pdfPathLabel.setText("Save to: " + pdfDir[0]);
        });

        browsePdfBtn.setOnAction(e -> {
            DirectoryChooser dc = new DirectoryChooser();
            dc.setTitle("Choose PDF Save Folder");
            File chosen = dc.showDialog(stage);
            if (chosen != null) {
                pdfDir[0] = chosen.getAbsolutePath();
                pdfPathLabel.setText("Save to: " + pdfDir[0]);
            }
        });

        pdfSection.getChildren().addAll(savePdfCheck, openAfterCheck, browsePdfBtn, pdfPathLabel);
        optionsBox.getChildren().addAll(printerSection, sizeSection, copiesSection, pdfSection);
        body.getChildren().addAll(previewBox, optionsBox);
        root.getChildren().add(body);

        // Footer buttons
        HBox footer = new HBox(10);
        footer.setAlignment(Pos.CENTER_RIGHT);
        footer.setStyle("-fx-padding:12 20; -fx-background-color:white; "
            + "-fx-border-color:#DEE2E6; -fx-border-width:1 0 0 0;");

        Button cancelBtn = new Button("Cancel");
        cancelBtn.setStyle("-fx-background-color:#ECF0F1; -fx-text-fill:#2C3E50; -fx-font-size:13px; "
            + "-fx-background-radius:8; -fx-padding:10 24; -fx-cursor:hand;");
        cancelBtn.setOnAction(e -> stage.close());

        Button pdfOnlyBtn = new Button("Save PDF Only");
        pdfOnlyBtn.setStyle("-fx-background-color:#E67E22; -fx-text-fill:white; -fx-font-size:13px; "
            + "-fx-background-radius:8; -fx-padding:10 24; -fx-cursor:hand;");
        pdfOnlyBtn.setOnAction(e -> {
            PrintOptions opts = buildOptions(printerCombo, sizeCombo, copiesSpinner, true,
                openAfterCheck.isSelected(), pdfDir[0]);
            opts.printerName = null;
            result[0] = opts;
            confirmed.set(true);
            stage.close();
        });

        Button printBtn = new Button("Print Now");
        printBtn.setStyle("-fx-background-color:#2980B9; -fx-text-fill:white; -fx-font-size:13px; "
            + "-fx-font-weight:bold; -fx-background-radius:8; -fx-padding:10 24; -fx-cursor:hand;");
        printBtn.setDefaultButton(true);
        printBtn.setOnAction(e -> {
            result[0] = buildOptions(printerCombo, sizeCombo, copiesSpinner,
                savePdfCheck.isSelected(), openAfterCheck.isSelected(), pdfDir[0]);
            confirmed.set(true);
            stage.close();
        });

        footer.getChildren().addAll(cancelBtn, pdfOnlyBtn, printBtn);
        root.getChildren().add(footer);

        stage.setScene(new Scene(root));
        stage.showAndWait();

        return confirmed.get() ? result[0] : null;
    }

    public static boolean printOrSaveReceipt(Sale sale) {
        PrintOptions opts = showReceiptDialog(sale);
        if (opts == null) return false;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                if (opts.savePdf || opts.printerName == null) {
                    String path = com.smartpos.utilities.PrintService.saveReceiptAsPdf(sale, opts.pdfPath);
                    if (opts.openAfterSave) com.smartpos.utilities.PrintService.openWithSystemDefault(path);
                }
                if (opts.printerName != null) {
                    com.smartpos.utilities.PrintService.printReceipt(sale, opts.printerName, opts.copies);
                }
                return null;
            }
        };
        task.setOnFailed(e -> Platform.runLater(() ->
            com.smartpos.app.AppAlerts.error("Print/Save failed: " + task.getException().getMessage())));
        new Thread(task).start();
        return true;
    }

    public static boolean printOrSaveInvoice(Sale sale) {
        PrintOptions opts = showInvoiceDialog(sale);
        if (opts == null) return false;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                if (opts.savePdf || opts.printerName == null) {
                    String path = com.smartpos.utilities.PrintService.saveInvoiceAsPdf(sale, opts.pdfPath);
                    if (opts.openAfterSave) com.smartpos.utilities.PrintService.openWithSystemDefault(path);
                }
                if (opts.printerName != null) {
                    com.smartpos.utilities.PrintService.printReceipt(sale, opts.printerName, opts.copies);
                }
                return null;
            }
        };
        new Thread(task).start();
        return true;
    }

    private static PrintOptions buildOptions(ComboBox<String> printerCombo, ComboBox<String> sizeCombo,
                                              Spinner<Integer> copies, boolean savePdf,
                                              boolean openAfter, String pdfDir) {
        PrintOptions opts  = new PrintOptions();
        String printer     = printerCombo.getValue();
        opts.printerName   = "Default Printer".equals(printer) ? null : printer;
        opts.pageSize      = sizeCombo.getValue();
        opts.copies        = copies.getValue();
        opts.savePdf       = savePdf;
        opts.pdfPath       = pdfDir;
        opts.openAfterSave = openAfter;
        return opts;
    }

    private static VBox section(String title) {
        VBox box = new VBox(6);
        Label lbl = new Label(title.toUpperCase());
        lbl.setStyle("-fx-font-size:11px; -fx-font-weight:bold; -fx-text-fill:#7F8C8D;");
        box.getChildren().add(lbl);
        return box;
    }

    private static String docTypeLabel(DocumentType t) {
        return switch (t) {
            case RECEIPT        -> "Receipt";
            case INVOICE        -> "Invoice";
            case REPORT         -> "Report";
            case BARCODE_LABELS -> "Barcode Labels";
        };
    }

    private static BufferedImage renderPreview(Sale sale, DocumentType type) {
        try {
            if (type == DocumentType.INVOICE) {
                com.smartpos.utilities.PrintService.saveInvoiceAsPdf(sale, System.getProperty("java.io.tmpdir"));
            } else {
                com.smartpos.utilities.PrintService.saveReceiptAsPdf(sale, System.getProperty("java.io.tmpdir"));
            }
            BufferedImage bi = new BufferedImage(200, 400, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = bi.createGraphics();
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, 200, 400);
            g.setColor(java.awt.Color.BLACK);
            g.setFont(new java.awt.Font("Monospaced", java.awt.Font.BOLD, 11));
            g.drawString(AppConfig.getShopName(), 10, 20);
            g.setFont(new java.awt.Font("Monospaced", java.awt.Font.PLAIN, 9));
            g.drawString("Sale: " + sale.getSaleNo(), 10, 36);
            g.drawString("Total: " + AppConfig.getCurrencySymbol() + " "
                + String.format("%,.2f", sale.getTotalAmount()), 10, 52);
            g.drawString("-".repeat(28), 10, 64);
            if (sale.getItems() != null) {
                int y = 78;
                for (var item : sale.getItems()) {
                    if (y > 380) break;
                    g.drawString(truncate(item.getProductName(), 22), 10, y);
                    y += 14;
                }
            }
            g.dispose();
            return bi;
        } catch (Exception e) {
            return null;
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max - 1) + "~" : s;
    }
}