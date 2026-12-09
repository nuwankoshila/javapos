package com.smartpos.models;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * All domain model classes.
 * Using simple POJOs with getters/setters for JavaFX PropertyValueFactory compatibility.
 */
public final class Models {
    private Models() {}

    // ── User ──────────────────────────────────────────────────────────────────

    public static class User {
        private UUID   id;
        private String username;
        private String passwordHash;
        private String fullName;
        private String email;
        private String phone;
        private int    roleId;
        private String roleName;
        private boolean active = true;
        private String pin;
        private LocalDateTime lastLogin;
        private LocalDateTime createdAt;

        public User() {}

        public UUID   getId()           { return id; }
        public void   setId(UUID id)    { this.id = id; }
        public String getUsername()     { return username; }
        public void   setUsername(String u) { this.username = u; }
        public String getPasswordHash() { return passwordHash; }
        public void   setPasswordHash(String h) { this.passwordHash = h; }
        public String getFullName()     { return fullName; }
        public void   setFullName(String n) { this.fullName = n; }
        public String getEmail()        { return email; }
        public void   setEmail(String e){ this.email = e; }
        public String getPhone()        { return phone; }
        public void   setPhone(String p){ this.phone = p; }
        public int    getRoleId()       { return roleId; }
        public void   setRoleId(int r)  { this.roleId = r; }
        public String getRoleName()     { return roleName; }
        public void   setRoleName(String r) { this.roleName = r; }
        public boolean isActive()       { return active; }
        public void   setActive(boolean a) { this.active = a; }
        public String getPin()          { return pin; }
        public void   setPin(String p)  { this.pin = p; }
        public LocalDateTime getLastLogin()  { return lastLogin; }
        public void setLastLogin(LocalDateTime l) { this.lastLogin = l; }
        public LocalDateTime getCreatedAt()  { return createdAt; }
        public void setCreatedAt(LocalDateTime c) { this.createdAt = c; }

        public boolean isAdmin()   { return roleId == 1; }
        public boolean isManager() { return roleId == 2; }
        public boolean isCashier() { return roleId == 3; }

        @Override public String toString() { return fullName + " (" + username + ")"; }
    }

    // ── Category ──────────────────────────────────────────────────────────────

    public static class Category {
        private int    id;
        private String name;
        private String description;
        private String color = "#3498DB";
        private String icon;
        private boolean active = true;
        private int    sortOrder;

        public Category() {}
        public Category(int id, String name) { this.id = id; this.name = name; }

        public int    getId()           { return id; }
        public void   setId(int id)     { this.id = id; }
        public String getName()         { return name; }
        public void   setName(String n) { this.name = n; }
        public String getDescription()  { return description; }
        public void   setDescription(String d) { this.description = d; }
        public String getColor()        { return color; }
        public void   setColor(String c){ this.color = c; }
        public String getIcon()         { return icon; }
        public void   setIcon(String i) { this.icon = i; }
        public boolean isActive()       { return active; }
        public void   setActive(boolean a) { this.active = a; }
        public int    getSortOrder()    { return sortOrder; }
        public void   setSortOrder(int s) { this.sortOrder = s; }

        @Override public String toString() { return name; }
    }

    // ── Product ───────────────────────────────────────────────────────────────

    public static class Product {
        private UUID       id;
        private String     name;
        private String     code;
        private String     barcode;
        private String     sku;
        private int        categoryId;
        private String     categoryName;
        private UUID       supplierId;
        private String     description;
        private String     unit = "pcs";
        private BigDecimal purchasePrice   = BigDecimal.ZERO;
        private BigDecimal sellingPrice    = BigDecimal.ZERO;
        private BigDecimal wholesalePrice;
        private BigDecimal taxRate         = BigDecimal.ZERO;
        private BigDecimal stockQuantity   = BigDecimal.ZERO;
        private BigDecimal minStockLevel   = BigDecimal.ZERO;
        private BigDecimal maxStockLevel   = BigDecimal.ZERO;
        private String     imagePath;
        private LocalDate  expiryDate;
        private boolean    active          = true;
        private boolean    trackStock      = true;
        private boolean    allowNegativeStock = false;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;

        public Product() {}

        public UUID   getId()               { return id; }
        public void   setId(UUID id)        { this.id = id; }
        public String getName()             { return name; }
        public void   setName(String n)     { this.name = n; }
        public String getCode()             { return code; }
        public void   setCode(String c)     { this.code = c; }
        public String getBarcode()          { return barcode; }
        public void   setBarcode(String b)  { this.barcode = b; }
        public String getSku()              { return sku; }
        public void   setSku(String s)      { this.sku = s; }
        public int    getCategoryId()       { return categoryId; }
        public void   setCategoryId(int c)  { this.categoryId = c; }
        public String getCategoryName()     { return categoryName; }
        public void   setCategoryName(String c) { this.categoryName = c; }
        public UUID   getSupplierId()       { return supplierId; }
        public void   setSupplierId(UUID s) { this.supplierId = s; }
        public String getDescription()      { return description; }
        public void   setDescription(String d) { this.description = d; }
        public String getUnit()             { return unit; }
        public void   setUnit(String u)     { this.unit = u; }
        public BigDecimal getPurchasePrice()   { return purchasePrice; }
        public void   setPurchasePrice(BigDecimal p) { this.purchasePrice = p; }
        public BigDecimal getSellingPrice()    { return sellingPrice; }
        public void   setSellingPrice(BigDecimal s) { this.sellingPrice = s; }
        public BigDecimal getWholesalePrice()  { return wholesalePrice; }
        public void   setWholesalePrice(BigDecimal w) { this.wholesalePrice = w; }
        public BigDecimal getTaxRate()         { return taxRate; }
        public void   setTaxRate(BigDecimal t) { this.taxRate = t; }
        public BigDecimal getStockQuantity()   { return stockQuantity; }
        public void   setStockQuantity(BigDecimal s) { this.stockQuantity = s; }
        public BigDecimal getMinStockLevel()   { return minStockLevel; }
        public void   setMinStockLevel(BigDecimal m) { this.minStockLevel = m; }
        public BigDecimal getMaxStockLevel()   { return maxStockLevel; }
        public void   setMaxStockLevel(BigDecimal m) { this.maxStockLevel = m; }
        public String getImagePath()           { return imagePath; }
        public void   setImagePath(String i)   { this.imagePath = i; }
        public LocalDate getExpiryDate()       { return expiryDate; }
        public void   setExpiryDate(LocalDate e) { this.expiryDate = e; }
        public boolean isActive()              { return active; }
        public void   setActive(boolean a)     { this.active = a; }
        public boolean isTrackStock()          { return trackStock; }
        public void   setTrackStock(boolean t) { this.trackStock = t; }
        public boolean isAllowNegativeStock()  { return allowNegativeStock; }
        public void   setAllowNegativeStock(boolean a) { this.allowNegativeStock = a; }
        public LocalDateTime getCreatedAt()    { return createdAt; }
        public void setCreatedAt(LocalDateTime c) { this.createdAt = c; }
        public LocalDateTime getUpdatedAt()    { return updatedAt; }
        public void setUpdatedAt(LocalDateTime u) { this.updatedAt = u; }

        public String getStockStatus() {
            if (stockQuantity.compareTo(BigDecimal.ZERO) <= 0) return "OUT_OF_STOCK";
            if (stockQuantity.compareTo(minStockLevel) <= 0)   return "LOW_STOCK";
            return "IN_STOCK";
        }

        public BigDecimal getStockValue() {
            return purchasePrice.multiply(stockQuantity);
        }

        @Override public String toString() { return name; }
    }

    // ── CartItem (POS) ────────────────────────────────────────────────────────

    public static class CartItem {
        private Product    product;
        private BigDecimal quantity;
        private BigDecimal unitPrice;
        private BigDecimal discountPct    = BigDecimal.ZERO;
        private BigDecimal discountAmount = BigDecimal.ZERO;

        public CartItem(Product product, BigDecimal quantity) {
            this.product   = product;
            this.quantity  = quantity;
            this.unitPrice = product.getSellingPrice();
        }

        public Product    getProduct()       { return product; }
        public BigDecimal getQuantity()      { return quantity; }
        public void       setQuantity(BigDecimal q) { this.quantity = q; }
        public BigDecimal getUnitPrice()     { return unitPrice; }
        public void       setUnitPrice(BigDecimal p) { this.unitPrice = p; }
        public BigDecimal getDiscountPct()   { return discountPct; }
        public void       setDiscountPct(BigDecimal d) { this.discountPct = d; recalc(); }
        public BigDecimal getDiscountAmount(){ return discountAmount; }

        public BigDecimal getSubtotal() {
            BigDecimal gross = unitPrice.multiply(quantity);
            return gross.subtract(discountAmount);
        }

        public BigDecimal getTaxAmount() {
            BigDecimal rate = product.getTaxRate();
            if (rate.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO;
            return getSubtotal().multiply(rate).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
        }

        public BigDecimal getProfit() {
            BigDecimal cost = product.getPurchasePrice().multiply(quantity);
            return getSubtotal().subtract(cost);
        }

        private void recalc() {
            discountAmount = BigDecimal.ZERO;
            if (discountPct.compareTo(BigDecimal.ZERO) > 0) {
                discountAmount = unitPrice.multiply(quantity)
                    .multiply(discountPct)
                    .divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
            }
        }

        // For TableView columns
        public String getProductName()  { return product.getName(); }
        public String getProductCode()  { return product.getCode(); }
        public String getUnit()         { return product.getUnit(); }
    }

    // ── Sale ──────────────────────────────────────────────────────────────────

    public static class Sale {
        private UUID          id;
        private String        saleNo;
        private String        terminalId;
        private UUID          workstationId;
        private UUID          cashierId;
        private String        cashierName;
        private UUID          customerId;
        private String        customerName;
        private LocalDate     saleDate;
        private LocalDateTime saleTime;
        private BigDecimal    subtotal        = BigDecimal.ZERO;
        private BigDecimal    taxAmount       = BigDecimal.ZERO;
        private BigDecimal    discountAmount  = BigDecimal.ZERO;
        private BigDecimal    totalAmount     = BigDecimal.ZERO;
        private BigDecimal    paidAmount      = BigDecimal.ZERO;
        private BigDecimal    changeAmount    = BigDecimal.ZERO;
        private BigDecimal    profitAmount    = BigDecimal.ZERO;
        private String        status          = "COMPLETED";
        private String        notes;
        private boolean       offlineSale     = false;
        private LocalDateTime createdAt;
        private LocalDateTime syncedAt;
        private List<SaleItem> items          = new ArrayList<>();
        private List<Payment>  payments       = new ArrayList<>();

        public UUID   getId()               { return id; }
        public void   setId(UUID id)        { this.id = id; }
        public String getSaleNo()           { return saleNo; }
        public void   setSaleNo(String n)   { this.saleNo = n; }
        public String getTerminalId()       { return terminalId; }
        public void   setTerminalId(String t) { this.terminalId = t; }
        public UUID   getWorkstationId()    { return workstationId; }
        public void   setWorkstationId(UUID w) { this.workstationId = w; }
        public UUID   getCashierId()        { return cashierId; }
        public void   setCashierId(UUID c)  { this.cashierId = c; }
        public String getCashierName()      { return cashierName; }
        public void   setCashierName(String c) { this.cashierName = c; }
        public UUID   getCustomerId()       { return customerId; }
        public void   setCustomerId(UUID c) { this.customerId = c; }
        public String getCustomerName()     { return customerName; }
        public void   setCustomerName(String c) { this.customerName = c; }
        public LocalDate getSaleDate()      { return saleDate; }
        public void   setSaleDate(LocalDate d) { this.saleDate = d; }
        public LocalDateTime getSaleTime()  { return saleTime; }
        public void   setSaleTime(LocalDateTime t) { this.saleTime = t; }
        public BigDecimal getSubtotal()     { return subtotal; }
        public void   setSubtotal(BigDecimal s) { this.subtotal = s; }
        public BigDecimal getTaxAmount()    { return taxAmount; }
        public void   setTaxAmount(BigDecimal t) { this.taxAmount = t; }
        public BigDecimal getDiscountAmount() { return discountAmount; }
        public void   setDiscountAmount(BigDecimal d) { this.discountAmount = d; }
        public BigDecimal getTotalAmount()  { return totalAmount; }
        public void   setTotalAmount(BigDecimal t) { this.totalAmount = t; }
        public BigDecimal getPaidAmount()   { return paidAmount; }
        public void   setPaidAmount(BigDecimal p) { this.paidAmount = p; }
        public BigDecimal getChangeAmount() { return changeAmount; }
        public void   setChangeAmount(BigDecimal c) { this.changeAmount = c; }
        public BigDecimal getProfitAmount() { return profitAmount; }
        public void   setProfitAmount(BigDecimal p) { this.profitAmount = p; }
        public String getStatus()           { return status; }
        public void   setStatus(String s)   { this.status = s; }
        public String getNotes()            { return notes; }
        public void   setNotes(String n)    { this.notes = n; }
        public boolean isOfflineSale()      { return offlineSale; }
        public void   setOfflineSale(boolean o) { this.offlineSale = o; }
        public LocalDateTime getCreatedAt() { return createdAt; }
        public void setCreatedAt(LocalDateTime c) { this.createdAt = c; }
        public LocalDateTime getSyncedAt()  { return syncedAt; }
        public void setSyncedAt(LocalDateTime s)  { this.syncedAt = s; }
        public List<SaleItem> getItems()    { return items; }
        public void setItems(List<SaleItem> i) { this.items = i; }
        public List<Payment> getPayments()  { return payments; }
        public void setPayments(List<Payment> p) { this.payments = p; }
    }

    // ── SaleItem ──────────────────────────────────────────────────────────────

    public static class SaleItem {
        private UUID       id;
        private UUID       saleId;
        private UUID       productId;
        private String     productName;
        private String     barcode;
        private String     unit;
        private BigDecimal quantity;
        private BigDecimal unitPrice;
        private BigDecimal purchasePrice  = BigDecimal.ZERO;
        private BigDecimal discountPct    = BigDecimal.ZERO;
        private BigDecimal discountAmount = BigDecimal.ZERO;
        private BigDecimal taxRate        = BigDecimal.ZERO;
        private BigDecimal taxAmount      = BigDecimal.ZERO;
        private BigDecimal subtotal;
        private BigDecimal profitAmount   = BigDecimal.ZERO;

        public UUID   getId()               { return id; }
        public void   setId(UUID id)        { this.id = id; }
        public UUID   getSaleId()           { return saleId; }
        public void   setSaleId(UUID s)     { this.saleId = s; }
        public UUID   getProductId()        { return productId; }
        public void   setProductId(UUID p)  { this.productId = p; }
        public String getProductName()      { return productName; }
        public void   setProductName(String n) { this.productName = n; }
        public String getBarcode()          { return barcode; }
        public void   setBarcode(String b)  { this.barcode = b; }
        public String getUnit()             { return unit; }
        public void   setUnit(String u)     { this.unit = u; }
        public BigDecimal getQuantity()     { return quantity; }
        public void   setQuantity(BigDecimal q) { this.quantity = q; }
        public BigDecimal getUnitPrice()    { return unitPrice; }
        public void   setUnitPrice(BigDecimal p) { this.unitPrice = p; }
        public BigDecimal getPurchasePrice(){ return purchasePrice; }
        public void   setPurchasePrice(BigDecimal p) { this.purchasePrice = p; }
        public BigDecimal getDiscountPct()  { return discountPct; }
        public void   setDiscountPct(BigDecimal d) { this.discountPct = d; }
        public BigDecimal getDiscountAmount(){ return discountAmount; }
        public void   setDiscountAmount(BigDecimal d) { this.discountAmount = d; }
        public BigDecimal getTaxRate()      { return taxRate; }
        public void   setTaxRate(BigDecimal t) { this.taxRate = t; }
        public BigDecimal getTaxAmount()    { return taxAmount; }
        public void   setTaxAmount(BigDecimal t) { this.taxAmount = t; }
        public BigDecimal getSubtotal()     { return subtotal; }
        public void   setSubtotal(BigDecimal s) { this.subtotal = s; }
        public BigDecimal getProfitAmount() { return profitAmount; }
        public void   setProfitAmount(BigDecimal p) { this.profitAmount = p; }
    }

    // ── Payment ───────────────────────────────────────────────────────────────

    public static class Payment {
        private UUID       id;
        private UUID       saleId;
        private String     paymentMethod;
        private BigDecimal amount;
        private String     referenceNo;
        private String     notes;
        private LocalDateTime createdAt;

        public UUID   getId()               { return id; }
        public void   setId(UUID id)        { this.id = id; }
        public UUID   getSaleId()           { return saleId; }
        public void   setSaleId(UUID s)     { this.saleId = s; }
        public String getPaymentMethod()    { return paymentMethod; }
        public void   setPaymentMethod(String m) { this.paymentMethod = m; }
        public BigDecimal getAmount()       { return amount; }
        public void   setAmount(BigDecimal a) { this.amount = a; }
        public String getReferenceNo()      { return referenceNo; }
        public void   setReferenceNo(String r) { this.referenceNo = r; }
        public String getNotes()            { return notes; }
        public void   setNotes(String n)    { this.notes = n; }
        public LocalDateTime getCreatedAt() { return createdAt; }
        public void setCreatedAt(LocalDateTime c) { this.createdAt = c; }
    }

    // ── Customer ──────────────────────────────────────────────────────────────

    public static class Customer {
        private UUID       id;
        private String     name;
        private String     email;
        private String     phone;
        private String     address;
        private String     city;
        private int        loyaltyPoints;
        private BigDecimal creditLimit = BigDecimal.ZERO;
        private BigDecimal outstandingBalance = BigDecimal.ZERO;
        private boolean    active = true;
        private String     notes;
        private LocalDateTime createdAt;

        public UUID   getId()               { return id; }
        public void   setId(UUID id)        { this.id = id; }
        public String getName()             { return name; }
        public void   setName(String n)     { this.name = n; }
        public String getEmail()            { return email; }
        public void   setEmail(String e)    { this.email = e; }
        public String getPhone()            { return phone; }
        public void   setPhone(String p)    { this.phone = p; }
        public String getAddress()          { return address; }
        public void   setAddress(String a)  { this.address = a; }
        public String getCity()             { return city; }
        public void   setCity(String c)     { this.city = c; }
        public int    getLoyaltyPoints()    { return loyaltyPoints; }
        public void   setLoyaltyPoints(int l) { this.loyaltyPoints = l; }
        public BigDecimal getCreditLimit()  { return creditLimit; }
        public void   setCreditLimit(BigDecimal c) { this.creditLimit = c; }
        public BigDecimal getOutstandingBalance() { return outstandingBalance; }
        public void   setOutstandingBalance(BigDecimal o) { this.outstandingBalance = o; }
        public boolean isActive()           { return active; }
        public void   setActive(boolean a)  { this.active = a; }
        public String getNotes()            { return notes; }
        public void   setNotes(String n)    { this.notes = n; }
        public LocalDateTime getCreatedAt() { return createdAt; }
        public void setCreatedAt(LocalDateTime c) { this.createdAt = c; }

        @Override public String toString() { return name; }
    }

    // ── Supplier ──────────────────────────────────────────────────────────────

    public static class Supplier {
        private UUID       id;
        private String     name;
        private String     contactPerson;
        private String     email;
        private String     phone;
        private String     address;
        private String     city;
        private String     taxNumber;
        private BigDecimal creditLimit    = BigDecimal.ZERO;
        private int        paymentTerms   = 30;
        private boolean    active         = true;
        private String     notes;
        private LocalDateTime createdAt;

        public UUID   getId()               { return id; }
        public void   setId(UUID id)        { this.id = id; }
        public String getName()             { return name; }
        public void   setName(String n)     { this.name = n; }
        public String getContactPerson()    { return contactPerson; }
        public void   setContactPerson(String c) { this.contactPerson = c; }
        public String getEmail()            { return email; }
        public void   setEmail(String e)    { this.email = e; }
        public String getPhone()            { return phone; }
        public void   setPhone(String p)    { this.phone = p; }
        public String getAddress()          { return address; }
        public void   setAddress(String a)  { this.address = a; }
        public String getCity()             { return city; }
        public void   setCity(String c)     { this.city = c; }
        public String getTaxNumber()        { return taxNumber; }
        public void   setTaxNumber(String t) { this.taxNumber = t; }
        public BigDecimal getCreditLimit()  { return creditLimit; }
        public void   setCreditLimit(BigDecimal c) { this.creditLimit = c; }
        public int    getPaymentTerms()     { return paymentTerms; }
        public void   setPaymentTerms(int p) { this.paymentTerms = p; }
        public boolean isActive()           { return active; }
        public void   setActive(boolean a)  { this.active = a; }
        public String getNotes()            { return notes; }
        public void   setNotes(String n)    { this.notes = n; }
        public LocalDateTime getCreatedAt() { return createdAt; }
        public void setCreatedAt(LocalDateTime c) { this.createdAt = c; }

        @Override public String toString() { return name; }
    }

    // ── DashboardStats ────────────────────────────────────────────────────────

    public static class DashboardStats {
        public BigDecimal todaySales       = BigDecimal.ZERO;
        public BigDecimal todayProfit      = BigDecimal.ZERO;
        public int        todayTransactions = 0;
        public BigDecimal avgSaleValue     = BigDecimal.ZERO;
        public int        totalProducts    = 0;
        public int        lowStockProducts = 0;
        public int        outOfStockProducts = 0;
        public BigDecimal totalStockValue  = BigDecimal.ZERO;
        public BigDecimal todayExpenses    = BigDecimal.ZERO;
        public int        pendingSync      = 0;
        public LocalDateTime lastSync;
    }
}
