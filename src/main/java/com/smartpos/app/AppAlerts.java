package com.smartpos.app;

import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;

import java.util.Optional;

/**
 * Convenience helpers for showing JavaFX alerts and dialogs.
 */
public final class AppAlerts {

    private AppAlerts() {}

    public static void info(String message) {
        runOnFX(() -> show(Alert.AlertType.INFORMATION, "Information", message));
    }

    public static void info(String title, String message) {
        runOnFX(() -> show(Alert.AlertType.INFORMATION, title, message));
    }

    public static void error(String message) {
        runOnFX(() -> show(Alert.AlertType.ERROR, "Error", message));
    }

    public static void error(String title, String message) {
        runOnFX(() -> show(Alert.AlertType.ERROR, title, message));
    }

    public static void warning(String message) {
        runOnFX(() -> show(Alert.AlertType.WARNING, "Warning", message));
    }

    public static boolean confirm(String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Confirm");
        alert.setHeaderText(null);
        alert.setContentText(message);
        styleAlert(alert);
        Optional<ButtonType> result = alert.showAndWait();
        return result.isPresent() && result.get() == ButtonType.OK;
    }

    public static boolean confirm(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        styleAlert(alert);
        Optional<ButtonType> result = alert.showAndWait();
        return result.isPresent() && result.get() == ButtonType.OK;
    }

    public static void exception(String message, Throwable ex) {
        runOnFX(() -> {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Error");
            alert.setHeaderText(message);
            alert.setContentText(ex.getMessage());

            String stackTrace = getStackTrace(ex);
            TextArea textArea = new TextArea(stackTrace);
            textArea.setEditable(false);
            textArea.setWrapText(false);
            textArea.setMaxWidth(Double.MAX_VALUE);
            textArea.setMaxHeight(Double.MAX_VALUE);
            GridPane.setVgrow(textArea, Priority.ALWAYS);
            GridPane.setHgrow(textArea, Priority.ALWAYS);

            GridPane expContent = new GridPane();
            expContent.add(textArea, 0, 0);
            alert.getDialogPane().setExpandableContent(expContent);
            styleAlert(alert);
            alert.showAndWait();
        });
    }

    private static void show(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        styleAlert(alert);
        alert.showAndWait();
    }

    private static void styleAlert(Alert alert) {
        try {
            alert.getDialogPane().getStylesheets().add(
                AppAlerts.class.getResource("/com/smartpos/css/smartpos.css").toExternalForm()
            );
        } catch (Exception ignored) {}
    }

    private static void runOnFX(Runnable r) {
        if (Platform.isFxApplicationThread()) {
            r.run();
        } else {
            Platform.runLater(r);
        }
    }

    private static String getStackTrace(Throwable t) {
        StringBuilder sb = new StringBuilder();
        for (StackTraceElement e : t.getStackTrace()) {
            sb.append(e.toString()).append("\n");
        }
        return sb.toString();
    }
}
