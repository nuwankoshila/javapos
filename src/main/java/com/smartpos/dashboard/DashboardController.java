package com.smartpos.dashboard;

import com.smartpos.database.DatabaseManager;
import com.smartpos.models.Models.*;
import com.smartpos.repositories.ProductRepository;
import com.smartpos.repositories.SaleRepository;
import com.smartpos.synchronization.SyncManager;
import com.smartpos.utilities.AppConfig;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.input.MouseEvent;

import java.math.BigDecimal;
import java.net.URL;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

public class DashboardController implements Initializable {

    @FXML private Label     todaySalesLabel, todayProfitLabel, transactionsLabel;
    @FXML private Label     avgSaleLabel, lowStockLabel, outStockLabel;
    @FXML private Label     totalProductsLabel, stockValueLabel, pendingSyncLabel;
    @FXML private Label     lastSyncLabel, dateRangeLabel;
    @FXML private DatePicker fromDate, toDate;

    @FXML private TableView<Sale>                recentSalesTable;
    @FXML private TableColumn<Sale, String>      colSaleNo, colSaleTime, colCashier, colSaleCustomer, colSaleTotal, colSaleStatus;

    @FXML private TableView<TopProduct>          topProductsTable;
    @FXML private TableColumn<TopProduct, String> colTopName, colTopQty, colTopRev;

    private final SaleRepository    saleRepo    = new SaleRepository();
    private final ProductRepository productRepo = new ProductRepository();
    private static final DateTimeFormatter TF   = DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setupColumns();
        filterToday();
    }

    private void setupColumns() {
        colSaleNo.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getSaleNo()));
        colSaleTime.setCellValueFactory(d -> new SimpleStringProperty(
            d.getValue().getSaleTime() != null ? d.getValue().getSaleTime().format(TF) : ""
        ));
        colCashier.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getCashierName()));
        colSaleCustomer.setCellValueFactory(d -> new SimpleStringProperty(nvl(d.getValue().getCustomerName(), "Walk-in")));
        colSaleTotal.setCellValueFactory(d -> new SimpleStringProperty(
            AppConfig.getCurrencySymbol() + " " + fmt(d.getValue().getTotalAmount())
        ));
        colSaleStatus.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getStatus()));

        colTopName.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().name));
        colTopQty.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().qtySold.toPlainString()));
        colTopRev.setCellValueFactory(d -> new SimpleStringProperty(AppConfig.getCurrencySymbol() + " " + fmt(d.getValue().revenue)));
    }

    // ── Filter actions ─────────────────────────────────────────────────────────

    @FXML private void filterToday() {
        LocalDate today = LocalDate.now();
        fromDate.setValue(today);
        toDate.setValue(today);
        dateRangeLabel.setText("Today – " + today);
        loadData(today, today);
    }

    @FXML private void filterWeek() {
        LocalDate today = LocalDate.now();
        LocalDate weekStart = today.minusDays(today.getDayOfWeek().getValue() - 1);
        fromDate.setValue(weekStart);
        toDate.setValue(today);
        dateRangeLabel.setText("This Week");
        loadData(weekStart, today);
    }

    @FXML private void filterMonth() {
        LocalDate today = LocalDate.now();
        LocalDate monthStart = today.withDayOfMonth(1);
        fromDate.setValue(monthStart);
        toDate.setValue(today);
        dateRangeLabel.setText("This Month");
        loadData(monthStart, today);
    }

    @FXML private void refresh() {
        LocalDate from = fromDate.getValue() != null ? fromDate.getValue() : LocalDate.now();
        LocalDate to   = toDate.getValue()   != null ? toDate.getValue()   : LocalDate.now();
        loadData(from, to);
    }

    // ── Data loading ───────────────────────────────────────────────────────────

    private void loadData(LocalDate from, LocalDate to) {
        Task<DashboardData> task = new Task<>() {
            @Override protected DashboardData call() throws Exception {
                DashboardData data = new DashboardData();
                boolean isToday = from.equals(LocalDate.now()) && to.equals(LocalDate.now());

                // Sales stats
                data.sales        = isToday ? saleRepo.getTodaySales()          : sumSales(from, to);
                data.profit       = isToday ? saleRepo.getTodayProfit()         : sumProfit(from, to);
                data.transactions = isToday ? saleRepo.getTodayTransactionCount(): countTxn(from, to);
                data.avgSale      = isToday ? saleRepo.getAvgSaleValue()        : avgSale(from, to);
                data.lowStock     = productRepo.countLowStock();
                data.outStock     = productRepo.countOutOfStock();
                data.totalProducts= productRepo.countAll();
                data.stockValue   = productRepo.totalStockValue();
                data.pendingSync  = SyncManager.getInstance().getPendingCount();
                data.lastSync     = SyncManager.getInstance().getLastSyncTime();
                data.recentSales  = saleRepo.findByDateRange(from, to);
                if (data.recentSales.size() > 20) data.recentSales = data.recentSales.subList(0, 20);
                data.topProducts  = loadTopProducts(from, to);
                return data;
            }
        };

        task.setOnSucceeded(e -> updateUI(task.getValue()));
        task.setOnFailed(e -> System.err.println("Dashboard load error: " + task.getException()));

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    private void updateUI(DashboardData d) {
        String sym = AppConfig.getCurrencySymbol();
        todaySalesLabel.setText(sym + " " + fmt(d.sales));
        todayProfitLabel.setText(sym + " " + fmt(d.profit));
        transactionsLabel.setText(String.valueOf(d.transactions));
        avgSaleLabel.setText(sym + " " + fmt(d.avgSale));
        lowStockLabel.setText(String.valueOf(d.lowStock));
        outStockLabel.setText(String.valueOf(d.outStock));
        totalProductsLabel.setText(String.valueOf(d.totalProducts));
        stockValueLabel.setText(sym + " " + fmt(d.stockValue));
        pendingSyncLabel.setText(d.pendingSync + " pending");
        lastSyncLabel.setText(d.lastSync != null ?
            "Last sync: " + d.lastSync.format(DateTimeFormatter.ofPattern("HH:mm dd/MM")) :
            "Never synced");

        recentSalesTable.setItems(FXCollections.observableArrayList(d.recentSales));
        topProductsTable.setItems(FXCollections.observableArrayList(d.topProducts));
    }

    // ── Additional DB queries ──────────────────────────────────────────────────

    private BigDecimal sumSales(LocalDate from, LocalDate to) {
        return queryDecimal("SELECT COALESCE(SUM(total_amount),0) FROM sales WHERE status='COMPLETED' AND sale_date BETWEEN ? AND ?", from, to);
    }
    private BigDecimal sumProfit(LocalDate from, LocalDate to) {
        return queryDecimal("SELECT COALESCE(SUM(profit_amount),0) FROM sales WHERE status='COMPLETED' AND sale_date BETWEEN ? AND ?", from, to);
    }
    private int countTxn(LocalDate from, LocalDate to) {
        return queryInt("SELECT COUNT(*) FROM sales WHERE status='COMPLETED' AND sale_date BETWEEN ? AND ?", from, to);
    }
    private BigDecimal avgSale(LocalDate from, LocalDate to) {
        return queryDecimal("SELECT COALESCE(AVG(total_amount),0) FROM sales WHERE status='COMPLETED' AND sale_date BETWEEN ? AND ?", from, to);
    }

    private BigDecimal queryDecimal(String sql, LocalDate from, LocalDate to) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, java.sql.Date.valueOf(from));
            ps.setDate(2, java.sql.Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getBigDecimal(1);
            }
        } catch (Exception e) { /* ignore */ }
        return BigDecimal.ZERO;
    }

    private int queryInt(String sql, LocalDate from, LocalDate to) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, java.sql.Date.valueOf(from));
            ps.setDate(2, java.sql.Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (Exception e) { /* ignore */ }
        return 0;
    }

    private List<TopProduct> loadTopProducts(LocalDate from, LocalDate to) {
        List<TopProduct> list = new ArrayList<>();
        String sql = """
            SELECT si.product_name, SUM(si.quantity) AS qty, SUM(si.subtotal) AS rev
            FROM sale_items si
            JOIN sales s ON si.sale_id = s.id
            WHERE s.status='COMPLETED' AND s.sale_date BETWEEN ? AND ?
            GROUP BY si.product_name
            ORDER BY qty DESC LIMIT 10
            """;
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, java.sql.Date.valueOf(from));
            ps.setDate(2, java.sql.Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    TopProduct tp = new TopProduct();
                    tp.name    = rs.getString("product_name");
                    tp.qtySold = rs.getBigDecimal("qty");
                    tp.revenue = rs.getBigDecimal("rev");
                    list.add(tp);
                }
            }
        } catch (Exception e) { /* ignore */ }
        return list;
    }

    @FXML private void onLowStockClick(MouseEvent e) { /* navigate to low stock inventory */ }
    @FXML private void onOutStockClick(MouseEvent e) { /* navigate to out-of-stock inventory */ }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private String fmt(BigDecimal v) {
        return v != null ? String.format("%,.2f", v) : "0.00";
    }
    private String nvl(String s, String def) { return (s == null || s.isBlank()) ? def : s; }

    // ── Inner data classes ─────────────────────────────────────────────────────

    private static class DashboardData {
        BigDecimal sales, profit, avgSale, stockValue;
        int transactions, lowStock, outStock, totalProducts, pendingSync;
        LocalDateTime lastSync;
        List<Sale> recentSales = new ArrayList<>();
        List<TopProduct> topProducts = new ArrayList<>();
    }

    public static class TopProduct {
        public String name;
        public BigDecimal qtySold;
        public BigDecimal revenue;
    }
}
