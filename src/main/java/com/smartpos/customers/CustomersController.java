package com.smartpos.customers;

import com.smartpos.app.AppAlerts;
import com.smartpos.models.Models.Customer;
import com.smartpos.repositories.CustomerRepository;
import com.smartpos.utilities.AppConfig;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;

public class CustomersController implements Initializable {

    private final CustomerRepository repo = new CustomerRepository();
    private ObservableList<Customer> all      = FXCollections.observableArrayList();
    private ObservableList<Customer> filtered = FXCollections.observableArrayList();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        loadCustomers();
    }

    private void loadCustomers() {
        Task<List<Customer>> task = new Task<>() {
            @Override protected List<Customer> call() { return repo.findAll(false); }
        };
        task.setOnSucceeded(e -> {
            all.setAll(task.getValue());
            filtered.setAll(all);
        });
        new Thread(task).start();
    }

    @FXML private void addCustomer() {
        showDialog(null);
    }

    private void showDialog(Customer c) {
        Dialog<ButtonType> dlg = new Dialog<>();
        dlg.setTitle(c == null ? "New Customer" : "Edit: " + c.getName());
        dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane g = new GridPane(); g.setHgap(10); g.setVgap(10);
        g.setPadding(new javafx.geometry.Insets(20));

        TextField name    = new TextField(c != null ? c.getName() : "");
        TextField phone   = new TextField(c != null && c.getPhone() != null ? c.getPhone() : "");
        TextField email   = new TextField(c != null && c.getEmail() != null ? c.getEmail() : "");
        TextField address = new TextField(c != null && c.getAddress() != null ? c.getAddress() : "");
        TextField city    = new TextField(c != null && c.getCity() != null ? c.getCity() : "");
        CheckBox  active  = new CheckBox("Active");
        active.setSelected(c == null || c.isActive());

        g.add(new Label("Name:"),    0,0); g.add(name,    1,0);
        g.add(new Label("Phone:"),   0,1); g.add(phone,   1,1);
        g.add(new Label("Email:"),   0,2); g.add(email,   1,2);
        g.add(new Label("Address:"), 0,3); g.add(address, 1,3);
        g.add(new Label("City:"),    0,4); g.add(city,    1,4);
        g.add(active,                1,5);
        dlg.getDialogPane().setContent(g);

        dlg.showAndWait().filter(r -> r == ButtonType.OK).ifPresent(r -> {
            Customer cu = c != null ? c : new Customer();
            cu.setName(name.getText().trim());
            cu.setPhone(phone.getText().trim());
            cu.setEmail(email.getText().trim());
            cu.setAddress(address.getText().trim());
            cu.setCity(city.getText().trim());
            cu.setActive(active.isSelected());
            try { repo.save(cu); loadCustomers(); }
            catch (Exception ex) { AppAlerts.error("Save failed: " + ex.getMessage()); }
        });
    }
}
