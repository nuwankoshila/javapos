package com.smartpos.sales;

import com.smartpos.app.AppAlerts;
import com.smartpos.models.Models.Sale;
import com.smartpos.models.Models.SaleItem;
import com.smartpos.repositories.SaleRepository;
import com.smartpos.security.SessionManager;
import com.smartpos.utilities.AppConfig;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.net.URL;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.ResourceBundle;

public class SalesHistoryController implements Initializable {

    @FXML private DatePicker fromDatePicker, toDatePicker;
    @FXML private ComboBox<String> cashierFilter, statusFilter;
    @FXML private TextField        searchField;
    @FXML private Label            summaryLabel, totalSalesLabel, totalProfitLabel, totalCountLabel, totalDiscountLabel;
    @FXML private VBox             saleDetailPanel;

    @FXML private TableView<Sale>              salesTable;
    @FXML private TableColumn<Sale, String>    colSaleNo, colDate, colTime, colTerminal, colCashier,
                                               colCustomer, colItems, colSubtotal, colDiscount, colTotal,
                                               colStatus, colOffline;

    private final SaleRepository saleRepo = new SaleRepository();
    private ObservableList<Sale> allSales     = FXCollections.observableArrayList();
    private ObservableList<Sale> filteredSales = FXCollections.observableArrayList();

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setupTable();
        setupFilters();
        filterToday();
    }

    private void setupTable() {
        String sym = AppConfig.getCurrencySymbol();
        colSaleNo.setCellValueFactory(d   -> new SimpleStringProperty(d.getValue().getSaleNo()));
        colDate.setCellValueFactory(d     -> new SimpleStringProperty(
            d.getValue().getSaleDate() != null ? d.getValue().getSaleDate().format(DATE_FMT) : ""));
        colTime.setCellValueFactory(d     -> new SimpleStringProperty(
            d.getValue().getSaleTime() != null ? d.getValue().getSaleTime().format(TIME_FMT) : ""));
        colTerminal.setCellValueFactory(d -> new SimpleStringProperty(nvl(d.getValue().getTerminalId())));
        colCashier.setCellValueFactory(d  -> new SimpleStringProperty(nvl(d.getValue().getCashierName())));
        colCustomer.setCellValueFactory(d -> new SimpleStringProperty(nvl(d.getValue().getCustomerName(), "Walk-in")));
        colItems.setCellValueFactory(d    -> new SimpleStringProperty(
            d.getValue().getItems() != null ? String.valueOf(d.getValue().getItems().size()) : "—"));
        colSubtotal.setCellValueFactory(d -> new SimpleStringProperty(sym + " " + fmt(d.getValue().getSubtotal())));
        colDiscount.setCellValueFactory(d -> new SimpleStringProperty(sym + " " + fmt(d.getValue().getDiscountAmount())));
        colTotal.setCellValueFactory(d    -> new SimpleStringProperty(sym + " " + fmt(d.getValue().getTotalAmount())));
        colOffline.setCellValueFactory(d  -> new SimpleStringProperty(d.getValue().isOfflineSale() ? "Offline" : "Online"));

        // Status badge
        colStatus.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String s, boolean empty) {
                super.updateItem(s, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) { setText(null); setStyle(""); return; }
                Sale sale = (Sale) getTableRow().getItem();
                setText(sale.getStatus());
                setStyle(switch (nvl(sale.getStatus())) {
                    case "COMPLETED"  -> "-fx-text-fill:#27AE60; -fx-font-weight:bold;";
                    case "CANCELLED"  -> "-fx-text-fill:#E74C3C; -fx-font-weight:bold;";
                    case "SUSPENDED"  -> "-fx-text-fill:#E67E22; -fx-font-weight:bold;";
                    case "REFUNDED"   -> "-fx-text-fill:#9B59B6; -fx-font-weight:bold;";
                    default           -> "";
                });
            }
        });
        colStatus.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getStatus()));

        salesTable.setItems(filteredSales);
        salesTable.getSelectionModel().selectedItemProperty().addListener((obs, old, sale) -> {
            if (sale != null) showSaleDetail(sale);
        });
    }

    private void setupFilters() {
        statusFilter.setItems(FXCollections.observableArrayList(
            "All", "COMPLETED", "CANCELLED", "SUSPENDED", "REFUNDED"
        ));
        statusFilter.getSelectionModel().selectFirst();

        // Hide refund button for cashiers
        if (!SessionManager.getInstance().isManagerOrAbove()) {
            // Handled in FXML visibility
        }
    }

    // ── Filter actions ─────────────────────────────────────────────────────────

    @FXML private void filterToday() {
        LocalDate today = LocalDate.now();
        fromDatePicker.setValue(today);
        toDatePicker.setValue(today);
        applyFilter();
    }

    @FXML private void filterMonth() {
        LocalDate today = LocalDate.now();
        fromDatePicker.setValue(today.withDayOfMonth(1));
        toDatePicker.setValue(today);
        applyFilter();
    }

    @FXML private void onSearch() { applyFilters(); }

    @FXML private void applyFilter() {
        LocalDate from = fromDatePicker.getValue() != null ? fromDatePicker.getValue() : LocalDate.now();
        LocalDate to   = toDatePicker.getValue()   != null ? toDatePicker.getValue()   : LocalDate.now();

        Task<List<Sale>> task = new Task<>() {
            @Override protected List<Sale> call() { return saleRepo.findByDateRange(from, to); }
        };
        task.setOnSucceeded(e -> {
            allSales.setAll(task.getValue());
            applyFilters();
        });
        new Thread(task).start();
    }

    private void applyFilters() {
        String query  = searchField.getText().trim().toLowerCase();
        String status = statusFilter.getValue();

        filteredSales.setAll(allSales.stream()
            .filter(s -> query.isEmpty() ||
                s.getSaleNo().toLowerCase().contains(query) ||
                (s.getCashierName() != null && s.getCashierName().toLowerCase().contains(query)) ||
                (s.getCustomerName() != null && s.getCustomerName().toLowerCase().contains(query)))
            .filter(s -> "All".equals(status) || status == null || status.equals(s.getStatus()))
            .toList()
        );

        updateSummary();
    }

    private void updateSummary() {
        BigDecimal totalSales   = filteredSales.stream().map(Sale::getTotalAmount)   .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalProfit  = filteredSales.stream().map(Sale::getProfitAmount)  .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalDiscount= filteredSales.stream().map(Sale::getDiscountAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        int count               = filteredSales.size();

        String sym = AppConfig.getCurrencySymbol();
        totalSalesLabel   .setText(sym + " " + fmt(totalSales));
        totalProfitLabel  .setText(sym + " " + fmt(totalProfit));
        totalCountLabel   .setText(String.valueOf(count));
        totalDiscountLabel.setText(sym + " " + fmt(totalDiscount));
        summaryLabel      .setText(count + " records");
    }

    // ── Sale detail panel ──────────────────────────────────────────────────────

    private void showSaleDetail(Sale sale) {
        Task<Sale> task = new Task<>() {
            @Override protected Sale call() {
                List<SaleItem> items = saleRepo.loadItems(sale.getId());
                sale.setItems(items);
                sale.setPayments(saleRepo.loadPayments(sale.getId()));
                return sale;
            }
        };
        task.setOnSucceeded(e -> buildDetailPanel(task.getValue()));
        new Thread(task).start();
    }

    private void buildDetailPanel(Sale sale) {
        saleDetailPanel.getChildren().clear();
        String sym = AppConfig.getCurrencySymbol();

        // Header
        VBox header = new VBox(4);
        header.setStyle("-fx-padding:12 16; -fx-background-color:#F8FAFC; -fx-border-color:#DEE2E6; -fx-border-width:0 0 1 0;");
        header.getChildren().addAll(
            lbl(sale.getSaleNo(), "-fx-font-size:16px; -fx-font-weight:bold; -fx-text-fill:#2C3E50;"),
            lbl((sale.getSaleDate() != null ? sale.getSaleDate().format(DATE_FMT) : "") + " " +
                (sale.getSaleTime() != null ? sale.getSaleTime().format(TIME_FMT) : ""),
                "-fx-font-size:12px; -fx-text-fill:#7F8C8D;"),
            lbl("Cashier: " + nvl(sale.getCashierName()), "-fx-font-size:12px; -fx-text-fill:#7F8C8D;"),
            lbl("Customer: " + nvl(sale.getCustomerName(), "Walk-in"), "-fx-font-size:12px; -fx-text-fill:#7F8C8D;")
        );
        saleDetailPanel.getChildren().add(header);

        // Items
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        scroll.setStyle("-fx-background:transparent; -fx-background-color:transparent;");
        VBox itemsBox = new VBox(0);

        if (sale.getItems() != null) {
            for (SaleItem item : sale.getItems()) {
                HBox row = new HBox(8);
                row.setPadding(new Insets(8, 14, 8, 14));
                row.setStyle("-fx-border-color:#F0F4F8; -fx-border-width:0 0 1 0;");
                Label name = lbl(item.getProductName(), "-fx-font-size:13px; -fx-font-weight:bold;");
                HBox.setHgrow(name, Priority.ALWAYS);
                Label qty  = lbl(fmt0(item.getQuantity()) + " × " + sym + " " + fmt(item.getUnitPrice()),
                    "-fx-font-size:12px; -fx-text-fill:#7F8C8D;");
                Label sub  = lbl(sym + " " + fmt(item.getSubtotal()),
                    "-fx-font-size:13px; -fx-font-weight:bold; -fx-text-fill:#2980B9;");
                row.getChildren().addAll(name, qty, sub);
                itemsBox.getChildren().add(row);
            }
        }
        scroll.setContent(itemsBox);
        saleDetailPanel.getChildren().add(scroll);

        // Totals
        VBox totals = new VBox(6);
        totals.setStyle("-fx-padding:12 16; -fx-background-color:#F8FAFC; -fx-border-color:#DEE2E6; -fx-border-width:1 0 0 0;");
        totals.getChildren().addAll(
            summaryRow("Subtotal",  sym + " " + fmt(sale.getSubtotal())),
            summaryRow("Discount",  "−" + sym + " " + fmt(sale.getDiscountAmount())),
            summaryRow("Tax",       sym + " " + fmt(sale.getTaxAmount())),
            summaryRow("TOTAL",     sym + " " + fmt(sale.getTotalAmount()),
                "-fx-font-size:16px; -fx-font-weight:bold; -fx-text-fill:#2C3E50;",
                "-fx-font-size:16px; -fx-font-weight:bold; -fx-text-fill:#2980B9;"),
            summaryRow("Paid",      sym + " " + fmt(sale.getPaidAmount())),
            summaryRow("Change",    sym + " " + fmt(sale.getChangeAmount()))
        );
        saleDetailPanel.getChildren().add(totals);
    }

    private HBox summaryRow(String label, String value) {
        return summaryRow(label, value,
            "-fx-font-size:13px; -fx-text-fill:#7F8C8D;",
            "-fx-font-size:13px; -fx-text-fill:#2C3E50;");
    }

    private HBox summaryRow(String label, String value, String lblStyle, String valStyle) {
        HBox row = new HBox();
        Label l = lbl(label, lblStyle);
        Label v = lbl(value, valStyle);
        HBox.setHgrow(l, Priority.ALWAYS);
        row.getChildren().addAll(l, v);
        return row;
    }

    @FXML private void reprintReceipt() {
        Sale selected = salesTable.getSelectionModel().getSelectedItem();
        if (selected == null) { AppAlerts.warning("Select a sale to view/print."); return; }

        // Load full items and payments
        javafx.concurrent.Task<Void> task = new javafx.concurrent.Task<>() {
            @Override protected Void call() {
                selected.setItems(saleRepo.loadItems(selected.getId()));
                selected.setPayments(saleRepo.loadPayments(selected.getId()));
                return null;
            }
        };
        task.setOnSucceeded(e -> {
            // Show print/save dialog
            Alert choice = new Alert(Alert.AlertType.CONFIRMATION);
            choice.setTitle("Receipt Options");
            choice.setHeaderText("Receipt: " + selected.getSaleNo());
            ButtonType printRecBtn = new ButtonType("🖨 Print Receipt",  ButtonBar.ButtonData.LEFT);
            ButtonType pdfRecBtn   = new ButtonType("💾 Save PDF Receipt", ButtonBar.ButtonData.LEFT);
            ButtonType printInvBtn = new ButtonType("🖨 Print Invoice",  ButtonBar.ButtonData.LEFT);
            ButtonType pdfInvBtn   = new ButtonType("💾 Save PDF Invoice", ButtonBar.ButtonData.LEFT);
            ButtonType cancelBtn   = new ButtonType("Cancel",             ButtonBar.ButtonData.CANCEL_CLOSE);
            choice.getButtonTypes().setAll(printRecBtn, pdfRecBtn, printInvBtn, pdfInvBtn, cancelBtn);

            choice.showAndWait().ifPresent(btn -> {
                if (btn == printRecBtn) {
                    new Thread(() -> javafx.application.Platform.runLater(() ->
                        com.smartpos.utilities.PrintDialog.printOrSaveReceipt(selected))).start();
                } else if (btn == pdfRecBtn) {
                    new Thread(() -> {
                        String path = com.smartpos.utilities.PrintService.saveReceiptAsPdf(
                            selected, System.getProperty("user.home") + "/SmartPOS_PDFs");
                        com.smartpos.utilities.PrintService.openWithSystemDefault(path);
                        javafx.application.Platform.runLater(() ->
                            AppAlerts.info("PDF saved to:\n" + path));
                    }).start();
                } else if (btn == printInvBtn) {
                    new Thread(() -> javafx.application.Platform.runLater(() ->
                        com.smartpos.utilities.PrintDialog.printOrSaveInvoice(selected))).start();
                } else if (btn == pdfInvBtn) {
                    new Thread(() -> {
                        String path = com.smartpos.utilities.PrintService.saveInvoiceAsPdf(
                            selected, System.getProperty("user.home") + "/SmartPOS_PDFs");
                        com.smartpos.utilities.PrintService.openWithSystemDefault(path);
                        javafx.application.Platform.runLater(() ->
                            AppAlerts.info("PDF saved to:\n" + path));
                    }).start();
                }
            });
        });
        new Thread(task).start();
    }

    @FXML private void processRefund() {
        Sale selected = salesTable.getSelectionModel().getSelectedItem();
        if (selected == null) { AppAlerts.warning("Select a sale to refund."); return; }
        if (!SessionManager.getInstance().isManagerOrAbove()) {
            AppAlerts.error("You do not have permission to process refunds."); return;
        }
        AppAlerts.info("Refund for " + selected.getSaleNo() + "\n(Return module coming soon)");
    }

    @FXML private void exportSales() { AppAlerts.info("Export coming soon"); }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private Label lbl(String text, String style) {
        Label l = new Label(text);
        l.setStyle(style);
        l.setWrapText(true);
        return l;
    }

    private String nvl(String s)              { return s != null ? s : ""; }
    private String nvl(String s, String def)  { return (s == null || s.isBlank()) ? def : s; }
    private String fmt(BigDecimal v)           { return v != null ? String.format("%,.2f", v) : "0.00"; }
    private String fmt0(BigDecimal v)          { return v != null ? String.format("%,.0f", v) : "0"; }
}
