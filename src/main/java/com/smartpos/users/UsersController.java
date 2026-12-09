package com.smartpos.users;

import com.smartpos.app.AppAlerts;
import com.smartpos.models.Models.User;
import com.smartpos.repositories.UserRepository;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;

import java.net.URL;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.ResourceBundle;

public class UsersController implements Initializable {

    @FXML private TextField        searchField;
    @FXML private ComboBox<String> roleFilter;

    @FXML private TableView<User>              usersTable;
    @FXML private TableColumn<User, String>    colUsername, colFullName, colRole, colEmail, colPhone, colLastLogin, colStatus;
    @FXML private TableColumn<User, Void>      colActions;

    private final UserRepository       userRepo = new UserRepository();
    private ObservableList<User>       allUsers      = FXCollections.observableArrayList();
    private ObservableList<User>       filteredUsers = FXCollections.observableArrayList();

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("dd/MM/yy HH:mm");

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setupTable();
        roleFilter.setItems(FXCollections.observableArrayList("All Roles", "Admin", "Manager", "Cashier"));
        roleFilter.getSelectionModel().selectFirst();
        loadUsers();
    }

    private void setupTable() {
        colUsername.setCellValueFactory(d  -> new SimpleStringProperty(d.getValue().getUsername()));
        colFullName.setCellValueFactory(d  -> new SimpleStringProperty(d.getValue().getFullName()));
        colRole.setCellValueFactory(d      -> new SimpleStringProperty(nvl(d.getValue().getRoleName())));
        colEmail.setCellValueFactory(d     -> new SimpleStringProperty(nvl(d.getValue().getEmail())));
        colPhone.setCellValueFactory(d     -> new SimpleStringProperty(nvl(d.getValue().getPhone())));
        colLastLogin.setCellValueFactory(d -> new SimpleStringProperty(
            d.getValue().getLastLogin() != null ? d.getValue().getLastLogin().format(DT_FMT) : "Never"));
        colStatus.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String s, boolean empty) {
                super.updateItem(s, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setText(null); setStyle(""); return; }
                boolean active = ((User)getTableRow().getItem()).isActive();
                setText(active ? "Active" : "Inactive");
                setStyle(active ? "-fx-text-fill:#27AE60;-fx-font-weight:bold;" : "-fx-text-fill:#E74C3C;-fx-font-weight:bold;");
            }
        });
        colStatus.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().isActive() ? "Active" : "Inactive"));

        colActions.setCellFactory(col -> new TableCell<>() {
            final Button editBtn     = new Button("Edit");
            final Button resetPwdBtn = new Button("Reset Pwd");
            final Button toggleBtn   = new Button("Disable");
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                User u = getTableRow().getItem();
                if (u == null) { setGraphic(null); return; }
                editBtn.setStyle("-fx-font-size:11px;-fx-background-color:#EBF5FB;-fx-background-radius:5;-fx-cursor:hand;-fx-padding:4 8;");
                resetPwdBtn.setStyle("-fx-font-size:11px;-fx-background-color:#FEF9E7;-fx-background-radius:5;-fx-cursor:hand;-fx-padding:4 8;");
                toggleBtn.setStyle("-fx-font-size:11px;-fx-background-color:" + (u.isActive() ? "#FDEDEC" : "#EAFAF1") + ";-fx-background-radius:5;-fx-cursor:hand;-fx-padding:4 8;");
                toggleBtn.setText(u.isActive() ? "Disable" : "Enable");
                editBtn.setOnAction(e -> editUser(u));
                resetPwdBtn.setOnAction(e -> resetPassword(u));
                toggleBtn.setOnAction(e -> toggleActive(u));
                setGraphic(new HBox(6, editBtn, resetPwdBtn, toggleBtn));
            }
        });

        usersTable.setItems(filteredUsers);
    }

    private void loadUsers() {
        Task<List<User>> task = new Task<>() {
            @Override protected List<User> call() { return userRepo.findAll(); }
        };
        task.setOnSucceeded(e -> {
            allUsers.setAll(task.getValue());
            applyFilter();
        });
        new Thread(task).start();
    }

    @FXML private void onSearch() { applyFilter(); }
    @FXML private void onFilter() { applyFilter(); }

    private void applyFilter() {
        String query = searchField.getText().trim().toLowerCase();
        String role  = roleFilter.getValue();
        filteredUsers.setAll(allUsers.stream()
            .filter(u -> query.isEmpty() ||
                u.getUsername().toLowerCase().contains(query) ||
                u.getFullName().toLowerCase().contains(query))
            .filter(u -> "All Roles".equals(role) || role == null || nvl(u.getRoleName()).equalsIgnoreCase(role))
            .toList()
        );
    }

    @FXML private void addUser() {
        showUserDialog(null);
    }

    private void editUser(User user) {
        showUserDialog(user);
    }

    private void showUserDialog(User user) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(user == null ? "Add New User" : "Edit User: " + user.getFullName());
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        javafx.scene.layout.GridPane grid = new javafx.scene.layout.GridPane();
        grid.setHgap(10); grid.setVgap(10);
        grid.setPadding(new javafx.geometry.Insets(20));

        TextField fullName = new TextField(user != null ? user.getFullName() : "");
        TextField username = new TextField(user != null ? user.getUsername()  : "");
        TextField email    = new TextField(user != null ? nvl(user.getEmail()): "");
        TextField phone    = new TextField(user != null ? nvl(user.getPhone()): "");
        ComboBox<String> role = new ComboBox<>(FXCollections.observableArrayList("Admin", "Manager", "Cashier"));
        role.setValue(user != null && user.getRoleName() != null ? user.getRoleName() : "Cashier");
        PasswordField password = new PasswordField();
        CheckBox active = new CheckBox("Active");
        active.setSelected(user == null || user.isActive());

        grid.add(new Label("Full Name:"), 0, 0); grid.add(fullName, 1, 0);
        grid.add(new Label("Username:"),  0, 1); grid.add(username, 1, 1);
        grid.add(new Label("Password:"),  0, 2); grid.add(password, 1, 2);
        grid.add(new Label("Role:"),      0, 3); grid.add(role,     1, 3);
        grid.add(new Label("Email:"),     0, 4); grid.add(email,    1, 4);
        grid.add(new Label("Phone:"),     0, 5); grid.add(phone,    1, 5);
        grid.add(active,                  1, 6);

        if (user != null) {
            Label pwdNote = new Label("(leave blank to keep current password)");
            pwdNote.setStyle("-fx-font-size:11px;-fx-text-fill:#7F8C8D;");
            grid.add(pwdNote, 1, 7);
        }

        dialog.getDialogPane().setContent(grid);
        dialog.setResultConverter(btn -> btn);
        dialog.showAndWait().filter(r -> r == ButtonType.OK).ifPresent(r -> {
            User u = user != null ? user : new User();
            u.setFullName(fullName.getText().trim());
            u.setUsername(username.getText().trim());
            u.setEmail(email.getText().trim());
            u.setPhone(phone.getText().trim());
            u.setActive(active.isSelected());
            u.setRoleId(switch(role.getValue()) { case "Admin" -> 1; case "Manager" -> 2; default -> 3; });
            u.setRoleName(role.getValue());

            String pwd = password.getText();
            if (!pwd.isEmpty()) u.setPasswordHash(UserRepository.hashPassword(pwd));

            try {
                userRepo.save(u);
                loadUsers();
            } catch (Exception e) {
                AppAlerts.error("Save failed: " + e.getMessage());
            }
        });
    }

    private void resetPassword(User user) {
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Reset Password: " + user.getFullName());
        dialog.setContentText("Enter new password:");
        dialog.showAndWait().ifPresent(pwd -> {
            if (pwd.length() < 6) { AppAlerts.warning("Password must be at least 6 characters."); return; }
            try {
                userRepo.changePassword(user.getId(), pwd);
                AppAlerts.info("Password reset for " + user.getFullName());
            } catch (Exception e) {
                AppAlerts.error("Reset failed: " + e.getMessage());
            }
        });
    }

    private void toggleActive(User user) {
        user.setActive(!user.isActive());
        try {
            userRepo.save(user);
            loadUsers();
        } catch (Exception e) {
            AppAlerts.error("Failed to update user status: " + e.getMessage());
        }
    }

    private String nvl(String s) { return s != null ? s : ""; }
}
