package com.smartpos.inventory;

import com.smartpos.app.AppAlerts;
import com.smartpos.database.DatabaseManager;
import com.smartpos.models.Models.Product;
import com.smartpos.repositories.ProductRepository;
import com.smartpos.security.SessionManager;
import com.smartpos.utilities.AppConfig;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.HBox;

import java.math.BigDecimal;
import java.net.URL;
import java.sql.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

public class InventoryController implements Initializable {

    @FXML private TextField  searchField;
    @FXML private ComboBox<String> stockStatusFilter;
    @FXML private Label      totalProductsLabel, totalStockLabel, stockValueLabel, lowStockLabel, outStockLabel;
    @FXML private Label      selectedProductLabel;

    @FXML private TableView<Product>              inventoryTable;
    @FXML private TableColumn<Product, String>    colCode, colBarcode, colName, colCategory, colUnit,
                                                   colBuyPrice, colSellPrice, colStock, colMinStock,
                                                   colStockVal, colStatus;
    @FXML private TableColumn<Product, Void>      colActions;

    @FXML private TableView<MovementRow>          movementTable;
    @FXML private TableColumn<MovementRow, String> colMvType, colMvRef, colMvBefore, colMvChange,
                                                    colMvAfter, colMvDate, colMvUser, colMvNotes;

    private final ProductRepository productRepo = new ProductRepository();
    private ObservableList<Product>  allProducts    = FXCollections.observableArrayList();
    private ObservableList<Product>  filteredProducts = FXCollections.observableArrayList();

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setupInventoryTable();
        setupMovementTable();
        setupFilters();
        loadData();
    }

    private void setupInventoryTable() {
        String sym = AppConfig.getCurrencySymbol();
        colCode.setCellValueFactory(d     -> new SimpleStringProperty(nvl(d.getValue().getCode())));
        colBarcode.setCellValueFactory(d  -> new SimpleStringProperty(nvl(d.getValue().getBarcode())));
        colName.setCellValueFactory(d     -> new SimpleStringProperty(d.getValue().getName()));
        colCategory.setCellValueFactory(d -> new SimpleStringProperty(nvl(d.getValue().getCategoryName())));
        colUnit.setCellValueFactory(d     -> new SimpleStringProperty(nvl(d.getValue().getUnit())));
        colBuyPrice.setCellValueFactory(d -> new SimpleStringProperty(sym + " " + fmt(d.getValue().getPurchasePrice())));
        colSellPrice.setCellValueFactory(d-> new SimpleStringProperty(sym + " " + fmt(d.getValue().getSellingPrice())));
        colStock.setCellValueFactory(d    -> new SimpleStringProperty(fmt0(d.getValue().getStockQuantity())));
        colMinStock.setCellValueFactory(d -> new SimpleStringProperty(fmt0(d.getValue().getMinStockLevel())));
        colStockVal.setCellValueFactory(d -> new SimpleStringProperty(sym + " " + fmt(d.getValue().getStockValue())));

        colStatus.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String s, boolean empty) {
                super.updateItem(s, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) { setText(null); setStyle(""); return; }
                Product p = (Product) getTableRow().getItem();
                String st = p.getStockStatus();
                setText(st.replace("_", " "));
                setStyle(switch (st) {
                    case "OUT_OF_STOCK" -> "-fx-text-fill:#E74C3C;-fx-font-weight:bold;";
                    case "LOW_STOCK"    -> "-fx-text-fill:#E67E22;-fx-font-weight:bold;";
                    default             -> "-fx-text-fill:#27AE60;-fx-font-weight:bold;";
                });
            }
        });
        colStatus.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getStockStatus()));

        colActions.setCellFactory(col -> new TableCell<>() {
            final Button adjBtn  = new Button("Adjust");
            final Button histBtn = new Button("History");
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                Product p = getTableRow().getItem();
                if (p == null) { setGraphic(null); return; }
                adjBtn.setStyle("-fx-font-size:11px;-fx-background-color:#FEF9E7;-fx-background-radius:5;-fx-cursor:hand;-fx-padding:4 8;");
                histBtn.setStyle("-fx-font-size:11px;-fx-background-color:#EBF5FB;-fx-background-radius:5;-fx-cursor:hand;-fx-padding:4 8;");
                adjBtn.setOnAction(e  -> adjustStock(p));
                histBtn.setOnAction(e -> loadMovements(p));
                setGraphic(new HBox(6, adjBtn, histBtn));
            }
        });

        inventoryTable.setItems(filteredProducts);
        inventoryTable.getSelectionModel().selectedItemProperty().addListener((obs, old, p) -> {
            if (p != null) loadMovements(p);
        });

        inventoryTable.setRowFactory(tv -> {
            TableRow<Product> row = new TableRow<>();
            row.itemProperty().addListener((obs, old, p) -> {
                row.getStyleClass().removeAll("low-stock-row", "out-stock-row");
                if (p != null) {
                    if ("OUT_OF_STOCK".equals(p.getStockStatus())) row.getStyleClass().add("out-stock-row");
                    else if ("LOW_STOCK".equals(p.getStockStatus())) row.getStyleClass().add("low-stock-row");
                }
            });
            return row;
        });
    }

    private void setupMovementTable() {
        colMvType.setCellValueFactory(d   -> new SimpleStringProperty(nvl(d.getValue().movementType)));
        colMvRef.setCellValueFactory(d    -> new SimpleStringProperty(nvl(d.getValue().referenceNo)));
        colMvBefore.setCellValueFactory(d -> new SimpleStringProperty(fmt(d.getValue().qtyBefore)));
        colMvChange.setCellValueFactory(d -> {
            String s = fmt(d.getValue().qtyChange);
            return new SimpleStringProperty(d.getValue().qtyChange.compareTo(BigDecimal.ZERO) > 0 ? "+" + s : s);
        });
        colMvAfter.setCellValueFactory(d  -> new SimpleStringProperty(fmt(d.getValue().qtyAfter)));
        colMvDate.setCellValueFactory(d   -> new SimpleStringProperty(nvl(d.getValue().createdAt)));
        colMvUser.setCellValueFactory(d   -> new SimpleStringProperty(nvl(d.getValue().createdBy)));
        colMvNotes.setCellValueFactory(d  -> new SimpleStringProperty(nvl(d.getValue().notes)));

        colMvChange.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String s, boolean empty) {
                super.updateItem(s, empty);
                if (empty || s == null) { setText(null); setStyle(""); return; }
                setText(s);
                setStyle(s.startsWith("+") ? "-fx-text-fill:#27AE60;-fx-font-weight:bold;" : "-fx-text-fill:#E74C3C;-fx-font-weight:bold;");
            }
        });

        movementTable.setItems(FXCollections.observableArrayList());
    }

    private void setupFilters() {
        stockStatusFilter.setItems(FXCollections.observableArrayList(
            "All Stock", "In Stock", "Low Stock", "Out of Stock"
        ));
        stockStatusFilter.getSelectionModel().selectFirst();
    }

    private void loadData() {
        Task<Void> task = new Task<>() {
            @Override protected Void call() {
                List<Product> products = productRepo.findAll(true);
                int low  = productRepo.countLowStock();
                int out  = productRepo.countOutOfStock();
                int total= productRepo.countAll();
                BigDecimal val = productRepo.totalStockValue();
                BigDecimal totalQty = products.stream()
                    .map(Product::getStockQuantity)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

                javafx.application.Platform.runLater(() -> {
                    allProducts.setAll(products);
                    applyFilter();
                    totalProductsLabel.setText(String.valueOf(total));
                    totalStockLabel.setText(fmt0(totalQty));
                    stockValueLabel.setText(AppConfig.getCurrencySymbol() + " " + fmt(val));
                    lowStockLabel.setText(String.valueOf(low));
                    outStockLabel.setText(String.valueOf(out));
                });
                return null;
            }
        };
        new Thread(task).start();
    }

    @FXML private void onSearch()    { applyFilter(); }
    @FXML private void applyFilter() {
        String query = searchField.getText().trim().toLowerCase();
        String sel   = stockStatusFilter.getValue();

        filteredProducts.setAll(allProducts.stream()
            .filter(p -> query.isEmpty() ||
                p.getName().toLowerCase().contains(query) ||
                (p.getCode()    != null && p.getCode().toLowerCase().contains(query)) ||
                (p.getBarcode() != null && p.getBarcode().contains(query)))
            .filter(p -> {
                if (sel == null || "All Stock".equals(sel)) return true;
                return switch (sel) {
                    case "In Stock"    -> "IN_STOCK".equals(p.getStockStatus());
                    case "Low Stock"   -> "LOW_STOCK".equals(p.getStockStatus());
                    case "Out of Stock"-> "OUT_OF_STOCK".equals(p.getStockStatus());
                    default            -> true;
                };
            })
            .toList()
        );
    }

    private void loadMovements(Product product) {
        selectedProductLabel.setText("History: " + product.getName());
        Task<List<MovementRow>> task = new Task<>() {
            @Override protected List<MovementRow> call() {
                return queryMovements(product.getId());
            }
        };
        task.setOnSucceeded(e -> movementTable.setItems(FXCollections.observableArrayList(task.getValue())));
        new Thread(task).start();
    }

    private List<MovementRow> queryMovements(java.util.UUID productId) {
        List<MovementRow> list = new ArrayList<>();
        String sql = """
            SELECT sm.movement_type, sm.reference_no, sm.quantity_before, sm.quantity_change,
                   sm.quantity_after, sm.created_at, sm.notes,
                   u.full_name AS user_name
            FROM stock_movements sm
            LEFT JOIN users u ON sm.created_by = u.id
            WHERE sm.product_id = ?
            ORDER BY sm.created_at DESC LIMIT 100
            """;
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    MovementRow row = new MovementRow();
                    row.movementType = rs.getString("movement_type");
                    row.referenceNo  = rs.getString("reference_no");
                    row.qtyBefore    = rs.getBigDecimal("quantity_before");
                    row.qtyChange    = rs.getBigDecimal("quantity_change");
                    row.qtyAfter     = rs.getBigDecimal("quantity_after");
                    Timestamp ca = rs.getTimestamp("created_at");
                    row.createdAt    = ca != null ? ca.toLocalDateTime().format(DT_FMT) : "";
                    row.notes        = rs.getString("notes");
                    row.createdBy    = rs.getString("user_name");
                    list.add(row);
                }
            }
        } catch (Exception e) { /* ignore */ }
        return list;
    }

    @FXML private void newAdjustment() {
        if (!SessionManager.getInstance().canAdjustStock()) {
            AppAlerts.error("You do not have permission to adjust stock.");
            return;
        }
        AppAlerts.info("Stock Adjustment module – coming in next iteration.");
    }

    @FXML private void receiveStock() {
        AppAlerts.info("Stock Receiving – navigate to Purchases to create a purchase order.");
    }

    @FXML private void exportInventory() {
        AppAlerts.info("Export inventory – coming soon.");
    }

    private void adjustStock(Product p) {
        TextInputDialog d = new TextInputDialog("0");
        d.setTitle("Quick Adjust: " + p.getName());
        d.setHeaderText("Current stock: " + fmt0(p.getStockQuantity()) + " " + nvl(p.getUnit()));
        d.setContentText("Enter adjustment (+ to add, − to remove):");
        d.showAndWait().ifPresent(val -> {
            try {
                BigDecimal adj = new BigDecimal(val);
                var user = SessionManager.getInstance().getCurrentUser();
                productRepo.adjustStock(p.getId(), adj, user != null ? user.getId() : null);
                AppAlerts.info("Adjusted " + p.getName() + " by " + adj);
                loadData();
            } catch (NumberFormatException e) {
                AppAlerts.error("Invalid value.");
            } catch (Exception e) {
                AppAlerts.error("Could not adjust stock: " + e.getMessage());
            }
        });
    }

    private String nvl(String s)             { return s != null ? s : ""; }
    private String fmt(BigDecimal v)          { return v != null ? String.format("%,.2f", v) : "0.00"; }
    private String fmt0(BigDecimal v)         { return v != null ? String.format("%,.0f", v) : "0"; }

    public static class MovementRow {
        public String     movementType, referenceNo, createdAt, notes, createdBy;
        public BigDecimal qtyBefore, qtyChange, qtyAfter;
    }
}
