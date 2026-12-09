package com.smartpos.products;

import com.smartpos.app.AppAlerts;
import com.smartpos.utilities.AppConfig;
import com.smartpos.utilities.BarcodeService;
import com.smartpos.utilities.BarcodeService.BarcodeEntry;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.embed.swing.SwingFXUtils;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.print.*;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.FileChooser;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.math.BigDecimal;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

/**
 * Controller for the Barcode Print / Label Manager screen.
 * Displays all products with their barcodes (auto-generated for those without one).
 * Supports:
 *   - View all product barcodes
 *   - Print individual or batch barcode labels
 *   - Export barcode images as PNG
 *   - Regenerate barcodes
 */
public class BarcodePrintController implements Initializable {

    @FXML private TextField        searchField;
    @FXML private ComboBox<String> filterCombo;
    @FXML private Label            countLabel, statusLabel;
    @FXML private Spinner<Integer> copiesSpinner;
    @FXML private CheckBox         showPriceCheck, showNameCheck, showCodeCheck;
    @FXML private ComboBox<String> labelSizeCombo;
    @FXML private Button           printSelectedBtn, printAllBtn, exportBtn, assignMissingBtn;

    @FXML private TableView<BarcodeEntry>              barcodeTable;
    @FXML private TableColumn<BarcodeEntry, String>    colName, colCode, colBarcode, colPrice, colType;
    @FXML private TableColumn<BarcodeEntry, Void>      colPreview, colActions;

    @FXML private VBox    previewPane;
    @FXML private ImageView barcodePreviewImage;
    @FXML private Label   previewNameLabel, previewPriceLabel, previewCodeLabel, previewBarcodeValueLabel;

    private ObservableList<BarcodeEntry> allEntries      = FXCollections.observableArrayList();
    private ObservableList<BarcodeEntry> filteredEntries = FXCollections.observableArrayList();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setupTable();
        setupControls();
        loadBarcodes();
    }

    private void setupTable() {
        String sym = AppConfig.getCurrencySymbol();

        colName.setCellValueFactory(d    -> new javafx.beans.property.SimpleStringProperty(d.getValue().productName));
        colCode.setCellValueFactory(d    -> new javafx.beans.property.SimpleStringProperty(nvl(d.getValue().productCode)));
        colBarcode.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(nvl(d.getValue().barcode)));
        colPrice.setCellValueFactory(d   -> new javafx.beans.property.SimpleStringProperty(
            sym + " " + (d.getValue().price != null ? String.format("%,.2f", d.getValue().price) : "0.00")));

        // Type column: "Original" vs "System Generated"
        colType.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String s, boolean empty) {
                super.updateItem(s, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setText(null); setStyle(""); return; }
                BarcodeEntry e = (BarcodeEntry) getTableRow().getItem();
                boolean isAuto = e.barcode != null && e.barcode.startsWith("200") &&
                                 e.barcode.length() == 13;
                setText(isAuto ? "🔧 Auto-Generated" : "✓ Original");
                setStyle(isAuto ?
                    "-fx-text-fill:#2980B9; -fx-font-size:11px; -fx-font-weight:bold;" :
                    "-fx-text-fill:#27AE60; -fx-font-size:11px; -fx-font-weight:bold;");
            }
        });
        colType.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(""));

        // Preview button
        colPreview.setCellFactory(col -> new TableCell<>() {
            final Button btn = new Button("👁 View");
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                BarcodeEntry e = getTableRow().getItem();
                if (e == null) { setGraphic(null); return; }
                btn.setStyle("-fx-font-size:11px;-fx-background-color:#EBF5FB;-fx-background-radius:5;-fx-cursor:hand;-fx-padding:3 8;");
                btn.setOnAction(ev -> showPreview(e));
                setGraphic(btn);
            }
        });

        // Actions
        colActions.setCellFactory(col -> new TableCell<>() {
            final Button printBtn  = new Button("🖨 Print");
            final Button exportBtn = new Button("⬇ PNG");
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                BarcodeEntry e = getTableRow().getItem();
                if (e == null) { setGraphic(null); return; }
                printBtn.setStyle("-fx-font-size:11px;-fx-background-color:#27AE60;-fx-text-fill:white;-fx-background-radius:5;-fx-cursor:hand;-fx-padding:3 8;");
                exportBtn.setStyle("-fx-font-size:11px;-fx-background-color:#E67E22;-fx-text-fill:white;-fx-background-radius:5;-fx-cursor:hand;-fx-padding:3 8;");
                printBtn.setOnAction(ev  -> printSingle(e));
                exportBtn.setOnAction(ev -> exportSingle(e));
                setGraphic(new HBox(6, printBtn, exportBtn));
            }
        });

        barcodeTable.setItems(filteredEntries);
        barcodeTable.getSelectionModel().selectedItemProperty().addListener((obs, old, e) -> {
            if (e != null) showPreview(e);
        });
        barcodeTable.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
    }

    private void setupControls() {
        filterCombo.setItems(FXCollections.observableArrayList("All", "Auto-Generated", "Original"));
        filterCombo.getSelectionModel().selectFirst();
        filterCombo.setOnAction(e -> applyFilter());

        labelSizeCombo.setItems(FXCollections.observableArrayList("Small (38×25mm)", "Medium (57×32mm)", "Large (90×29mm)"));
        labelSizeCombo.getSelectionModel().selectFirst();

        copiesSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 100, 1));
        showPriceCheck.setSelected(true);
        showNameCheck.setSelected(true);
        showCodeCheck.setSelected(true);
    }

    private void loadBarcodes() {
        statusLabel.setText("Loading barcodes...");
        Task<List<BarcodeEntry>> task = new Task<>() {
            @Override protected List<BarcodeEntry> call() {
                return BarcodeService.getAllProductBarcodes();
            }
        };
        task.setOnSucceeded(e -> {
            allEntries.setAll(task.getValue());
            applyFilter();
            statusLabel.setText("Loaded " + allEntries.size() + " products");
        });
        new Thread(task).start();
    }

    private void applyFilter() {
        String query  = searchField.getText().trim().toLowerCase();
        String filter = filterCombo.getValue();

        filteredEntries.setAll(allEntries.stream()
            .filter(e -> query.isEmpty() ||
                e.productName.toLowerCase().contains(query) ||
                (e.productCode != null && e.productCode.toLowerCase().contains(query)) ||
                (e.barcode != null && e.barcode.contains(query)))
            .filter(e -> {
                if ("All".equals(filter) || filter == null) return true;
                boolean isAuto = e.barcode != null && e.barcode.startsWith("200") && e.barcode.length() == 13;
                return "Auto-Generated".equals(filter) ? isAuto : !isAuto;
            })
            .collect(Collectors.toList())
        );
        countLabel.setText(filteredEntries.size() + " products");
    }

    @FXML private void onSearch() { applyFilter(); }

    // ── Preview ────────────────────────────────────────────────────────────────

    private void showPreview(BarcodeEntry entry) {
        if (entry.barcode == null || entry.barcode.isBlank()) return;
        Task<Image> task = new Task<>() {
            @Override protected Image call() {
                return BarcodeService.renderToFXImage(entry.barcode, 350, 120);
            }
        };
        task.setOnSucceeded(e -> {
            barcodePreviewImage.setImage(task.getValue());
            previewNameLabel.setText(entry.productName);
            previewBarcodeValueLabel.setText(entry.barcode);
            previewCodeLabel.setText("Code: " + nvl(entry.productCode));
            previewPriceLabel.setText(AppConfig.getCurrencySymbol() + " " +
                (entry.price != null ? String.format("%,.2f", entry.price) : "0.00"));
        });
        new Thread(task).start();
    }

    // ── Print ──────────────────────────────────────────────────────────────────

    @FXML private void printSelected() {
        List<BarcodeEntry> selected = new ArrayList<>(barcodeTable.getSelectionModel().getSelectedItems());
        if (selected.isEmpty()) { AppAlerts.warning("Select at least one product to print."); return; }
        printLabels(selected);
    }

    @FXML private void printAll() {
        if (!AppAlerts.confirm("Print All", "Print barcode labels for all " + filteredEntries.size() + " products?")) return;
        printLabels(new ArrayList<>(filteredEntries));
    }

    private void printSingle(BarcodeEntry entry) {
        printLabels(List.of(entry));
    }

    private void printLabels(List<BarcodeEntry> entries) {
        int copies = copiesSpinner.getValue();
        boolean showPrice = showPriceCheck.isSelected();
        boolean showName  = showNameCheck.isSelected();
        boolean showCode  = showCodeCheck.isSelected();

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                PrinterJob job = PrinterJob.createPrinterJob();
                if (job == null) throw new Exception("No printer available");

                // Show printer dialog on FX thread
                boolean[] proceedFlag = {false};
                Platform.runLater(() -> proceedFlag[0] = job.showPrintDialog(null));
                Thread.sleep(500); // wait for dialog
                if (!proceedFlag[0]) return null;

                for (BarcodeEntry entry : entries) {
                    for (int c = 0; c < copies; c++) {
                        Node label = buildPrintLabel(entry, showPrice, showName, showCode);
                        Platform.runLater(() -> {
                            job.printPage(label);
                        });
                        Thread.sleep(100);
                    }
                }
                Platform.runLater(() -> {
                    job.endJob();
                    AppAlerts.info("Printed " + (entries.size() * copies) + " label(s) successfully.");
                });
                return null;
            }
        };
        task.setOnFailed(e -> AppAlerts.error("Print failed: " + task.getException().getMessage()));
        new Thread(task).start();
    }

    private Node buildPrintLabel(BarcodeEntry entry, boolean showPrice, boolean showName, boolean showCode) {
        VBox label = new VBox(4);
        label.setAlignment(Pos.CENTER);
        label.setPadding(new Insets(8));
        label.setStyle("-fx-background-color:white; -fx-border-color:black; -fx-border-width:0.5;");
        label.setPrefWidth(200); label.setPrefHeight(100);

        if (showName) {
            Label nameLbl = new Label(entry.productName);
            nameLbl.setFont(Font.font("Arial", FontWeight.BOLD, 10));
            nameLbl.setMaxWidth(190);
            nameLbl.setWrapText(true);
            label.getChildren().add(nameLbl);
        }

        Image img = BarcodeService.renderToFXImage(entry.barcode, 190, 55);
        if (img != null) {
            ImageView iv = new ImageView(img);
            iv.setFitWidth(190); iv.setFitHeight(55);
            label.getChildren().add(iv);
        }

        Label barLbl = new Label(entry.barcode);
        barLbl.setFont(Font.font("Courier New", 8));
        label.getChildren().add(barLbl);

        if (showCode && entry.productCode != null && !entry.productCode.isBlank()) {
            Label codeLbl = new Label("Code: " + entry.productCode);
            codeLbl.setFont(Font.font("Arial", 8));
            label.getChildren().add(codeLbl);
        }

        if (showPrice && entry.price != null) {
            Label priceLbl = new Label(AppConfig.getCurrencySymbol() + " " + String.format("%,.2f", entry.price));
            priceLbl.setFont(Font.font("Arial", FontWeight.BOLD, 11));
            priceLbl.setTextFill(Color.web("#2C3E50"));
            label.getChildren().add(priceLbl);
        }

        return label;
    }

    // ── Export ─────────────────────────────────────────────────────────────────

    @FXML private void exportSelected() {
        List<BarcodeEntry> selected = new ArrayList<>(barcodeTable.getSelectionModel().getSelectedItems());
        if (selected.isEmpty()) { AppAlerts.warning("Select products to export."); return; }
        exportToFolder(selected);
    }

    private void exportSingle(BarcodeEntry entry) {
        FileChooser fc = new FileChooser();
        fc.setTitle("Save Barcode Image");
        fc.setInitialFileName(sanitize(entry.productName) + "_" + entry.barcode + ".png");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG Image", "*.png"));
        File file = fc.showSaveDialog(null);
        if (file == null) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                BufferedImage bi = BarcodeService.renderToBufferedImage(entry.barcode, 400, 150);
                if (bi != null) ImageIO.write(bi, "PNG", file);
                return null;
            }
        };
        task.setOnSucceeded(e -> AppAlerts.info("Barcode saved: " + file.getName()));
        task.setOnFailed(e -> AppAlerts.error("Export failed: " + task.getException().getMessage()));
        new Thread(task).start();
    }

    private void exportToFolder(List<BarcodeEntry> entries) {
        javafx.stage.DirectoryChooser dc = new javafx.stage.DirectoryChooser();
        dc.setTitle("Choose export folder");
        File dir = dc.showDialog(null);
        if (dir == null) return;

        Task<Integer> task = new Task<>() {
            @Override protected Integer call() throws Exception {
                int saved = 0;
                for (BarcodeEntry e : entries) {
                    if (e.barcode == null) continue;
                    BufferedImage bi = BarcodeService.renderToBufferedImage(e.barcode, 400, 150);
                    if (bi != null) {
                        File f = new File(dir, sanitize(e.productName) + "_" + e.barcode + ".png");
                        ImageIO.write(bi, "PNG", f);
                        saved++;
                    }
                }
                return saved;
            }
        };
        task.setOnSucceeded(e -> AppAlerts.info("Exported " + task.getValue() + " barcode images to:\n" + dir.getAbsolutePath()));
        task.setOnFailed(e -> AppAlerts.error("Export failed: " + task.getException().getMessage()));
        new Thread(task).start();
    }

    // ── Assign missing barcodes ────────────────────────────────────────────────

    @FXML private void assignMissingBarcodes() {
        statusLabel.setText("Assigning missing barcodes...");
        Task<Integer> task = new Task<>() {
            @Override protected Integer call() { return BarcodeService.assignMissingBarcodes(); }
        };
        task.setOnSucceeded(e -> {
            int count = task.getValue();
            statusLabel.setText("Assigned " + count + " new barcodes.");
            AppAlerts.info("Done! Assigned " + count + " auto-generated barcodes to products that were missing one.");
            loadBarcodes();
        });
        new Thread(task).start();
    }

    private String nvl(String s) { return s != null ? s : ""; }
    private String sanitize(String s) { return s != null ? s.replaceAll("[^a-zA-Z0-9_-]", "_") : "product"; }
}
