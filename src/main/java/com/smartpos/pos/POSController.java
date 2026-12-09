package com.smartpos.pos;

import com.smartpos.app.AppAlerts;
import com.smartpos.hardware.BarcodeScanner;
import com.smartpos.models.Models.*;
import com.smartpos.repositories.CategoryRepository;
import com.smartpos.repositories.CustomerRepository;
import com.smartpos.repositories.ProductRepository;
import com.smartpos.repositories.SaleRepository;
import com.smartpos.security.SessionManager;
import com.smartpos.utilities.AppConfig;
import com.smartpos.utilities.PrintDialog;
import com.smartpos.utilities.PrintService;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URL;
import java.util.*;
import java.util.stream.Collectors;

public class POSController implements Initializable {

    @FXML private ToggleButton  barcodeModeBtn, manualModeBtn;
    @FXML private VBox          barcodeModePanel, manualModePanel;
    @FXML private TextField     barcodeField, manualSearchField, manualCodeField, manualQtyField;
    @FXML private Label         scannerStatusLabel, searchResultsLabel;
    @FXML private ComboBox<Customer>   customerCombo;
    @FXML private ComboBox<String>     suspendedCombo;
    @FXML private HBox          categoryBar;
    @FXML private FlowPane      productGrid;
    @FXML private ScrollPane    productGridScroll;
    @FXML private VBox          searchResultsPanel, cartItemsVBox, calcContainer;
    @FXML private VBox          emptyCartPlaceholder, calculatorPanel;
    @FXML private ListView<Product> searchResultsList;
    @FXML private Label         itemCountLabel, subtotalLabel, discountAmtLabel;
    @FXML private Label         taxLabel, totalLabel, changeLabel;
    @FXML private TextField     discountField, cashReceivedField, refField;
    @FXML private Button        chargeButton, btnCash, btnCard, btnCredit, btnSplit, calcToggleBtn;
    @FXML private HBox          cashPanel, quickCashPanel, refPanel;

    private final List<CartItem>     cart         = new ArrayList<>();
    private final ProductRepository  productRepo  = new ProductRepository();
    private final SaleRepository     saleRepo     = new SaleRepository();
    private final CustomerRepository customerRepo = new CustomerRepository();
    private final CategoryRepository catRepo      = new CategoryRepository();

    private List<Product> allProducts = new ArrayList<>();
    private String        paymentMethod = "CASH";
    private int           selectedCategoryId = -1;
    private boolean       calcVisible = true;
    private int           suspendCounter = 1;

    private final Map<String, List<CartItem>> suspendedSales = new LinkedHashMap<>();
    private POSCalculator calculator;
    private long lastBarcodeKeyTime = 0;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setupCalculator();
        setupCustomerCombo();
        setupSuspendedCombo();
        setupSearchResultsList();
        installBarcodeInterceptor();
        loadCategories();
        loadAllProducts();
        switchToBarcode();
        selectCash();
        updateEmptyState();
        recalcTotals();
        Platform.runLater(() -> { if (barcodeField != null) barcodeField.requestFocus(); });
    }

    // ── CALCULATOR ──────────────────────────────────────────────────────────────

    private void setupCalculator() {
        calculator = new POSCalculator();
        calculator.setOnAddToCart((product, qty) -> {
            addToCart(product, qty);
            Platform.runLater(() -> { if (barcodeField != null) barcodeField.requestFocus(); });
        });
        calculator.setOnApplyValue(value -> {
            if (cashReceivedField != null) {
                cashReceivedField.setText(fmt(value));
                calcChange();
            }
        });
        if (calcContainer != null) {
            calcContainer.getChildren().setAll(calculator);
            VBox.setVgrow(calculator, Priority.ALWAYS);
        }
    }

    // ── CLEAR DISPLAY (exposed for newSale) ────────────────────────────────────
    // Called via calculator field access

    // ── MODES ───────────────────────────────────────────────────────────────────

    @FXML private void switchToBarcode() {
        setMode(true);
        Platform.runLater(() -> { if (barcodeField != null) barcodeField.requestFocus(); });
    }
    @FXML private void switchToManual() {
        setMode(false);
        Platform.runLater(() -> { if (manualSearchField != null) manualSearchField.requestFocus(); });
    }

    private void setMode(boolean barcodeMode) {
        if (barcodeModeBtn  != null) barcodeModeBtn.setSelected(barcodeMode);
        if (manualModeBtn   != null) manualModeBtn.setSelected(!barcodeMode);

        String activeStyle   = "-fx-background-color:#2980B9;-fx-text-fill:white;-fx-font-weight:bold;-fx-font-size:12px;-fx-background-radius:8 0 0 8;-fx-padding:8 16;-fx-cursor:hand;-fx-pref-height:36px;";
        String inactiveStyle = "-fx-background-color:#ECF0F1;-fx-text-fill:#2C3E50;-fx-font-weight:bold;-fx-font-size:12px;-fx-background-radius:0 8 8 0;-fx-padding:8 16;-fx-cursor:hand;-fx-pref-height:36px;";

        if (barcodeModeBtn != null) barcodeModeBtn.setStyle(barcodeMode ? activeStyle : inactiveStyle);
        if (manualModeBtn  != null) manualModeBtn.setStyle(!barcodeMode ? activeStyle : inactiveStyle);

        setVisible(barcodeModePanel, barcodeMode);
        setVisible(manualModePanel, !barcodeMode);
        if (barcodeMode) hideSearchResults();
    }

    @FXML private void toggleCalculator() {
        calcVisible = !calcVisible;
        setVisible(calculatorPanel, calcVisible);
        if (calcToggleBtn != null) calcToggleBtn.setText(calcVisible ? "◀ Hide" : "▶ Calc");
    }

    // ── BARCODE INTERCEPTOR ─────────────────────────────────────────────────────

    private void installBarcodeInterceptor() {
        if (barcodeField == null) return;

        barcodeField.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) { onBarcodeAdd(); e.consume(); }
        });

        barcodeField.textProperty().addListener((obs, old, val) -> {
            long now = System.currentTimeMillis();
            long gap  = now - lastBarcodeKeyTime;
            lastBarcodeKeyTime = now;
            if (val.length() == 13 && val.matches("\\d+") && gap < 150) {
                Platform.runLater(this::onBarcodeAdd);
            }
        });

        Platform.runLater(() -> {
            if (barcodeField.getScene() != null) {
                BarcodeScanner.installGlobalInterceptor(barcodeField.getScene(), barcode -> {
                    if (barcodeModeBtn != null && barcodeModeBtn.isSelected()) {
                        barcodeField.setText(barcode);
                        handleBarcodeInput(barcode);
                    }
                });
                setScannerStatus(true, "Scanner Ready");
            }
        });
    }

    @FXML private void onBarcodeAdd() {
        if (barcodeField == null) return;
        String input = barcodeField.getText().trim();
        if (input.isEmpty()) return;
        handleBarcodeInput(input);
        barcodeField.clear();
        barcodeField.requestFocus();
    }

    private void handleBarcodeInput(String input) {
        // 1. Exact barcode match
        Optional<Product> byBarcode = allProducts.stream()
            .filter(p -> input.equalsIgnoreCase(p.getBarcode())).findFirst();
        if (byBarcode.isPresent()) { addToCart(byBarcode.get(), BigDecimal.ONE); setScannerStatus(true, byBarcode.get().getName()); return; }

        // 2. Product code match
        Optional<Product> byCode = allProducts.stream()
            .filter(p -> input.equalsIgnoreCase(p.getCode())).findFirst();
        if (byCode.isPresent()) { addToCart(byCode.get(), BigDecimal.ONE); setScannerStatus(true, byCode.get().getName()); return; }

        // 3. SKU match
        Optional<Product> bySku = allProducts.stream()
            .filter(p -> input.equalsIgnoreCase(p.getSku())).findFirst();
        if (bySku.isPresent()) { addToCart(bySku.get(), BigDecimal.ONE); setScannerStatus(true, bySku.get().getName()); return; }

        // Not found
        setScannerStatus(false, "Not found: " + input + " — try Manual mode");
        new Thread(() -> {
            try { Thread.sleep(3000); } catch (InterruptedException ignored) {}
            Platform.runLater(() -> setScannerStatus(true, "Scanner Ready"));
        }).start();
    }

    private void setScannerStatus(boolean ok, String msg) {
        if (scannerStatusLabel == null) return;
        scannerStatusLabel.setText((ok ? "⬤ " : "⚠ ") + msg);
        scannerStatusLabel.setStyle("-fx-font-size:11px;-fx-padding:0 8;-fx-text-fill:" +
            (ok ? "#27AE60" : "#E74C3C") + ";");
    }

    // ── MANUAL MODE ─────────────────────────────────────────────────────────────

    @FXML private void onManualSearch() {
        if (manualSearchField == null) return;
        String query = manualSearchField.getText().trim();
        if (query.isBlank()) { hideSearchResults(); return; }

        String lq = query.toLowerCase();
        List<Product> results = allProducts.stream()
            .filter(p -> p.getName().toLowerCase().contains(lq) ||
                (p.getCode()    != null && p.getCode().toLowerCase().contains(lq)) ||
                (p.getBarcode() != null && p.getBarcode().contains(query)) ||
                (p.getSku()     != null && p.getSku().toLowerCase().contains(lq)))
            .sorted(Comparator.comparing(p -> p.getName().toLowerCase().startsWith(lq) ? "0" : "1"))
            .limit(50)
            .collect(Collectors.toList());

        showSearchResults(results, query);
    }

    @FXML private void clearManualSearch() {
        if (manualSearchField != null) manualSearchField.clear();
        hideSearchResults();
        if (manualSearchField != null) manualSearchField.requestFocus();
    }

    @FXML private void addManualByCode() {
        if (manualCodeField == null) return;
        String code = manualCodeField.getText().trim();
        BigDecimal qty = BigDecimal.ONE;
        try {
            qty = new BigDecimal(manualQtyField != null ? manualQtyField.getText().trim() : "1");
            if (qty.compareTo(BigDecimal.ZERO) <= 0) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            AppAlerts.warning("Please enter a valid quantity greater than 0.");
            return;
        }
        if (code.isBlank()) {
            AppAlerts.warning("Please enter a product code or barcode number.");
            return;
        }
        final BigDecimal finalQty = qty;
        Optional<Product> found = allProducts.stream()
            .filter(p -> code.equalsIgnoreCase(p.getBarcode()) ||
                         code.equalsIgnoreCase(p.getCode())    ||
                         code.equalsIgnoreCase(p.getSku()))
            .findFirst();

        if (found.isPresent()) {
            addToCart(found.get(), finalQty);
            manualCodeField.clear();
            if (manualQtyField != null) manualQtyField.setText("1");
            manualCodeField.requestFocus();
            setScannerStatus(true, finalQty + " × " + found.get().getName());
        } else {
            AppAlerts.info("Product Not Found",
                "No product found with code/barcode: \"" + code + "\"\n\n" +
                "• Double-check the code and try again\n" +
                "• Use the search field above to find by product name\n" +
                "• Add the product via Products module if it's new");
            manualCodeField.selectAll();
            manualCodeField.requestFocus();
        }
    }

    private void showSearchResults(List<Product> results, String query) {
        if (searchResultsPanel == null) return;
        setVisible(searchResultsPanel, true);
        setVisible(productGridScroll, false);
        if (searchResultsLabel != null) searchResultsLabel.setText("Found " + results.size() + " products for \"" + query + "\"");
        if (searchResultsList  != null) searchResultsList.setItems(FXCollections.observableArrayList(results));
    }

    private void hideSearchResults() {
        if (searchResultsPanel == null) return;
        setVisible(searchResultsPanel, false);
        setVisible(productGridScroll, true);
    }

    @FXML private void backToGrid() { hideSearchResults(); }

    private void setupSearchResultsList() {
        if (searchResultsList == null) return;
        searchResultsList.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(Product p, boolean empty) {
                super.updateItem(p, empty);
                if (empty || p == null) { setGraphic(null); return; }

                HBox row = new HBox(10);
                row.setAlignment(Pos.CENTER_LEFT);
                row.setPadding(new Insets(8, 12, 8, 12));

                VBox info = new VBox(2); HBox.setHgrow(info, Priority.ALWAYS);
                Label nameLbl = new Label(p.getName());
                nameLbl.setStyle("-fx-font-weight:bold;-fx-font-size:13px;");
                String detailText = "";
                if (p.getCode() != null && !p.getCode().isBlank()) detailText += "Code: " + p.getCode() + "  ";
                if (p.getBarcode() != null && !p.getBarcode().isBlank()) detailText += "Barcode: " + p.getBarcode() + "  ";
                detailText += "Stock: " + fmt0(p.getStockQuantity()) + " " + nvl(p.getUnit());
                Label detLbl = new Label(detailText);
                detLbl.setStyle("-fx-font-size:10px;-fx-text-fill:#7F8C8D;");
                info.getChildren().addAll(nameLbl, detLbl);

                Label priceLbl = new Label(AppConfig.getCurrencySymbol() + " " + fmt(p.getSellingPrice()));
                priceLbl.setStyle("-fx-font-size:13px;-fx-font-weight:bold;-fx-text-fill:#2980B9;");

                Spinner<Integer> qtySpinner = new Spinner<>(1, 9999, 1);
                qtySpinner.setEditable(true); qtySpinner.setPrefWidth(80);

                Button addBtn = new Button("Add");
                addBtn.setStyle("-fx-background-color:#27AE60;-fx-text-fill:white;-fx-font-weight:bold;-fx-background-radius:6;-fx-cursor:hand;-fx-padding:6 14;");
                addBtn.setOnAction(e -> {
                    addToCart(p, BigDecimal.valueOf(qtySpinner.getValue()));
                    if (calculator != null) calculator.setSelectedProduct(p);
                });

                boolean outOfStock = "OUT_OF_STOCK".equals(p.getStockStatus()) && !p.isAllowNegativeStock();
                if (outOfStock) { setOpacity(0.5); addBtn.setDisable(true); }

                row.getChildren().addAll(info, priceLbl, qtySpinner, addBtn);
                setGraphic(row);
            }
        });
        searchResultsList.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                Product sel = searchResultsList.getSelectionModel().getSelectedItem();
                if (sel != null) {
                    addToCart(sel, BigDecimal.ONE);
                    if (calculator != null) calculator.setSelectedProduct(sel);
                }
            }
        });
    }

    // ── DATA LOADING ────────────────────────────────────────────────────────────

    private void setupCustomerCombo() {
        if (customerCombo == null) return;
        customerCombo.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Customer customer, boolean empty) {
                super.updateItem(customer, empty);
                setText(empty || customer == null ? null : customerDisplayName(customer));
            }
        });
        customerCombo.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(Customer customer, boolean empty) {
                super.updateItem(customer, empty);
                setText(empty || customer == null ? null : customerDisplayName(customer));
            }
        });
        refreshCustomers();
    }

    public void refreshCustomers() {
        if (customerCombo == null) return;
        UUID selectedId = customerCombo.getValue() != null ? customerCombo.getValue().getId() : null;
        Task<List<Customer>> t = new Task<>() {
            @Override protected List<Customer> call() { return customerRepo.findAll(true); }
        };
        t.setOnSucceeded(e -> {
            List<Customer> customers = t.getValue();
            customerCombo.setItems(FXCollections.observableArrayList(customers));
            Customer selected = customers.stream()
                .filter(customer -> selectedId != null && selectedId.equals(customer.getId()))
                .findFirst()
                .orElse(null);
            if (selected != null) customerCombo.getSelectionModel().select(selected);
            else if (!customers.isEmpty()) customerCombo.getSelectionModel().selectFirst();
        });
        new Thread(t).start();
    }

    private String customerDisplayName(Customer customer) {
        String name = customer.getName() != null ? customer.getName() : "";
        String phone = customer.getPhone() != null ? customer.getPhone().trim() : "";
        return phone.isEmpty() ? name : name + " — " + phone;
    }

    private void setupSuspendedCombo() {
        if (suspendedCombo == null) return;
        suspendedCombo.setOnAction(e -> {
            String sel = suspendedCombo.getValue();
            if (sel != null && suspendedSales.containsKey(sel)) resumeNamedSale(sel);
        });
    }

    private void loadCategories() {
        Task<List<Category>> t = new Task<>() {
            @Override protected List<Category> call() { return catRepo.findAll(); }
        };
        t.setOnSucceeded(e -> buildCategoryBar(t.getValue()));
        new Thread(t).start();
    }

    private void buildCategoryBar(List<Category> cats) {
        if (categoryBar == null) return;
        categoryBar.getChildren().clear();
        categoryBar.getChildren().add(categoryChipBtn("All", -1, true));
        for (Category c : cats) categoryBar.getChildren().add(categoryChipBtn(c.getName(), c.getId(), false));
    }

    private Button categoryChipBtn(String label, int catId, boolean active) {
        Button btn = new Button(label);
        btn.getStyleClass().add("category-btn");
        if (active) btn.getStyleClass().add("category-btn-active");
        btn.setOnAction(e -> {
            selectedCategoryId = catId;
            if (categoryBar != null) categoryBar.getChildren().forEach(n -> n.getStyleClass().removeAll("category-btn-active"));
            btn.getStyleClass().add("category-btn-active");
            filterAndShowProducts();
        });
        return btn;
    }

    private void loadAllProducts() {
        Task<List<Product>> t = new Task<>() {
            @Override protected List<Product> call() { return productRepo.findAll(true); }
        };
        t.setOnSucceeded(e -> { allProducts = t.getValue(); filterAndShowProducts(); });
        new Thread(t).start();
    }

    private void filterAndShowProducts() {
        List<Product> display = allProducts.stream()
            .filter(p -> selectedCategoryId == -1 || p.getCategoryId() == selectedCategoryId)
            .collect(Collectors.toList());
        buildProductGrid(display);
    }

    private void buildProductGrid(List<Product> products) {
        if (productGrid == null) return;
        productGrid.getChildren().clear();
        for (Product p : products) productGrid.getChildren().add(buildProductCard(p));
    }

    private VBox buildProductCard(Product p) {
        VBox card = new VBox(4);
        card.setAlignment(Pos.CENTER);
        card.setPadding(new Insets(10));
        card.setPrefWidth(128); card.setPrefHeight(115);
        String stockDot = switch (p.getStockStatus()) {
            case "OUT_OF_STOCK" -> "🔴"; case "LOW_STOCK" -> "🟠"; default -> "🟢";
        };
        boolean out = "OUT_OF_STOCK".equals(p.getStockStatus()) && !p.isAllowNegativeStock();

        Label emoji = new Label("📦"); emoji.setStyle("-fx-font-size:22px;");
        Label name  = new Label(p.getName()); name.setWrapText(true); name.setMaxWidth(115);
        name.setStyle("-fx-font-size:11px;-fx-font-weight:bold;-fx-text-alignment:center;-fx-alignment:center;");
        Label price = new Label(AppConfig.getCurrencySymbol() + " " + fmt(p.getSellingPrice()));
        price.setStyle("-fx-font-size:12px;-fx-text-fill:#2980B9;-fx-font-weight:bold;");
        Label stk   = new Label(stockDot + " " + fmt0(p.getStockQuantity()));
        stk.setStyle("-fx-font-size:9px;-fx-text-fill:#7F8C8D;");
        card.getChildren().addAll(emoji, name, price, stk);

        String baseStyle = "-fx-background-color:white;-fx-background-radius:10;-fx-border-color:#DEE2E6;-fx-border-radius:10;-fx-border-width:1;-fx-cursor:hand;-fx-effect:dropshadow(gaussian,rgba(0,0,0,0.05),4,0,0,1);";
        String hoverStyle = "-fx-background-color:#EBF5FB;-fx-background-radius:10;-fx-border-color:#2980B9;-fx-border-radius:10;-fx-border-width:2;-fx-cursor:hand;";
        card.setStyle(baseStyle);

        if (out) {
            card.setOpacity(0.45);
        } else {
            card.setOnMouseClicked(e -> { addToCart(p, BigDecimal.ONE); if (calculator != null) calculator.setSelectedProduct(p); });
            card.setOnMouseEntered(e -> card.setStyle(hoverStyle));
            card.setOnMouseExited(e  -> card.setStyle(baseStyle));
        }
        return card;
    }

    // ── CART ────────────────────────────────────────────────────────────────────

    private void addToCart(Product product, BigDecimal qty) {
        if (product.isTrackStock() && !product.isAllowNegativeStock()) {
            BigDecimal inCart = cart.stream()
                .filter(ci -> ci.getProduct().getId().equals(product.getId()))
                .map(CartItem::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (inCart.add(qty).compareTo(product.getStockQuantity()) > 0) {
                AppAlerts.warning("Insufficient Stock: Only " + fmt0(product.getStockQuantity()) + " " +
                    nvl(product.getUnit()) + " available for \"" + product.getName() + "\".");
                return;
            }
        }
        Optional<CartItem> existing = cart.stream()
            .filter(ci -> ci.getProduct().getId().equals(product.getId())).findFirst();
        if (existing.isPresent()) {
            CartItem item = existing.get();
            item.setQuantity(item.getQuantity().add(qty));
            refreshCartRow(item);
        } else {
            CartItem item = new CartItem(product, qty);
            cart.add(item);
            addCartRow(item);
        }
        recalcTotals();
        updateEmptyState();
    }

    private void addCartRow(CartItem item) {
        if (cartItemsVBox == null) return;
        HBox row = buildCartRow(item);
        row.setId("cart-" + item.getProduct().getId());
        cartItemsVBox.getChildren().add(row);
    }

    private void refreshCartRow(CartItem item) {
        if (cartItemsVBox == null) return;
        cartItemsVBox.getChildren().removeIf(n -> ("cart-" + item.getProduct().getId()).equals(n.getId()));
        HBox row = buildCartRow(item);
        row.setId("cart-" + item.getProduct().getId());
        int idx = cart.indexOf(item);
        if (idx >= 0 && idx < cartItemsVBox.getChildren().size()) cartItemsVBox.getChildren().add(idx, row);
        else cartItemsVBox.getChildren().add(row);
    }

    private HBox buildCartRow(CartItem item) {
        HBox row = new HBox(6);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(8, 12, 8, 12));
        row.setStyle("-fx-border-color:#F0F4F8;-fx-border-width:0 0 1 0;-fx-background-color:white;");

        VBox nameBox = new VBox(2); HBox.setHgrow(nameBox, Priority.ALWAYS);
        Label nameLbl = new Label(item.getProductName());
        nameLbl.setStyle("-fx-font-size:12px;-fx-font-weight:bold;-fx-text-fill:#2C3E50;");
        nameLbl.setMaxWidth(140); nameLbl.setWrapText(true);
        String bc = item.getProduct().getBarcode();
        Label barLbl = new Label(bc != null && !bc.isBlank() ? bc : "No barcode (manual entry)");
        barLbl.setStyle("-fx-font-size:9px;-fx-text-fill:#BDC3C7;-fx-font-family:'Courier New';");
        nameBox.getChildren().addAll(nameLbl, barLbl);

        Button minus = circleBtn("−", "#2980B9"); minus.setOnAction(e -> decreaseQty(item));
        Label qtyLbl = new Label(fmt0(item.getQuantity()));
        qtyLbl.setStyle("-fx-font-size:14px;-fx-font-weight:bold;-fx-text-fill:#2C3E50;-fx-pref-width:34;-fx-alignment:center;");
        Button plus = circleBtn("+", "#27AE60"); plus.setOnAction(e -> increaseQty(item));

        Label priceLbl = new Label(AppConfig.getCurrencySymbol() + " " + fmt(item.getSubtotal()));
        priceLbl.setStyle("-fx-font-size:13px;-fx-font-weight:bold;-fx-text-fill:#2980B9;-fx-pref-width:80;-fx-alignment:center-right;");

        TextField discInput = new TextField(fmt(item.getDiscountPct()));
        discInput.setPrefWidth(44);
        discInput.setStyle("-fx-pref-height:24px;-fx-font-size:11px;-fx-background-radius:4;-fx-border-radius:4;-fx-border-color:#DEE2E6;-fx-padding:0 4;");
        discInput.setPromptText("Disc%");
        discInput.textProperty().addListener((obs, old, val) -> {
            try {
                item.setDiscountPct(new BigDecimal(val));
                priceLbl.setText(AppConfig.getCurrencySymbol() + " " + fmt(item.getSubtotal()));
                recalcTotals();
            } catch (NumberFormatException ignored) {}
        });

        Button removBtn = new Button("✕");
        removBtn.setStyle("-fx-background-color:transparent;-fx-text-fill:#E74C3C;-fx-cursor:hand;-fx-font-size:14px;-fx-padding:0 4;");
        removBtn.setOnAction(e -> removeFromCart(item));

        row.getChildren().addAll(nameBox, minus, qtyLbl, plus, discInput, priceLbl, removBtn);
        return row;
    }

    private Button circleBtn(String t, String color) {
        Button b = new Button(t);
        b.setStyle("-fx-background-color:" + color + ";-fx-text-fill:white;-fx-font-size:14px;-fx-font-weight:bold;-fx-background-radius:20;-fx-pref-width:28;-fx-pref-height:28;-fx-cursor:hand;-fx-padding:0;");
        return b;
    }

    private void increaseQty(CartItem item) { item.setQuantity(item.getQuantity().add(BigDecimal.ONE));      refreshCartRow(item); recalcTotals(); }
    private void decreaseQty(CartItem item) {
        BigDecimal nq = item.getQuantity().subtract(BigDecimal.ONE);
        if (nq.compareTo(BigDecimal.ZERO) <= 0) removeFromCart(item);
        else { item.setQuantity(nq); refreshCartRow(item); recalcTotals(); }
    }
    private void removeFromCart(CartItem item) {
        cart.remove(item);
        if (cartItemsVBox != null) cartItemsVBox.getChildren().removeIf(n -> ("cart-" + item.getProduct().getId()).equals(n.getId()));
        recalcTotals(); updateEmptyState();
    }

    @FXML private void clearCart() {
        if (cart.isEmpty()) return;
        if (!AppAlerts.confirm("Clear Cart", "Remove all " + cart.size() + " item(s)?")) return;
        cart.clear();
        if (cartItemsVBox != null) cartItemsVBox.getChildren().clear();
        recalcTotals(); updateEmptyState();
    }

    private void updateEmptyState() {
        boolean empty = cart.isEmpty();
        setVisible(emptyCartPlaceholder, empty);
    }

    // ── TOTALS ───────────────────────────────────────────────────────────────────

    @FXML private void recalcTotals() {
        BigDecimal subtotal = cart.stream().map(CartItem::getSubtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal discPct  = BigDecimal.ZERO;
        try { if (discountField != null) discPct = new BigDecimal(discountField.getText().trim()); } catch (Exception ignored) {}
        BigDecimal discAmt = subtotal.multiply(discPct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal after   = subtotal.subtract(discAmt);
        BigDecimal taxAmt  = after.multiply(BigDecimal.valueOf(AppConfig.getTaxRate())).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal total   = after.add(taxAmt);
        String sym = AppConfig.getCurrencySymbol();

        if (subtotalLabel   != null) subtotalLabel.setText(sym + " " + fmt(subtotal));
        if (discountAmtLabel!= null) discountAmtLabel.setText("−" + sym + " " + fmt(discAmt));
        if (taxLabel        != null) taxLabel.setText(sym + " " + fmt(taxAmt));
        if (totalLabel      != null) totalLabel.setText(sym + " " + fmt(total));
        if (chargeButton    != null) chargeButton.setText("✔  COMPLETE SALE  –  " + sym + " " + fmt(total));
        if (itemCountLabel  != null) itemCountLabel.setText(cart.size() + " item" + (cart.size() == 1 ? "" : "s"));
        calcChange();
    }

    @FXML private void calcChange() {
        BigDecimal total = parseTotal();
        BigDecimal cash  = BigDecimal.ZERO;
        try { if (cashReceivedField != null) cash = new BigDecimal(cashReceivedField.getText().trim()); } catch (Exception ignored) {}
        BigDecimal change = cash.subtract(total);
        if (changeLabel != null) {
            changeLabel.setText(AppConfig.getCurrencySymbol() + " " + fmt(change.max(BigDecimal.ZERO)));
            changeLabel.setStyle("-fx-font-size:16px;-fx-font-weight:bold;-fx-text-fill:" +
                (change.compareTo(BigDecimal.ZERO) >= 0 ? "#27AE60" : "#E74C3C") + ";");
        }
    }

    // ── PAYMENT ──────────────────────────────────────────────────────────────────

    @FXML private void selectCash() {
        paymentMethod = "CASH";
        activatePayBtn(btnCash);
        setVisible(cashPanel, true); setVisible(quickCashPanel, true); setVisible(refPanel, false);
    }
    @FXML private void selectCard() {
        paymentMethod = "CARD";
        activatePayBtn(btnCard);
        setVisible(cashPanel, false); setVisible(quickCashPanel, false); setVisible(refPanel, true);
    }
    @FXML private void selectCredit() {
        paymentMethod = "CREDIT";
        activatePayBtn(btnCredit);
        setVisible(cashPanel, false); setVisible(quickCashPanel, false); setVisible(refPanel, true);
    }
    @FXML private void selectSplit() {
        paymentMethod = "SPLIT";
        activatePayBtn(btnSplit);
        setVisible(cashPanel, true); setVisible(quickCashPanel, false); setVisible(refPanel, false);
    }

    private void activatePayBtn(Button active) {
        List.of(btnCash, btnCard, btnCredit, btnSplit).stream().filter(Objects::nonNull).forEach(b -> {
            b.getStyleClass().removeAll("btn-primary"); if (!b.getStyleClass().contains("btn-secondary")) b.getStyleClass().add("btn-secondary");
        });
        if (active != null) {
            active.getStyleClass().removeAll("btn-secondary"); if (!active.getStyleClass().contains("btn-primary")) active.getStyleClass().add("btn-primary");
        }
    }

    @FXML private void exactAmount() { if (cashReceivedField != null) { cashReceivedField.setText(fmt(parseTotal())); calcChange(); } }
    @FXML private void add100()  { addCash(100);  }
    @FXML private void add500()  { addCash(500);  }
    @FXML private void add1000() { addCash(1000); }
    @FXML private void add2000() { addCash(2000); }

    private void addCash(double amt) {
        if (cashReceivedField == null) return;
        BigDecimal cur = BigDecimal.ZERO;
        try { cur = new BigDecimal(cashReceivedField.getText()); } catch (Exception ignored) {}
        cashReceivedField.setText(fmt(cur.add(BigDecimal.valueOf(amt))));
        calcChange();
    }

    // ── COMPLETE SALE ─────────────────────────────────────────────────────────────

    @FXML private void completeSale() {
        if (cart.isEmpty()) { AppAlerts.warning("Cart is empty. Add products first."); return; }
        BigDecimal total = parseTotal();
        BigDecimal paid  = BigDecimal.ZERO;
        try { if (cashReceivedField != null) paid = new BigDecimal(cashReceivedField.getText().trim()); } catch (Exception ignored) {}
        if ("CASH".equals(paymentMethod) && paid.compareTo(total) < 0) {
            AppAlerts.warning("Cash Insufficient: Cash received is less than total. Enter sufficient amount.");
            return;
        }

        Sale sale = buildSaleObject(total, paid);
        if (chargeButton != null) { chargeButton.setDisable(true); chargeButton.setText("Processing..."); }

        Task<Sale> task = new Task<>() {
            @Override protected Sale call() throws Exception { return saleRepo.completeSale(sale); }
        };
        task.setOnSucceeded(e -> {
            if (chargeButton != null) chargeButton.setDisable(false);
            Sale completed = task.getValue();
            completed.setItems(saleRepo.loadItems(completed.getId()));
            completed.setPayments(saleRepo.loadPayments(completed.getId()));
            showSaleCompleteDialog(completed);
            loadAllProducts();
        });
        task.setOnFailed(e -> {
            if (chargeButton != null) chargeButton.setDisable(false);
            recalcTotals();
            AppAlerts.error("Sale Failed", task.getException() != null ? task.getException().getMessage() : "Unknown error");
        });
        new Thread(task).start();
    }

    private void showSaleCompleteDialog(Sale completed) {
        String sym = AppConfig.getCurrencySymbol();
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Sale Completed");
        alert.setHeaderText("✅  " + completed.getSaleNo() + " — Completed Successfully!");
        alert.setContentText(String.format(
            "Total:   %s %s\nPaid:    %s %s\nChange:  %s %s\nItems:   %d product(s)",
            sym, fmt(completed.getTotalAmount()),
            sym, fmt(completed.getPaidAmount()),
            sym, fmt(completed.getChangeAmount()),
            completed.getItems() != null ? completed.getItems().size() : 0));

        ButtonType printRecBtn  = new ButtonType("🖨 Print Receipt",  ButtonBar.ButtonData.LEFT);
        ButtonType pdfRecBtn    = new ButtonType("💾 PDF Receipt",    ButtonBar.ButtonData.LEFT);
        ButtonType printInvBtn  = new ButtonType("🖨 Print Invoice",  ButtonBar.ButtonData.LEFT);
        ButtonType pdfInvBtn    = new ButtonType("💾 PDF Invoice",    ButtonBar.ButtonData.LEFT);
        ButtonType newBtn       = new ButtonType("🔄 New Sale",        ButtonBar.ButtonData.OK_DONE);
        alert.getButtonTypes().setAll(printRecBtn, pdfRecBtn, printInvBtn, pdfInvBtn, newBtn);

        alert.showAndWait().ifPresent(btn -> {
            if (btn == printRecBtn) {
                new Thread(() -> Platform.runLater(() -> PrintDialog.printOrSaveReceipt(completed))).start();
            } else if (btn == pdfRecBtn) {
                new Thread(() -> {
                    String path = PrintService.saveReceiptAsPdf(completed, System.getProperty("user.home") + "/SmartPOS_PDFs");
                    PrintService.openWithSystemDefault(path);
                }).start();
            } else if (btn == printInvBtn) {
                new Thread(() -> Platform.runLater(() -> PrintDialog.printOrSaveInvoice(completed))).start();
            } else if (btn == pdfInvBtn) {
                new Thread(() -> {
                    String path = PrintService.saveInvoiceAsPdf(completed, System.getProperty("user.home") + "/SmartPOS_PDFs");
                    PrintService.openWithSystemDefault(path);
                }).start();
            }
        });
        newSale();
    }

    @FXML private void printReceipt() {
        if (cart.isEmpty()) { AppAlerts.warning("Cart is empty."); return; }
        Sale preview = buildSaleObject(parseTotal(), BigDecimal.ZERO);
        new Thread(() -> Platform.runLater(() -> PrintDialog.printOrSaveReceipt(preview))).start();
    }

    // ── SUSPEND / RESUME ──────────────────────────────────────────────────────────

    @FXML private void suspendSale() {
        if (cart.isEmpty()) { AppAlerts.info("Cart is empty."); return; }
        String key = "Sale #" + (suspendCounter++);
        suspendedSales.put(key, new ArrayList<>(cart));
        if (suspendedCombo != null) suspendedCombo.getItems().add(key);
        AppAlerts.info("Sale suspended as \"" + key + "\".");
        newSale();
    }

    @FXML private void resumeSale() {
        if (suspendedSales.isEmpty()) { AppAlerts.info("No suspended sales."); return; }
        String key = suspendedCombo != null ? suspendedCombo.getValue() : null;
        if (key == null && !suspendedSales.isEmpty()) key = suspendedSales.keySet().iterator().next();
        if (key != null) resumeNamedSale(key);
    }

    private void resumeNamedSale(String key) {
        List<CartItem> suspended = suspendedSales.remove(key);
        if (suspended == null) return;
        if (suspendedCombo != null) { suspendedCombo.getItems().remove(key); suspendedCombo.setValue(null); }
        if (!cart.isEmpty() && !AppAlerts.confirm("Resume", "Replace current cart with \"" + key + "\"?")) return;
        newSale();
        for (CartItem item : suspended) { cart.add(item); addCartRow(item); }
        recalcTotals(); updateEmptyState();
    }

    @FXML private void newSale() {
        cart.clear();
        if (cartItemsVBox    != null) cartItemsVBox.getChildren().clear();
        if (discountField    != null) discountField.setText("0");
        if (cashReceivedField!= null) cashReceivedField.setText("0.00");
        if (refField         != null) refField.clear();
        if (customerCombo    != null) customerCombo.getSelectionModel().selectFirst();
        if (chargeButton     != null) chargeButton.setDisable(false);
        recalcTotals(); selectCash(); updateEmptyState();
        Platform.runLater(() -> { if (barcodeField != null) barcodeField.requestFocus(); });
    }

    // ── BUILD SALE OBJECT ─────────────────────────────────────────────────────────

    private Sale buildSaleObject(BigDecimal total, BigDecimal paid) {
        SessionManager sess = SessionManager.getInstance();
        Customer cust = customerCombo != null ? customerCombo.getValue() : null;

        BigDecimal discPct = BigDecimal.ZERO;
        try { if (discountField != null) discPct = new BigDecimal(discountField.getText().trim()); } catch (Exception ignored) {}

        BigDecimal grossSub   = cart.stream().map(ci -> ci.getUnitPrice().multiply(ci.getQuantity())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal subtotal   = cart.stream().map(CartItem::getSubtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal discAmt    = grossSub.multiply(discPct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal taxAmt     = subtotal.multiply(BigDecimal.valueOf(AppConfig.getTaxRate())).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal profit     = cart.stream().map(CartItem::getProfit).reduce(BigDecimal.ZERO, BigDecimal::add);

        Sale sale = new Sale();
        sale.setCashierId(sess.getCurrentUser().getId());
        sale.setCashierName(sess.getCurrentUser().getFullName());
        sale.setWorkstationId(sess.getWorkstationId());
        if (cust != null) { sale.setCustomerId(cust.getId()); sale.setCustomerName(cust.getName()); }
        sale.setSubtotal(subtotal);
        sale.setDiscountAmount(discAmt);
        sale.setTaxAmount(taxAmt);
        sale.setTotalAmount(total);
        sale.setPaidAmount(paid);
        sale.setChangeAmount(paid.subtract(total).max(BigDecimal.ZERO));
        sale.setProfitAmount(profit.subtract(discAmt));

        List<SaleItem> items = new ArrayList<>();
        for (CartItem ci : cart) {
            SaleItem si = new SaleItem();
            si.setProductId(ci.getProduct().getId());
            si.setProductName(ci.getProductName());
            si.setBarcode(ci.getProduct().getBarcode());
            si.setUnit(ci.getUnit());
            si.setQuantity(ci.getQuantity());
            si.setUnitPrice(ci.getUnitPrice());
            si.setPurchasePrice(ci.getProduct().getPurchasePrice());
            si.setDiscountPct(ci.getDiscountPct());
            si.setDiscountAmount(ci.getDiscountAmount());
            si.setTaxRate(ci.getProduct().getTaxRate());
            si.setTaxAmount(ci.getTaxAmount());
            si.setSubtotal(ci.getSubtotal());
            si.setProfitAmount(ci.getProfit());
            items.add(si);
        }
        sale.setItems(items);

        Payment pmt = new Payment();
        pmt.setPaymentMethod(paymentMethod);
        pmt.setAmount(paid.compareTo(BigDecimal.ZERO) > 0 ? paid : total);
        pmt.setReferenceNo(refField != null ? refField.getText().trim() : "");
        sale.setPayments(List.of(pmt));
        return sale;
    }

    // ── HELPERS ───────────────────────────────────────────────────────────────────

    private BigDecimal parseTotal() {
        try {
            String t = totalLabel != null ? totalLabel.getText().replaceAll("[^0-9.]","") : "0";
            return new BigDecimal(t);
        } catch (Exception e) { return BigDecimal.ZERO; }
    }

    private void setVisible(javafx.scene.Node node, boolean v) {
        if (node != null) { node.setVisible(v); node.setManaged(v); }
    }

    private String fmt(BigDecimal v)  { return v != null ? String.format("%,.2f", v) : "0.00"; }
    private String fmt0(BigDecimal v) { return v != null ? String.format("%,.0f", v) : "0"; }
    private String nvl(String s)      { return s != null ? s : ""; }
}