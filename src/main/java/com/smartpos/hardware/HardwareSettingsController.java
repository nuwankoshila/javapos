package com.smartpos.hardware;

import com.smartpos.app.AppAlerts;
import com.smartpos.utilities.PrintService;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;

import java.net.URL;
import java.util.Arrays;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

/**
 * Hardware configuration screen: printers, barcode scanners, receipt format.
 */
public class HardwareSettingsController implements Initializable {

    @FXML private ComboBox<String> defaultPrinterCombo;
    @FXML private ComboBox<String> receiptWidthCombo;
    @FXML private ComboBox<String> scannerPortCombo;
    @FXML private ComboBox<String> scannerBaudCombo;
    @FXML private Label            printerStatusLabel;
    @FXML private Label            scannerStatusLabel;
    @FXML private Spinner<Integer> printCopiesSpinner;
    @FXML private CheckBox         autoOpenPdfCheck;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        loadPrinters();
        loadSerialPorts();
        setupBaudRates();
        receiptWidthCombo.setItems(FXCollections.observableArrayList("80mm Thermal","58mm Thermal","A4","Letter"));
        receiptWidthCombo.getSelectionModel().selectFirst();
        if (printCopiesSpinner != null)
            printCopiesSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 10, 1));
    }

    private void loadPrinters() {
        Task<List<String>> t = new Task<>() {
            @Override protected List<String> call() {
                return Arrays.stream(java.awt.print.PrinterJob.lookupPrintServices())
                    .map(javax.print.PrintService::getName)
                    .collect(Collectors.toList());
            }
        };
        t.setOnSucceeded(e -> {
            List<String> printers = t.getValue();
            printers.add(0, "Default Printer");
            if (defaultPrinterCombo != null) {
                defaultPrinterCombo.setItems(FXCollections.observableArrayList(printers));
                defaultPrinterCombo.getSelectionModel().selectFirst();
            }
            if (printerStatusLabel != null)
                printerStatusLabel.setText("Found " + (printers.size()-1) + " printer(s)");
        });
        new Thread(t).start();
    }

    private void loadSerialPorts() {
        Task<List<String>> t = new Task<>() {
            @Override protected List<String> call() { return BarcodeScanner.listSerialPorts(); }
        };
        t.setOnSucceeded(e -> {
            List<String> ports = t.getValue();
            ports.add(0, "None (USB/HID Only)");
            if (scannerPortCombo != null) {
                scannerPortCombo.setItems(FXCollections.observableArrayList(ports));
                scannerPortCombo.getSelectionModel().selectFirst();
            }
        });
        new Thread(t).start();
    }

    private void setupBaudRates() {
        if (scannerBaudCombo != null) {
            scannerBaudCombo.setItems(FXCollections.observableArrayList(
                "9600", "19200", "38400", "57600", "115200"));
            scannerBaudCombo.getSelectionModel().selectFirst();
        }
    }

    @FXML private void testPrinter() {
        String printer = defaultPrinterCombo != null ? defaultPrinterCombo.getValue() : null;
        Task<Void> t = new Task<>() {
            @Override protected Void call() throws Exception {
                // Print a test page
                java.awt.print.PrinterJob job = java.awt.print.PrinterJob.getPrinterJob();
                if (printer != null && !"Default Printer".equals(printer)) {
                    for (javax.print.PrintService ps : java.awt.print.PrinterJob.lookupPrintServices()) {
                        if (ps.getName().equals(printer)) { job.setPrintService(ps); break; }
                    }
                }
                job.setJobName("SmartPOS Test Page");
                job.setPrintable((g, pf, page) -> {
                    if (page > 0) return java.awt.print.Printable.NO_SUCH_PAGE;
                    java.awt.Graphics2D g2 = (java.awt.Graphics2D) g;
                    g2.translate(pf.getImageableX(), pf.getImageableY());
                    g2.setFont(new java.awt.Font("Monospaced", java.awt.Font.BOLD, 14));
                    g2.drawString("SmartPOS Test Page", 10, 30);
                    g2.setFont(new java.awt.Font("Monospaced", java.awt.Font.PLAIN, 11));
                    g2.drawString("Printer: " + (printer != null ? printer : "Default"), 10, 50);
                    g2.drawString("If you see this, printing is working!", 10, 70);
                    g2.drawString("SmartPOS v1.1 - " + java.time.LocalDateTime.now(), 10, 90);
                    return java.awt.print.Printable.PAGE_EXISTS;
                });
                job.print();
                return null;
            }
        };
        t.setOnSucceeded(e -> AppAlerts.info("Test page sent to printer successfully!"));
        t.setOnFailed(e -> AppAlerts.error("Test print failed: " + t.getException().getMessage()));
        new Thread(t).start();
    }

    @FXML private void testSerialScanner() {
        if (scannerPortCombo == null) return;
        String portEntry = scannerPortCombo.getValue();
        if (portEntry == null || portEntry.startsWith("None")) {
            AppAlerts.info("No serial port selected.\n\nFor USB/HID scanners (most common), no configuration is needed.\nJust scan a barcode in the POS Barcode field.");
            return;
        }
        // Extract port name from combo entry
        String portName = portEntry.split("\\s")[0];
        int    baud     = Integer.parseInt(scannerBaudCombo.getValue() != null ? scannerBaudCombo.getValue() : "9600");

        boolean started = BarcodeScanner.startSerialScanner(portName, baud, barcode -> {
            javafx.application.Platform.runLater(() -> {
                AppAlerts.info("Serial Scanner Test", "Received barcode: " + barcode);
                if (scannerStatusLabel != null)
                    scannerStatusLabel.setText("✓ Received: " + barcode);
            });
        });

        if (started) {
            if (scannerStatusLabel != null)
                scannerStatusLabel.setText("✓ Listening on " + portName + "... Scan something!");
            AppAlerts.info("Serial scanner opened on " + portName + ".\nScan a barcode to test.");
        } else {
            AppAlerts.error("Failed to open serial port: " + portName + "\nCheck the port name and that it's not in use.");
        }
    }

    @FXML private void stopSerialScanner() {
        BarcodeScanner.stopSerialScanner();
        if (scannerStatusLabel != null) scannerStatusLabel.setText("Serial scanner stopped.");
    }

    @FXML private void refreshPrinters() { loadPrinters(); }
    @FXML private void refreshPorts()    { loadSerialPorts(); }
}