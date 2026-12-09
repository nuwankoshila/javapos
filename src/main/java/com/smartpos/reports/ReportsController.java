package com.smartpos.reports;

import com.smartpos.database.DatabaseManager;
import com.smartpos.utilities.AppConfig;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.beans.property.SimpleStringProperty;

import java.math.BigDecimal;
import java.net.URL;
import java.sql.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

public class ReportsController implements Initializable {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private final String sym = AppConfig.getCurrencySymbol();

    @Override
    public void initialize(URL url, ResourceBundle rb) { }

    // ── Daily Sales Report ─────────────────────────────────────────────────────

    public List<DailySummary> getDailySummary(LocalDate from, LocalDate to) {
        List<DailySummary> list = new ArrayList<>();
        String sql = """
            SELECT sale_date,
                   COUNT(*) AS txn_count,
                   SUM(total_amount)    AS total_sales,
                   SUM(discount_amount) AS total_discounts,
                   SUM(tax_amount)      AS total_tax,
                   SUM(profit_amount)   AS total_profit,
                   AVG(total_amount)    AS avg_sale
            FROM sales
            WHERE status = 'COMPLETED'
              AND sale_date BETWEEN ? AND ?
            GROUP BY sale_date
            ORDER BY sale_date DESC
            """;
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    DailySummary s = new DailySummary();
                    Date d = rs.getDate("sale_date");
                    s.date          = d != null ? d.toLocalDate().format(DATE_FMT) : "";
                    s.transactions  = rs.getInt("txn_count");
                    s.totalSales    = rs.getBigDecimal("total_sales");
                    s.totalDiscounts= rs.getBigDecimal("total_discounts");
                    s.totalTax      = rs.getBigDecimal("total_tax");
                    s.totalProfit   = rs.getBigDecimal("total_profit");
                    s.avgSale       = rs.getBigDecimal("avg_sale");
                    list.add(s);
                }
            }
        } catch (Exception e) { /* ignore */ }
        return list;
    }

    // ── Cashier Report ─────────────────────────────────────────────────────────

    public List<CashierSummary> getCashierReport(LocalDate from, LocalDate to) {
        List<CashierSummary> list = new ArrayList<>();
        String sql = """
            SELECT cashier_name,
                   COUNT(*) AS txn_count,
                   SUM(total_amount)  AS total_sales,
                   SUM(profit_amount) AS total_profit,
                   AVG(total_amount)  AS avg_sale
            FROM sales
            WHERE status = 'COMPLETED'
              AND sale_date BETWEEN ? AND ?
            GROUP BY cashier_name
            ORDER BY total_sales DESC
            """;
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    CashierSummary s = new CashierSummary();
                    s.cashierName   = rs.getString("cashier_name");
                    s.transactions  = rs.getInt("txn_count");
                    s.totalSales    = rs.getBigDecimal("total_sales");
                    s.totalProfit   = rs.getBigDecimal("total_profit");
                    s.avgSale       = rs.getBigDecimal("avg_sale");
                    list.add(s);
                }
            }
        } catch (Exception e) { /* ignore */ }
        return list;
    }

    // ── Data classes ───────────────────────────────────────────────────────────

    public static class DailySummary {
        public String date;
        public int transactions;
        public BigDecimal totalSales, totalDiscounts, totalTax, totalProfit, avgSale;
    }

    public static class CashierSummary {
        public String cashierName;
        public int transactions;
        public BigDecimal totalSales, totalProfit, avgSale;
    }
}
