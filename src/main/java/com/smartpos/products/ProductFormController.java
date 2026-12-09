package com.smartpos.products;

import com.smartpos.app.AppAlerts;
import com.smartpos.models.Models.Category;
import com.smartpos.models.Models.Product;
import com.smartpos.repositories.CategoryRepository;
import com.smartpos.repositories.ProductRepository;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.Stage;

import java.math.BigDecimal;
import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;
import java.util.UUID; // FIX: Added missing UUID import (caused compile error "cannot find symbol: class UUID")

public class ProductFormController implements Initializable {

    @FXML private Label     formTitle;
    @FXML private TextField nameField, codeField, barcodeField;
    @FXML private ComboBox<Category> categoryCombo;
    @FXML private ComboBox<String>   unitCombo;
    @FXML private DatePicker expiryDate;
    @FXML private TextArea  descriptionField;
    @FXML private TextField purchasePriceField, sellingPriceField, taxRateField;
    @FXML private TextField openingStockField, minStockField, maxStockField;
    @FXML private CheckBox  trackStockCheck, allowNegativeCheck, activeCheck;
    @FXML private Label     errorLabel;

    private Product product;
    private Runnable onSaved;
    private final ProductRepository  productRepo  = new ProductRepository();
    private final CategoryRepository categoryRepo = new CategoryRepository();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        unitCombo.setItems(FXCollections.observableArrayList(
            "pcs", "kg", "g", "litre", "ml", "box", "pack", "dozen", "pair", "set", "unit"
        ));
        unitCombo.getSelectionModel().selectFirst();

        List<Category> cats = categoryRepo.findAll();
        Category allCat = new Category(0, "— No Category —");
        categoryCombo.getItems().add(allCat);
        categoryCombo.getItems().addAll(cats);
        categoryCombo.getSelectionModel().selectFirst();
    }

    public void setProduct(Product p) {
        this.product = p;
        if (p != null) {
            formTitle.setText("Edit Product");
            nameField.setText(p.getName());
            codeField.setText(nvl(p.getCode()));
            barcodeField.setText(nvl(p.getBarcode()));
            descriptionField.setText(nvl(p.getDescription()));
            purchasePriceField.setText(p.getPurchasePrice().toPlainString());
            sellingPriceField.setText(p.getSellingPrice().toPlainString());
            taxRateField.setText(p.getTaxRate().toPlainString());
            openingStockField.setText(p.getStockQuantity().toPlainString());
            minStockField.setText(p.getMinStockLevel().toPlainString());
            maxStockField.setText(p.getMaxStockLevel().toPlainString());
            trackStockCheck.setSelected(p.isTrackStock());
            allowNegativeCheck.setSelected(p.isAllowNegativeStock());
            activeCheck.setSelected(p.isActive());
            if (p.getUnit() != null) unitCombo.setValue(p.getUnit());
            if (p.getExpiryDate() != null) expiryDate.setValue(p.getExpiryDate());

            // Set category
            categoryCombo.getItems().stream()
                .filter(c -> c.getId() == p.getCategoryId())
                .findFirst()
                .ifPresent(categoryCombo::setValue);
        }
    }

    public void setOnSaved(Runnable callback) { this.onSaved = callback; }

    @FXML private void onSave() {
        errorLabel.setText("");
        String name = nameField.getText().trim();
        if (name.isEmpty()) { errorLabel.setText("Product name is required."); return; }

        BigDecimal buyPrice, sellPrice, taxRate;
        try { buyPrice  = new BigDecimal(purchasePriceField.getText().trim()); } catch (Exception e) { errorLabel.setText("Invalid purchase price."); return; }
        try { sellPrice = new BigDecimal(sellingPriceField.getText().trim());  } catch (Exception e) { errorLabel.setText("Invalid selling price."); return; }
        try { taxRate   = new BigDecimal(taxRateField.getText().trim());        } catch (Exception e) { taxRate = BigDecimal.ZERO; }

        BigDecimal openQty, minQty, maxQty;
        try { openQty = new BigDecimal(openingStockField.getText().trim()); } catch (Exception e) { openQty = BigDecimal.ZERO; }
        try { minQty  = new BigDecimal(minStockField.getText().trim());     } catch (Exception e) { minQty  = BigDecimal.ZERO; }
        try { maxQty  = new BigDecimal(maxStockField.getText().trim());     } catch (Exception e) { maxQty  = BigDecimal.ZERO; }

        Product p = product != null ? product : new Product();
        p.setName(name);
        p.setCode(codeField.getText().trim());
        p.setBarcode(barcodeField.getText().trim());
        p.setDescription(descriptionField.getText().trim());
        p.setPurchasePrice(buyPrice);
        p.setSellingPrice(sellPrice);
        p.setTaxRate(taxRate);
        p.setStockQuantity(openQty);
        p.setMinStockLevel(minQty);
        p.setMaxStockLevel(maxQty);
        p.setUnit(unitCombo.getValue());
        p.setExpiryDate(expiryDate.getValue());
        p.setTrackStock(trackStockCheck.isSelected());
        p.setAllowNegativeStock(allowNegativeCheck.isSelected());
        p.setActive(activeCheck.isSelected());
        Category selCat = categoryCombo.getValue();
        if (selCat != null && selCat.getId() > 0) p.setCategoryId(selCat.getId());

        try {
            UUID savedId = productRepo.save(p);
            // Auto-assign barcode if none provided
            String barcode = barcodeField.getText().trim();
            com.smartpos.utilities.BarcodeService.ensureBarcode(
                savedId != null ? savedId : p.getId(), barcode.isEmpty() ? null : barcode
            );
            if (onSaved != null) onSaved.run();
            ((Stage) nameField.getScene().getWindow()).close();
        } catch (Exception e) {
            errorLabel.setText("Save failed: " + e.getMessage());
        }
    }

    @FXML private void onCancel() {
        ((Stage) nameField.getScene().getWindow()).close();
    }

    private String nvl(String s) { return s != null ? s : ""; }
}
