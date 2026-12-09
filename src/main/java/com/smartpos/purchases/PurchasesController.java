package com.smartpos.purchases;

import com.smartpos.app.AppAlerts;
import com.smartpos.database.DatabaseManager;
import com.smartpos.utilities.AppConfig;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;

import java.math.BigDecimal;
import java.net.URL;
import java.sql.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

public class PurchasesController implements Initializable {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private final String sym = AppConfig.getCurrencySymbol();

    @FXML private DatePicker fromDate, toDate;
    @FXML private ComboBox<String>    statusFilter;
    @FXML private TableView<PORow>    purchasesTable;
    @FXML private TableColumn<PORow, String> colPONo, colSupplier, colDate, colTotal, colPaid, colStatus, colPayStatus;
    @FXML private TableColumn<PORow, Void>   colActions;

    private ObservableList<PORow> all      = FXCollections.observableArrayList();
    private ObservableList<PORow> filtered = FXCollections.observableArrayList();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setupTable();
        statusFilter.setItems(FXCollections.observableArrayList("All","PENDING","RECEIVED","PARTIAL","CANCELLED"));
        statusFilter.getSelectionModel().selectFirst();
        fromDate.setValue(LocalDate.now().withDayOfMonth(1));
        toDate.setValue(LocalDate.now());
        loadPurchases();
    }

    private void setupTable() {
        colPONo.setCellValueFactory(d       -> new SimpleStringProperty(d.getValue().poNo));
        colSupplier.setCellValueFactory(d   -> new SimpleStringProperty(d.getValue().supplier));
        colDate.setCellValueFactory(d       -> new SimpleStringProperty(d.getValue().date));
        colTotal.setCellValueFactory(d      -> new SimpleStringProperty(sym + " " + fmt(d.getValue().total)));
        colPaid.setCellValueFactory(d       -> new SimpleStringProperty(sym + " " + fmt(d.getValue().paid)));
        colStatus.setCellValueFactory(d     -> new SimpleStringProperty(d.getValue().status));
        colPayStatus.setCellValueFactory(d  -> new SimpleStringProperty(d.getValue().payStatus));

        colActions.setCellFactory(col -> new TableCell<>() {
            final Button viewBtn = new Button("View");
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                viewBtn.setStyle("-fx-font-size:11px;-fx-background-color:#EBF5FB;-fx-background-radius:5;-fx-cursor:hand;-fx-padding:3 8;");
                setGraphic(viewBtn);
            }
        });

        purchasesTable.setItems(filtered);
    }

    private void loadPurchases() {
        LocalDate from = fromDate.getValue() != null ? fromDate.getValue() : LocalDate.now().withDayOfMonth(1);
        LocalDate to   = toDate.getValue()   != null ? toDate.getValue()   : LocalDate.now();

        Task<List<PORow>> task = new Task<>() {
            @Override protected List<PORow> call() { return queryPurchases(from, to); }
        };
        task.setOnSucceeded(e -> { all.setAll(task.getValue()); filtered.setAll(all); });
        new Thread(task).start();
    }

    private List<PORow> queryPurchases(LocalDate from, LocalDate to) {
        List<PORow> list = new ArrayList<>();
        String sql = """
            SELECT p.id, p.purchase_no, COALESCE(p.supplier_name, s.name, 'Unknown') AS supplier_name,
                   p.purchase_date, p.total_amount, p.paid_amount, p.status, p.payment_status
            FROM purchases p
            LEFT JOIN suppliers s ON p.supplier_id = s.id
            WHERE p.purchase_date BETWEEN ? AND ?
            ORDER BY p.purchase_date DESC
            """;
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    PORow r = new PORow();
                    r.id        = rs.getString("id");
                    r.poNo      = rs.getString("purchase_no");
                    r.supplier  = rs.getString("supplier_name");
                    Date d = rs.getDate("purchase_date");
                    r.date      = d != null ? d.toLocalDate().format(DATE_FMT) : "";
                    r.total     = rs.getBigDecimal("total_amount");
                    r.paid      = rs.getBigDecimal("paid_amount");
                    r.status    = rs.getString("status");
                    r.payStatus = rs.getString("payment_status");
                    list.add(r);
                }
            }
        } catch (Exception e) { /* ignore */ }
        return list;
    }

    @FXML private void newPurchase() { AppAlerts.info("Purchase Order form – open in full module."); }

    private String fmt(BigDecimal v) { return v != null ? String.format("%,.2f", v) : "0.00"; }

    public static class PORow {
        public String id, poNo, supplier, date, status, payStatus;
        public BigDecimal total, paid;
    }
}
