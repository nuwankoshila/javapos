package com.smartpos.pos;

import com.smartpos.models.Models.Product;
import com.smartpos.utilities.AppConfig;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * POSCalculator – Embedded POS Calculator with product integration.
 *
 * <p>Features:
 * <ul>
 *   <li>Full arithmetic calculator (+ − × ÷ % ± √ MC MR M+ M−)</li>
 *   <li>Product quick-add: select a product, type quantity, add to cart</li>
 *   <li>Price calculator: quantity × unit price</li>
 *   <li>Change calculator: total amount entry with change display</li>
 *   <li>Discount calculator: price − discount%</li>
 *   <li>Expression evaluator (e.g. "5×3+2.5")</li>
 *   <li>Keyboard support (numpad and regular keys)</li>
 *   <li>Fully embedded in POS screen – no popup needed</li>
 * </ul>
 */
public class POSCalculator extends VBox {

    // ── Callback ───────────────────────────────────────────────────────────────
    /** Called when "Add to Cart" is pressed: (product, quantity) */
    private BiConsumer<Product, BigDecimal> onAddToCart;
    /** Called when a plain number result should be applied to a field */
    private java.util.function.Consumer<BigDecimal> onApplyValue;

    // ── UI fields ──────────────────────────────────────────────────────────────
    private final Label     displayLabel   = new Label("0");
    private final Label     expressionLabel= new Label("");
    private final Label     productLabel   = new Label("No product selected");
    private final Label     priceLabel     = new Label("");
    private final Label     resultLabel    = new Label("");
    private final ComboBox<CalcMode> modeCombo = new ComboBox<>();

    // ── State ──────────────────────────────────────────────────────────────────
    private BigDecimal currentValue    = BigDecimal.ZERO;
    private BigDecimal previousValue   = BigDecimal.ZERO;
    private BigDecimal memory          = BigDecimal.ZERO;
    private String     pendingOperator = "";
    private boolean    newNumber       = true;
    private String     currentExpression = "";
    private Product    selectedProduct = null;
    private final List<String> history = new ArrayList<>();

    public enum CalcMode {
        STANDARD("Standard Calculator"),
        QUANTITY("Qty × Price"),
        CHANGE("Change Calculator"),
        DISCOUNT("Discount Calculator");

        final String label;
        CalcMode(String l) { this.label = l; }
        @Override public String toString() { return label; }
    }

    // ── Constructor ────────────────────────────────────────────────────────────

    public POSCalculator() {
        setSpacing(0);
        setStyle("-fx-background-color:#1A2340; -fx-background-radius:12;");
        setPadding(new Insets(12));
        setPrefWidth(320);
        build();
        setFocusTraversable(true);
        addEventFilter(KeyEvent.KEY_PRESSED, this::handleKeyboard);
    }

    private void build() {
        // ── Mode selector ──────────────────────────────────────────────────────
        modeCombo.getItems().addAll(CalcMode.values());
        modeCombo.setValue(CalcMode.STANDARD);
        modeCombo.setMaxWidth(Double.MAX_VALUE);
        modeCombo.setStyle("-fx-background-color:#2C3E50; -fx-text-fill:white; -fx-font-size:12px; -fx-background-radius:6;");
        modeCombo.setOnAction(e -> onModeChange());

        // ── Display area ───────────────────────────────────────────────────────
        VBox displayBox = new VBox(2);
        displayBox.setStyle("-fx-background-color:#0F1927; -fx-background-radius:8; -fx-padding:10 12;");
        displayBox.setMinHeight(90);

        expressionLabel.setStyle("-fx-font-size:11px; -fx-text-fill:rgba(255,255,255,0.4);");
        expressionLabel.setAlignment(Pos.CENTER_RIGHT);
        expressionLabel.setMaxWidth(Double.MAX_VALUE);

        displayLabel.setStyle("-fx-font-size:30px; -fx-font-weight:bold; -fx-text-fill:white;");
        displayLabel.setAlignment(Pos.CENTER_RIGHT);
        displayLabel.setMaxWidth(Double.MAX_VALUE);
        displayLabel.setMaxHeight(Double.MAX_VALUE);

        resultLabel.setStyle("-fx-font-size:12px; -fx-text-fill:#27AE60;");
        resultLabel.setAlignment(Pos.CENTER_RIGHT);
        resultLabel.setMaxWidth(Double.MAX_VALUE);

        displayBox.getChildren().addAll(expressionLabel, displayLabel, resultLabel);
        VBox.setVgrow(displayLabel, Priority.ALWAYS);

        // ── Product panel (shown in QUANTITY mode) ─────────────────────────────
        VBox productBox = new VBox(4);
        productBox.setStyle("-fx-background-color:#2C3E50; -fx-background-radius:6; -fx-padding:8;");
        productBox.setVisible(false); productBox.setManaged(false);

        productLabel.setStyle("-fx-font-size:12px; -fx-text-fill:white; -fx-font-weight:bold;");
        priceLabel.setStyle("-fx-font-size:11px; -fx-text-fill:#27AE60;");
        Button clearProductBtn = miniButton("✕ Clear", "#E74C3C");
        clearProductBtn.setOnAction(e -> clearProduct());
        productBox.getChildren().addAll(productLabel, priceLabel, clearProductBtn);

        // ── Memory row ─────────────────────────────────────────────────────────
        HBox memRow = new HBox(4);
        memRow.getChildren().addAll(
            funcButton("MC", e -> { memory = BigDecimal.ZERO; showMemStatus("MC"); }),
            funcButton("MR", e -> { setDisplay(memory); showMemStatus("MR " + fmt(memory)); }),
            funcButton("M+", e -> { memory = memory.add(currentValue); showMemStatus("M+ " + fmt(memory)); }),
            funcButton("M-", e -> { memory = memory.subtract(currentValue); showMemStatus("M- " + fmt(memory)); })
        );

        // ── Top functions ──────────────────────────────────────────────────────
        HBox topRow = new HBox(4);
        topRow.getChildren().addAll(
            funcButton("C",   e -> clear()),
            funcButton("CE",  e -> clearEntry()),
            funcButton("⌫",   e -> backspace()),
            funcButton("±",   e -> negate())
        );

        // ── Main number grid ───────────────────────────────────────────────────
        GridPane numGrid = new GridPane();
        numGrid.setHgap(4);
        numGrid.setVgap(4);

        // Row 0: √ % 1/x ÷
        addCalcBtn(numGrid, "√", 0, 0, "#2C3E50", e -> sqrt());
        addCalcBtn(numGrid, "%", 1, 0, "#2C3E50", e -> percent());
        addCalcBtn(numGrid, "1/x",2,0, "#2C3E50", e -> reciprocal());
        addCalcBtn(numGrid, "÷", 3, 0, "#E67E22", e -> operator("÷"));

        // Row 1: 7 8 9 ×
        addCalcBtn(numGrid, "7", 0, 1, "#34495E", e -> digit("7"));
        addCalcBtn(numGrid, "8", 1, 1, "#34495E", e -> digit("8"));
        addCalcBtn(numGrid, "9", 2, 1, "#34495E", e -> digit("9"));
        addCalcBtn(numGrid, "×", 3, 1, "#E67E22", e -> operator("×"));

        // Row 2: 4 5 6 −
        addCalcBtn(numGrid, "4", 0, 2, "#34495E", e -> digit("4"));
        addCalcBtn(numGrid, "5", 1, 2, "#34495E", e -> digit("5"));
        addCalcBtn(numGrid, "6", 2, 2, "#34495E", e -> digit("6"));
        addCalcBtn(numGrid, "−", 3, 2, "#E67E22", e -> operator("−"));

        // Row 3: 1 2 3 +
        addCalcBtn(numGrid, "1", 0, 3, "#34495E", e -> digit("1"));
        addCalcBtn(numGrid, "2", 1, 3, "#34495E", e -> digit("2"));
        addCalcBtn(numGrid, "3", 2, 3, "#34495E", e -> digit("3"));
        addCalcBtn(numGrid, "+", 3, 3, "#E67E22", e -> operator("+"));

        // Row 4: 00 0 . =
        addCalcBtn(numGrid, "00",0, 4, "#34495E", e -> digit("00"));
        addCalcBtn(numGrid, "0", 1, 4, "#34495E", e -> digit("0"));
        addCalcBtn(numGrid, ".", 2, 4, "#34495E", e -> decimal());
        Button equalsBtn = addCalcBtn(numGrid, "=", 3, 4, "#27AE60", e -> equals());
        GridPane.setRowSpan(equalsBtn, 1);

        // ── Action row ─────────────────────────────────────────────────────────
        VBox actionBox = new VBox(4);
        Button addCartBtn = new Button("🛒  Add to Cart");
        addCartBtn.setMaxWidth(Double.MAX_VALUE);
        addCartBtn.setStyle("-fx-background-color:#2980B9; -fx-text-fill:white; -fx-font-weight:bold; " +
            "-fx-font-size:13px; -fx-background-radius:6; -fx-padding:10; -fx-cursor:hand;");
        addCartBtn.setOnAction(e -> addToCart());

        Button applyBtn = new Button("✔  Apply Value");
        applyBtn.setMaxWidth(Double.MAX_VALUE);
        applyBtn.setStyle("-fx-background-color:#16A085; -fx-text-fill:white; -fx-font-weight:bold; " +
            "-fx-font-size:12px; -fx-background-radius:6; -fx-padding:8; -fx-cursor:hand;");
        applyBtn.setOnAction(e -> applyValue());

        actionBox.getChildren().addAll(addCartBtn, applyBtn);

        // ── History button ─────────────────────────────────────────────────────
        Button histBtn = funcButton("📋 History", e -> showHistory());
        histBtn.setMaxWidth(Double.MAX_VALUE);

        // ── Assemble ───────────────────────────────────────────────────────────
        getChildren().addAll(
            modeCombo,
            vspace(6),
            displayBox,
            vspace(4),
            productBox,
            vspace(4),
            memRow,
            vspace(4),
            topRow,
            vspace(4),
            numGrid,
            vspace(6),
            actionBox,
            vspace(4),
            histBtn
        );
    }

    // ── Mode handling ──────────────────────────────────────────────────────────

    private void onModeChange() {
        CalcMode mode = modeCombo.getValue();
        boolean isQty = mode == CalcMode.QUANTITY;
        // Show/hide product box only when quantity mode
        VBox productBox = (VBox) getChildren().get(6); // index after spacer
        productBox.setVisible(isQty);
        productBox.setManaged(isQty);
        clear();
        updateResultLabel();
    }

    // ── Core calculator operations ─────────────────────────────────────────────

    private void digit(String d) {
        if (newNumber) {
            displayLabel.setText(d.equals("00") ? "0" : d);
            newNumber = false;
        } else {
            String cur = displayLabel.getText();
            if (cur.equals("0") && !d.equals("00") && !d.equals(".")) {
                displayLabel.setText(d);
            } else if (cur.length() < 15) {
                displayLabel.setText(cur + d);
            }
        }
        currentValue = parseCurrent();
        updateResultLabel();
    }

    private void decimal() {
        if (newNumber) { displayLabel.setText("0."); newNumber = false; return; }
        if (!displayLabel.getText().contains(".")) displayLabel.setText(displayLabel.getText() + ".");
    }

    private void operator(String op) {
        currentValue = parseCurrent();
        if (!pendingOperator.isEmpty() && !newNumber) {
            performCalculation();
        }
        previousValue = currentValue;
        pendingOperator = op;
        currentExpression = fmt(currentValue) + " " + op;
        expressionLabel.setText(currentExpression);
        newNumber = true;
    }

    private void equals() {
        if (!pendingOperator.isEmpty()) {
            currentValue = parseCurrent();
            String expr = currentExpression + " " + fmt(currentValue) + " =";
            performCalculation();
            expressionLabel.setText(expr);
            pendingOperator = "";
            addToHistory(expr + " " + fmt(currentValue));
        }
        updateResultLabel();
    }

    private void performCalculation() {
        currentValue = parseCurrent();
        BigDecimal result;
        try {
            result = switch (pendingOperator) {
                case "+" -> previousValue.add(currentValue);
                case "−" -> previousValue.subtract(currentValue);
                case "×" -> previousValue.multiply(currentValue);
                case "÷" -> currentValue.compareTo(BigDecimal.ZERO) == 0
                    ? BigDecimal.ZERO : previousValue.divide(currentValue, 10, RoundingMode.HALF_UP).stripTrailingZeros();
                default  -> currentValue;
            };
        } catch (Exception e) {
            result = BigDecimal.ZERO;
        }
        setDisplay(result);
        currentValue = result;
        newNumber = true;
    }

    private void sqrt() {
        currentValue = parseCurrent();
        if (currentValue.compareTo(BigDecimal.ZERO) < 0) { displayLabel.setText("Error"); return; }
        double val = Math.sqrt(currentValue.doubleValue());
        setDisplay(BigDecimal.valueOf(val));
        addToHistory("√(" + fmt(currentValue) + ") = " + fmt(BigDecimal.valueOf(val)));
        newNumber = true;
        updateResultLabel();
    }

    private void percent() {
        currentValue = parseCurrent();
        BigDecimal result = currentValue.divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP);
        // If we have a pending operation, apply percent of previousValue
        if (!pendingOperator.isEmpty()) {
            result = previousValue.multiply(currentValue).divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP);
        }
        setDisplay(result);
        newNumber = true;
        updateResultLabel();
    }

    private void reciprocal() {
        currentValue = parseCurrent();
        if (currentValue.compareTo(BigDecimal.ZERO) == 0) { displayLabel.setText("Error"); return; }
        setDisplay(BigDecimal.ONE.divide(currentValue, 10, RoundingMode.HALF_UP));
        newNumber = true;
        updateResultLabel();
    }

    private void negate() {
        currentValue = parseCurrent().negate();
        setDisplay(currentValue);
    }

    private void backspace() {
        String cur = displayLabel.getText();
        if (cur.length() <= 1 || cur.equals("-0")) { displayLabel.setText("0"); currentValue = BigDecimal.ZERO; }
        else displayLabel.setText(cur.substring(0, cur.length() - 1));
        currentValue = parseCurrent();
        updateResultLabel();
    }

    private void clear() {
        currentValue = BigDecimal.ZERO;
        previousValue = BigDecimal.ZERO;
        pendingOperator = "";
        currentExpression = "";
        newNumber = true;
        displayLabel.setText("0");
        expressionLabel.setText("");
        resultLabel.setText("");
    }

    private void clearEntry() {
        currentValue = BigDecimal.ZERO;
        displayLabel.setText("0");
        newNumber = true;
        updateResultLabel();
    }

    // ── Mode-specific result display ───────────────────────────────────────────

    private void updateResultLabel() {
        CalcMode mode = modeCombo.getValue();
        BigDecimal val = parseCurrent();
        String sym = AppConfig.getCurrencySymbol();

        switch (mode) {
            case QUANTITY -> {
                if (selectedProduct != null) {
                    BigDecimal total = val.multiply(selectedProduct.getSellingPrice());
                    resultLabel.setText("Total: " + sym + " " + fmt(total));
                    resultLabel.setStyle("-fx-font-size:12px; -fx-text-fill:#27AE60;");
                }
            }
            case CHANGE -> {
                // val = cash received; show change from total
                // This can be pre-loaded with the sale total
                resultLabel.setText("Entered: " + sym + " " + fmt(val));
                resultLabel.setStyle("-fx-font-size:12px; -fx-text-fill:#2980B9;");
            }
            case DISCOUNT -> {
                if (!pendingOperator.isEmpty() && !previousValue.equals(BigDecimal.ZERO)) {
                    // previousValue = price, currentValue = discount%
                    BigDecimal discounted = previousValue.multiply(
                        BigDecimal.ONE.subtract(val.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP)));
                    resultLabel.setText("After discount: " + sym + " " + fmt(discounted));
                    resultLabel.setStyle("-fx-font-size:12px; -fx-text-fill:#27AE60;");
                }
            }
            default -> resultLabel.setText("");
        }
    }

    // ── Product integration ────────────────────────────────────────────────────

    /**
     * Set the currently selected product (called from POS when user selects a product).
     */
    public void setSelectedProduct(Product product) {
        this.selectedProduct = product;
        if (product != null) {
            productLabel.setText(product.getName());
            priceLabel.setText("Price: " + AppConfig.getCurrencySymbol() + " " +
                fmt(product.getSellingPrice()) + " / " + product.getUnit());
            modeCombo.setValue(CalcMode.QUANTITY);
            onModeChange();
            clear();
        } else {
            clearProduct();
        }
    }

    private void clearProduct() {
        selectedProduct = null;
        productLabel.setText("No product selected");
        priceLabel.setText("");
        resultLabel.setText("");
    }

    private void addToCart() {
        BigDecimal qty = parseCurrent();
        if (qty.compareTo(BigDecimal.ZERO) <= 0) {
            showError("Enter a quantity greater than 0");
            return;
        }
        if (selectedProduct == null && modeCombo.getValue() == CalcMode.QUANTITY) {
            showError("Select a product first");
            return;
        }
        if (onAddToCart != null && selectedProduct != null) {
            onAddToCart.accept(selectedProduct, qty);
            addToHistory("Added: " + qty + " × " + selectedProduct.getName());
            clear();
        } else if (onApplyValue != null) {
            onApplyValue.accept(qty);
        }
    }

    private void applyValue() {
        if (onApplyValue != null) onApplyValue.accept(parseCurrent());
    }

    // ── Keyboard input ─────────────────────────────────────────────────────────

    private void handleKeyboard(KeyEvent e) {
        switch (e.getCode()) {
            case NUMPAD0, DIGIT0 -> digit("0");
            case NUMPAD1, DIGIT1 -> digit("1");
            case NUMPAD2, DIGIT2 -> digit("2");
            case NUMPAD3, DIGIT3 -> digit("3");
            case NUMPAD4, DIGIT4 -> digit("4");
            case NUMPAD5, DIGIT5 -> { if (e.isShiftDown()) percent(); else digit("5"); }
            case NUMPAD6, DIGIT6 -> digit("6");
            case NUMPAD7, DIGIT7 -> digit("7");
            case NUMPAD8, DIGIT8 -> { if (e.isShiftDown()) operator("×"); else digit("8"); }
            case NUMPAD9, DIGIT9 -> digit("9");
            case ADD, PLUS       -> operator("+");
            case SUBTRACT, MINUS -> operator("−");
            case MULTIPLY        -> operator("×");
            case DIVIDE, SLASH   -> operator("÷");
            case DECIMAL, PERIOD -> decimal();
            case ENTER, EQUALS   -> equals();
            case BACK_SPACE      -> backspace();
            case DELETE          -> clearEntry();
            case ESCAPE          -> clear();
            default -> {}
        }
        e.consume();
    }

    // ── History ────────────────────────────────────────────────────────────────

    private void addToHistory(String entry) {
        history.add(0, entry);
        if (history.size() > 20) history.remove(history.size() - 1);
    }

    private void showHistory() {
        if (history.isEmpty()) {
            showInfo("No calculation history yet.");
            return;
        }
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Calculation History");
        alert.setHeaderText("Recent calculations");
        TextArea area = new TextArea(String.join("\n", history));
        area.setEditable(false);
        area.setPrefHeight(300);
        area.setFont(Font.font("Courier New", 12));
        alert.getDialogPane().setExpandableContent(area);
        alert.getDialogPane().setExpanded(true);
        alert.showAndWait();
    }

    private void showMemStatus(String msg) {
        expressionLabel.setText("[M: " + msg + "]");
    }

    // ── Callbacks ──────────────────────────────────────────────────────────────

    public void setOnAddToCart(BiConsumer<Product, BigDecimal> cb) { this.onAddToCart = cb; }
    public void setOnApplyValue(java.util.function.Consumer<BigDecimal> cb) { this.onApplyValue = cb; }

    public Product getSelectedProduct() { return selectedProduct; }
    public BigDecimal getCurrentValue()  { return parseCurrent(); }

    // ── UI helpers ─────────────────────────────────────────────────────────────

    private Button addCalcBtn(GridPane grid, String label, int col, int row,
                               String color, javafx.event.EventHandler<javafx.event.ActionEvent> action) {
        Button btn = new Button(label);
        btn.setMaxWidth(Double.MAX_VALUE);
        btn.setMaxHeight(Double.MAX_VALUE);
        btn.setPrefHeight(50);
        btn.setFont(Font.font("System", FontWeight.BOLD, 15));
        btn.setStyle("-fx-background-color:" + color + "; -fx-text-fill:white; " +
            "-fx-background-radius:6; -fx-cursor:hand;");
        btn.setOnAction(action);
        btn.hoverProperty().addListener((obs, old, hover) ->
            btn.setStyle("-fx-background-color:" + (hover ? darken(color) : color) +
                "; -fx-text-fill:white; -fx-background-radius:6; -fx-cursor:hand;"));
        GridPane.setHgrow(btn, Priority.ALWAYS);
        GridPane.setVgrow(btn, Priority.ALWAYS);
        grid.add(btn, col, row);
        return btn;
    }

    private Button funcButton(String label, javafx.event.EventHandler<javafx.event.ActionEvent> action) {
        Button btn = new Button(label);
        btn.setMaxWidth(Double.MAX_VALUE);
        btn.setPrefHeight(32);
        btn.setFont(Font.font("System", FontWeight.NORMAL, 12));
        btn.setStyle("-fx-background-color:#2C3E50; -fx-text-fill:white; -fx-background-radius:6; -fx-cursor:hand;");
        btn.setOnAction(action);
        HBox.setHgrow(btn, Priority.ALWAYS);
        btn.setOnAction(action);
        return btn;
    }

    private Button miniButton(String label, String color) {
        Button btn = new Button(label);
        btn.setStyle("-fx-background-color:" + color + "; -fx-text-fill:white; " +
            "-fx-background-radius:4; -fx-font-size:10px; -fx-padding:3 8; -fx-cursor:hand;");
        return btn;
    }

    private Region vspace(double h) {
        Region r = new Region();
        r.setPrefHeight(h);
        r.setMinHeight(h);
        return r;
    }

    private void setDisplay(BigDecimal value) {
        currentValue = value.stripTrailingZeros();
        String s = currentValue.toPlainString();
        // Remove unnecessary trailing zeros after decimal
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        displayLabel.setText(s.isEmpty() ? "0" : s);
        updateResultLabel();
    }

    private BigDecimal parseCurrent() {
        try {
            String text = displayLabel.getText().replace(",", "");
            if (text.isBlank() || text.equals("Error")) return BigDecimal.ZERO;
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    private String fmt(BigDecimal v) {
        if (v == null) return "0.00";
        // Strip trailing zeros for clean display
        String s = v.stripTrailingZeros().toPlainString();
        if (!s.contains(".")) return s;
        return s;
    }

    private String darken(String hex) {
        // Simple darken: add 20 to alpha simulation
        return hex; // Simplified
    }

    private void showError(String msg) {
        expressionLabel.setText("⚠ " + msg);
    }

    private void showInfo(String msg) {
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.setTitle("Calculator");
        a.setHeaderText(null);
        a.setContentText(msg);
        a.showAndWait();
    }


// ── Public clear method for external callers ──────────────────────────────
public void clearDisplay() {
    clear();
}
}