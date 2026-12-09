package com.smartpos.cash;

import com.smartpos.app.AppAlerts;
import com.smartpos.database.DatabaseManager;
import com.smartpos.security.SessionManager;
import com.smartpos.utilities.AppConfig;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;

import java.math.BigDecimal;
import java.net.URL;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.UUID;

public class CashController implements Initializable {

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private ObservableList<SessionRow> sessions = FXCollections.observableArrayList();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        loadSessions();
    }

    private void loadSessions() {
        Task<List<SessionRow>> task = new Task<>() {
            @Override protected List<SessionRow> call() { return querySessions(); }
        };
        task.setOnSucceeded(e -> sessions.setAll(task.getValue()));
        new Thread(task).start();
    }

    private List<SessionRow> querySessions() {
        List<SessionRow> list = new ArrayList<>();
        String sql = """
            SELECT cs.id, cs.session_no, cs.terminal_id, cs.cashier_name,
                   cs.opening_amount, cs.closing_amount, cs.expected_amount,
                   cs.difference, cs.opened_at, cs.closed_at, cs.status
            FROM cash_sessions cs
            ORDER BY cs.opened_at DESC LIMIT 100
            """;
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                SessionRow r = new SessionRow();
                r.id            = rs.getString("id");
                r.sessionNo     = rs.getString("session_no");
                r.terminalId    = rs.getString("terminal_id");
                r.cashierName   = rs.getString("cashier_name");
                r.openingAmount = rs.getBigDecimal("opening_amount");
                r.closingAmount = rs.getBigDecimal("closing_amount");
                r.status        = rs.getString("status");
                Timestamp oa = rs.getTimestamp("opened_at");
                r.openedAt      = oa != null ? oa.toLocalDateTime().format(DT_FMT) : "";
                Timestamp ca = rs.getTimestamp("closed_at");
                r.closedAt      = ca != null ? ca.toLocalDateTime().format(DT_FMT) : "—";
                list.add(r);
            }
        } catch (Exception e) { /* ignore */ }
        return list;
    }

    @FXML private void openSession() {
        String sql = """
            INSERT INTO cash_sessions
            (session_no, terminal_id, cashier_id, cashier_name, opening_amount, status)
            VALUES (?, ?, ?, ?, 0, 'OPEN')
            """;
        try (Connection c = DatabaseManager.getPostgresConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            long seq;
            try (PreparedStatement sps = c.prepareStatement("SELECT nextval('session_number_seq')");
                 ResultSet rs = sps.executeQuery()) {
                rs.next(); seq = rs.getLong(1);
            }
            ps.setString(1, "CS-" + String.format("%06d", seq));
            ps.setString(2, AppConfig.getTerminalId());
            ps.setObject(3, SessionManager.getInstance().getCurrentUser().getId());
            ps.setString(4, SessionManager.getInstance().getCurrentUser().getFullName());
            ps.executeUpdate();
            loadSessions();
            AppAlerts.info("Cash session opened.");
        } catch (Exception e) {
            AppAlerts.error("Failed to open session: " + e.getMessage());
        }
    }

    public static class SessionRow {
        public String id, sessionNo, terminalId, cashierName, status, openedAt, closedAt;
        public BigDecimal openingAmount, closingAmount;
    }
}
