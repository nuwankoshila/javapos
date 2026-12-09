package com.smartpos.products;

import com.smartpos.app.AppAlerts;
import com.smartpos.models.Models.Category;
import com.smartpos.models.Models.Product;
import com.smartpos.repositories.CategoryRepository;
import com.smartpos.repositories.ProductRepository;
import com.smartpos.security.SessionManager;
import com.smartpos.utilities.AppConfig;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.HBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;

public class ProductsController implements Initializable {

    @FXML private TextField  searchField;
    @FXML private ComboBox<Category> categoryFilter;
    @FXML private ComboBox<String>   stockFilter;
    @FXML private Label     countLabel, totalStatsLabel, lowStatsLabel, outStatsLabel, valueStatsLabel;

    @FXML private TableView<Product>              productTable;
    @FXML private TableColumn<Product, String>    colCode, colBarcode, colName, colCategory, colUnit;
    @FXML private TableColumn<Product, String>    colBuyPrice, colSellPrice, colStock, colMinStock, colStatus;
    @FXML private TableColumn<Product, Void>      colActions;

    private final ProductRepository  productRepo  = new ProductRepository();
    private final CategoryRepository categoryRepo = new CategoryRepository();

    private ObservableList<Product> allProducts    = FXCollections.observableArrayList();
    private ObservableList<Product> filteredProducts = FXCollections.observableArrayList();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setupTable();
        setupFilters();
        loadData();
    }

    private void setupTable() {
        String sym = AppConfig.getCurrencySymbol();
        colCode.setCellValueFactory(d -> new SimpleStringProperty(nvl(d.getValue().getCode())));
        colBarcode.setCellValueFactory(d -> new SimpleStringProperty(nvl(d.getValue().getBarcode())));
        colName.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getName()));
        colCategory.setCellValueFactory(d -> new SimpleStringProperty(nvl(d.getValue().getCategoryName())));
        colUnit.setCellValueFactory(d -> new SimpleStringProperty(nvl(d.getValue().getUnit())));
        colBuyPrice.setCellValueFactory(d -> new SimpleStringProperty(sym + " " + fmt(d.getValue().getPurchasePrice())));
        colSellPrice.setCellValueFactory(d -> new SimpleStringProperty(sym + " " + fmt(d.getValue().getSellingPrice())));
        colStock.setCellValueFactory(d -> new SimpleStringProperty(fmt0(d.getValue().getStockQuantity())));
        colMinStock.setCellValueFactory(d -> new SimpleStringProperty(fmt0(d.getValue().getMinStockLevel())));

        // Stock status badge
        colStatus.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setText(null); setStyle("");
                    return;
                }
                Product p = (Product) getTableRow().getItem();
                String status = p.getStockStatus();
                setText(status.replace("_", " "));
                setStyle(switch (status) {
                    case "OUT_OF_STOCK" -> "-fx-text-fill:#E74C3C; -fx-font-weight:bold;";
                    case "LOW_STOCK"    -> "-fx-text-fill:#E67E22; -fx-font-weight:bold;";
                    default             -> "-fx-text-fill:#27AE60; -fx-font-weight:bold;";
                });
            }
        });
        colStatus.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getStockStatus()));

        // Action buttons
        colActions.setCellFactory(col -> new TableCell<>() {
            final Button editBtn   = new Button("Edit");
            final Button adjustBtn = new Button("Adjust");
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                Product product = getTableRow().getItem();
                if (product == null) { setGraphic(null); return; }
                editBtn.setStyle("-fx-font-size:11px; -fx-background-color:#EBF5FB; -fx-background-radius:5; -fx-cursor:hand; -fx-padding:4 8;");
                adjustBtn.setStyle("-fx-font-size:11px; -fx-background-color:#FEF9E7; -fx-background-radius:5; -fx-cursor:hand; -fx-padding:4 8;");
                editBtn.setOnAction(e -> editProduct(product));
                adjustBtn.setOnAction(e -> adjustStock(product));
                HBox box = new HBox(6, editBtn, adjustBtn);
                setGraphic(box);
            }
        });

        productTable.setItems(filteredProducts);
        productTable.setRowFactory(tv -> {
            TableRow<Product> row = new TableRow<>();
            row.itemProperty().addListener((obs, old, product) -> {
                row.getStyleClass().removeAll("low-stock-row", "out-stock-row");
                if (product != null) {
                    if ("OUT_OF_STOCK".equals(product.getStockStatus())) row.getStyleClass().add("out-stock-row");
                    else if ("LOW_STOCK".equals(product.getStockStatus())) row.getStyleClass().add("low-stock-row");
                }
            });
            return row;
        });
    }

    private void setupFilters() {
        stockFilter.setItems(FXCollections.observableArrayList(
            "All Stock", "In Stock", "Low Stock", "Out of Stock"
        ));
        stockFilter.getSelectionModel().selectFirst();
    }

    private void loadData() {
        Task<Void> task = new Task<>() {
            @Override protected Void call() {
                List<Product> products = productRepo.findAll(false);
                List<Category> cats    = categoryRepo.findAll();
                int low  = productRepo.countLowStock();
                int out  = productRepo.countOutOfStock();
                int total= productRepo.countAll();
                java.math.BigDecimal val = productRepo.totalStockValue();

                javafx.application.Platform.runLater(() -> {
                    allProducts.setAll(products);
                    applyFilters();
                    totalStatsLabel.setText(String.valueOf(total));
                    lowStatsLabel.setText(String.valueOf(low));
                    outStatsLabel.setText(String.valueOf(out));
                    valueStatsLabel.setText(AppConfig.getCurrencySymbol() + " " + fmt(val));

                    Category allCat = new Category(0, "All Categories");
                    categoryFilter.getItems().clear();
                    categoryFilter.getItems().add(allCat);
                    categoryFilter.getItems().addAll(cats);
                    categoryFilter.getSelectionModel().selectFirst();
                });
                return null;
            }
        };
        Thread t = new Thread(task); t.setDaemon(true); t.start();
    }

    @FXML private void onSearch()         { applyFilters(); }
    @FXML private void onCategoryFilter() { applyFilters(); }
    @FXML private void onStockFilter()    { applyFilters(); }

    private void applyFilters() {
        String query = searchField.getText().trim().toLowerCase();
        Category selCat = categoryFilter.getValue();
        String stockSel = stockFilter.getValue();

        filteredProducts.setAll(allProducts.stream()
            .filter(p -> query.isEmpty() ||
                p.getName().toLowerCase().contains(query) ||
                (p.getCode() != null && p.getCode().toLowerCase().contains(query)) ||
                (p.getBarcode() != null && p.getBarcode().contains(query)))
            .filter(p -> selCat == null || selCat.getId() == 0 || p.getCategoryId() == selCat.getId())
            .filter(p -> {
                if (stockSel == null || "All Stock".equals(stockSel)) return true;
                return switch (stockSel) {
                    case "In Stock"    -> "IN_STOCK".equals(p.getStockStatus());
                    case "Low Stock"   -> "LOW_STOCK".equals(p.getStockStatus());
                    case "Out of Stock"-> "OUT_OF_STOCK".equals(p.getStockStatus());
                    default -> true;
                };
            })
            .toList()
        );
        countLabel.setText(filteredProducts.size() + " products");
    }

    @FXML private void addProduct() {
        openProductForm(null);
    }

    private void editProduct(Product product) {
        openProductForm(product);
    }

    private void openProductForm(Product product) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/smartpos/fxml/ProductForm.fxml"));
            Stage stage = new Stage();
            stage.initModality(Modality.APPLICATION_MODAL);
            stage.setTitle(product == null ? "Add New Product" : "Edit Product");
            stage.setScene(new Scene(loader.load(), 700, 580));

            ProductFormController ctrl = loader.getController();
            ctrl.setProduct(product);
            ctrl.setOnSaved(() -> loadData());

            stage.showAndWait();
        } catch (Exception e) {
            AppAlerts.error("Could not open product form: " + e.getMessage());
        }
    }

    private void adjustStock(Product product) {
        TextInputDialog dialog = new TextInputDialog("0");
        dialog.setTitle("Adjust Stock");
        dialog.setHeaderText("Adjust stock for: " + product.getName());
        dialog.setContentText("Quantity change (positive=add, negative=remove):");
        dialog.showAndWait().ifPresent(val -> {
            try {
                java.math.BigDecimal qty = new java.math.BigDecimal(val.trim());
                var user = SessionManager.getInstance().getCurrentUser();
                productRepo.adjustStock(product.getId(), qty, user != null ? user.getId() : null);
                AppAlerts.info("Stock adjusted by " + qty + " for " + product.getName());
                loadData();
            } catch (NumberFormatException e) {
                AppAlerts.error("Invalid quantity: " + val);
            } catch (Exception e) {
                AppAlerts.error("Could not adjust stock: " + e.getMessage());
            }
        });
    }

    @FXML private void importCSV()      { AppAlerts.info("CSV import – coming soon"); }
    @FXML private void exportProducts() { AppAlerts.info("Export – coming soon"); }

    private String nvl(String s) { return s != null ? s : ""; }
    private String fmt(java.math.BigDecimal v) { return v != null ? String.format("%,.2f", v) : "0.00"; }
    private String fmt0(java.math.BigDecimal v) { return v != null ? String.format("%,.0f", v) : "0"; }
}
