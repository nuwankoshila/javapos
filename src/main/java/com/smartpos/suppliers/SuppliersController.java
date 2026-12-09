package com.smartpos.suppliers;

import com.smartpos.app.AppAlerts;
import com.smartpos.database.DatabaseManager;
import com.smartpos.models.Models.Supplier;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.geometry.Insets;

import java.math.BigDecimal;
import java.net.URL;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.UUID;

public class SuppliersController implements Initializable {

    private ObservableList<Supplier> all      = FXCollections.observableArrayList();
    private ObservableList<Supplier> filtered = FXCollections.observableArrayList();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        loadSuppliers();
    }

    private void loadSuppliers() {
        Task<List<Supplier>> task = new Task<>() {
            @Override protected List<Supplier> call() { return querySuppliers(); }
        };
        task.setOnSucceeded(e -> { all.setAll(task.getValue()); filtered.setAll(all); });
        new Thread(task).start();
    }

    private List<Supplier> querySuppliers() {
        List<Supplier> list = new ArrayList<>();
        String sql = "SELECT * FROM suppliers ORDER BY name";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Supplier s = new Supplier();
                s.setId(UUID.fromString(rs.getString("id")));
                s.setName(rs.getString("name"));
                try { s.setContactPerson(rs.getString("contact_person")); } catch (Exception ignored) {}
                try { s.setEmail(rs.getString("email")); }         catch (Exception ignored) {}
                try { s.setPhone(rs.getString("phone")); }         catch (Exception ignored) {}
                try { s.setAddress(rs.getString("address")); }     catch (Exception ignored) {}
                try { s.setCity(rs.getString("city")); }           catch (Exception ignored) {}
                try { s.setPaymentTerms(rs.getInt("payment_terms")); } catch (Exception ignored) {}
                try { s.setCreditLimit(rs.getBigDecimal("credit_limit")); } catch (Exception ignored) {}
                s.setActive(rs.getBoolean("is_active"));
                list.add(s);
            }
        } catch (Exception e) { /* ignore */ }
        return list;
    }

    @FXML private void addSupplier() { showDialog(null); }

    private void showDialog(Supplier sup) {
        Dialog<ButtonType> dlg = new Dialog<>();
        dlg.setTitle(sup == null ? "New Supplier" : "Edit: " + sup.getName());
        dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane g = new GridPane(); g.setHgap(10); g.setVgap(10);
        g.setPadding(new Insets(20));

        TextField name    = new TextField(sup != null ? sup.getName() : "");
        TextField contact = new TextField(sup != null && sup.getContactPerson() != null ? sup.getContactPerson() : "");
        TextField phone   = new TextField(sup != null && sup.getPhone() != null ? sup.getPhone() : "");
        TextField email   = new TextField(sup != null && sup.getEmail() != null ? sup.getEmail() : "");
        TextField city    = new TextField(sup != null && sup.getCity() != null ? sup.getCity() : "");
        CheckBox  active  = new CheckBox("Active"); active.setSelected(sup == null || sup.isActive());

        g.add(new Label("Company Name:"),   0,0); g.add(name,    1,0);
        g.add(new Label("Contact Person:"), 0,1); g.add(contact, 1,1);
        g.add(new Label("Phone:"),          0,2); g.add(phone,   1,2);
        g.add(new Label("Email:"),          0,3); g.add(email,   1,3);
        g.add(new Label("City:"),           0,4); g.add(city,    1,4);
        g.add(active,                        1,5);
        dlg.getDialogPane().setContent(g);

        dlg.showAndWait().filter(r -> r == ButtonType.OK).ifPresent(r -> {
            String sql = sup == null
                ? "INSERT INTO suppliers (name,contact_person,phone,email,city,is_active) VALUES (?,?,?,?,?,?)"
                : "UPDATE suppliers SET name=?,contact_person=?,phone=?,email=?,city=?,is_active=?,updated_at=NOW() WHERE id=?";
            try (Connection c = DatabaseManager.getPostgresConnection();
                 PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, name.getText().trim());
                ps.setString(2, contact.getText().trim());
                ps.setString(3, phone.getText().trim());
                ps.setString(4, email.getText().trim());
                ps.setString(5, city.getText().trim());
                ps.setBoolean(6, active.isSelected());
                if (sup != null) ps.setObject(7, sup.getId());
                ps.executeUpdate();
                loadSuppliers();
            } catch (Exception ex) { AppAlerts.error("Save failed: " + ex.getMessage()); }
        });
    }
}
