package com.smartpos.users;

import com.smartpos.app.MainApp;
import com.smartpos.database.DatabaseManager;
import com.smartpos.models.Models.User;
import com.smartpos.repositories.UserRepository;
import com.smartpos.security.SessionManager;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import java.net.URL;
import java.util.Optional;
import java.util.ResourceBundle;

public class LoginController implements Initializable {

    @FXML private TextField     usernameField;
    @FXML private PasswordField passwordField;
    @FXML private Button        loginButton;
    @FXML private Label         errorLabel;
    @FXML private Label         statusLabel;

    private final UserRepository userRepo = new UserRepository();

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);

        // Check DB status in background
        Task<Void> dbCheck = new Task<>() {
            @Override protected Void call() {
                boolean pgOk = DatabaseManager.isPostgresAvailable();
                Platform.runLater(() -> {
                    if (pgOk) {
                        statusLabel.setText("● Server connected");
                        statusLabel.setStyle("-fx-font-size:12px; -fx-text-fill:#27AE60;");
                    } else {
                        statusLabel.setText("● Offline mode (SQLite)");
                        statusLabel.setStyle("-fx-font-size:12px; -fx-text-fill:#E67E22;");
                    }
                });
                return null;
            }
        };
        Thread t = new Thread(dbCheck);
        t.setDaemon(true);
        t.start();

        usernameField.requestFocus();
    }

    @FXML
    private void onLogin() {
        String username = usernameField.getText().trim();
        String password = passwordField.getText();

        if (username.isEmpty() || password.isEmpty()) {
            showError("Please enter both username and password.");
            return;
        }

        setLoading(true);
        hideError();

        Task<Optional<User>> authTask = new Task<>() {
            @Override protected Optional<User> call() {
                return userRepo.authenticate(username, password);
            }
        };

        authTask.setOnSucceeded(e -> {
            setLoading(false);
            Optional<User> userOpt = authTask.getValue();
            if (userOpt.isPresent()) {
                SessionManager.getInstance().login(userOpt.get());
                // Cache users locally for future offline login
                new Thread(() -> {
                    var users = userRepo.findAll();
                    userRepo.cacheUsersLocally(users);
                }).start();
                MainApp.showMainWindow();
            } else {
                showError("Invalid username or password. Please try again.");
                passwordField.clear();
                passwordField.requestFocus();
            }
        });

        authTask.setOnFailed(e -> {
            setLoading(false);
            Throwable ex = authTask.getException();
            if (ex != null) {
                ex.printStackTrace();
                showError("Authentication error: " + ex);
            } else {
                showError("Authentication error: Unknown failure");
            }
        });

        Thread t = new Thread(authTask);
        t.setDaemon(true);
        t.start();
    }

    @FXML
    private void onEnterKey(KeyEvent event) {
        if (event.getCode() == KeyCode.ENTER) {
            if (event.getSource() == usernameField) {
                passwordField.requestFocus();
            } else {
                onLogin();
            }
        }
    }

    private void showError(String msg) {
        errorLabel.setText(msg);
        errorLabel.setWrapText(true);
        errorLabel.setMaxWidth(360);
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    private void hideError() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
    }

    private void setLoading(boolean loading) {
        loginButton.setDisable(loading);
        loginButton.setText(loading ? "Signing in..." : "SIGN IN");
        usernameField.setDisable(loading);
        passwordField.setDisable(loading);
    }
}