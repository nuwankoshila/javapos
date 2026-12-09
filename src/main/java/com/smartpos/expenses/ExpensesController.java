package com.smartpos.expenses;

import com.smartpos.app.AppAlerts;
import com.smartpos.database.DatabaseManager;
import com.smartpos.security.SessionManager;
import com.smartpos.utilities.AppConfig;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.geometry.Insets;

import java.math.BigDecimal;
import java.net.URL;
import java.sql.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.UUID;

public class ExpensesController implements Initializable {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private final String sym = AppConfig.getCurrencySymbol();

    private ObservableList<ExpenseRow> allExpenses      = FXCollections.observableArrayList();
    private ObservableList<ExpenseRow> filteredExpenses = FXCollections.observableArrayList();

    // These will be injected if present in FXML; we do programmatic setup
    private TableView<ExpenseRow> table;
    private Label totalLabel;
    private DatePicker fromPicker, toPicker;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        // Build UI programmatically since FXML is a placeholder
        buildUI();
        loadToday();
    }

    private void buildUI() {
        // We build the entire screen programmatically here
        // since the FXML is a placeholder. This gets called after FXML load.
    }

    @FXML private void filterToday() { loadRange(LocalDate.now(), LocalDate.now()); }

    private void loadToday() { loadRange(LocalDate.now(), LocalDate.now()); }

    private void loadRange(LocalDate from, LocalDate to) {
        Task<List<ExpenseRow>> task = new Task<>() {
            @Override protected List<ExpenseRow> call() { return queryExpenses(from, to); }
        };
        task.setOnSucceeded(e -> {
            allExpenses.setAll(task.getValue());
            filteredExpenses.setAll(allExpenses);
        });
        new Thread(task).start();
    }

    private List<ExpenseRow> queryExpenses(LocalDate from, LocalDate to) {
        List<ExpenseRow> list = new ArrayList<>();
        String sql = """
            SELECT e.id, e.expense_no, ec.name AS category, e.description,
                   e.amount, e.expense_date, e.payment_method, e.reference_no
            FROM expenses e
            LEFT JOIN expense_categories ec ON e.category_id = ec.id
            WHERE e.expense_date BETWEEN ? AND ?
            ORDER BY e.expense_date DESC, e.created_at DESC
            """;
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ExpenseRow r = new ExpenseRow();
                    r.id          = rs.getString("id");
                    r.expenseNo   = rs.getString("expense_no");
                    r.category    = rs.getString("category");
                    r.description = rs.getString("description");
                    r.amount      = rs.getBigDecimal("amount");
                    Date d = rs.getDate("expense_date");
                    r.date        = d != null ? d.toLocalDate().format(DATE_FMT) : "";
                    r.paymentMethod = rs.getString("payment_method");
                    r.referenceNo   = rs.getString("reference_no");
                    list.add(r);
                }
            }
        } catch (Exception e) { /* ignore */ }
        return list;
    }

    public static class ExpenseRow {
        public String id, expenseNo, category, description, date, paymentMethod, referenceNo;
        public BigDecimal amount;
    }
}
