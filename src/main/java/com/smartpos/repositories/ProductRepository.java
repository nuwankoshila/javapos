package com.smartpos.repositories;

import com.smartpos.database.DatabaseManager;
import com.smartpos.models.Models.Product;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Data access layer for products.
 * Automatically uses PostgreSQL or SQLite based on availability.
 */
public class ProductRepository {

    private static final Logger log = LoggerFactory.getLogger(ProductRepository.class);

    // ── Queries ────────────────────────────────────────────────────────────────

    private static final String BASE_SELECT = """
        SELECT p.id, p.name, p.code, p.barcode, p.sku,
               p.category_id, c.name AS category_name,
               p.supplier_id, p.description, p.unit,
               p.purchase_price, p.selling_price, p.wholesale_price,
               p.tax_rate, p.stock_quantity, p.min_stock_level, p.max_stock_level,
               p.image_path, p.expiry_date, p.is_active, p.track_stock,
               p.allow_negative_stock, p.created_at, p.updated_at
        FROM products p
        LEFT JOIN categories c ON p.category_id = c.id
        """;

    // ── Find methods ───────────────────────────────────────────────────────────

    public List<Product> findAll(boolean activeOnly) {
        List<Product> list = new ArrayList<>();
        String sql = BASE_SELECT + (activeOnly ? " WHERE p.is_active = TRUE" : "") + " ORDER BY p.name";
        try (Connection c = getConn(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(map(rs));
        } catch (Exception e) { log.error("findAll failed", e); }
        return list;
    }

    public List<Product> findByCategory(int categoryId) {
        List<Product> list = new ArrayList<>();
        String sql = BASE_SELECT + " WHERE p.category_id = ? AND p.is_active = TRUE ORDER BY p.name";
        try (Connection c = getConn(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, categoryId);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) list.add(map(rs)); }
        } catch (Exception e) { log.error("findByCategory failed", e); }
        return list;
    }

    public List<Product> search(String query) {
        List<Product> list = new ArrayList<>();
        String sql = BASE_SELECT + """
            WHERE p.is_active = TRUE AND (
                LOWER(p.name) LIKE LOWER(?)
                OR LOWER(p.code) LIKE LOWER(?)
                OR p.barcode LIKE ?
            )
            ORDER BY p.name LIMIT 50
            """;
        String like = "%" + query + "%";
        try (Connection c = getConn(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, like);
            ps.setString(2, like);
            ps.setString(3, like);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) list.add(map(rs)); }
        } catch (Exception e) { log.error("search failed", e); }
        return list;
    }

    public Optional<Product> findByBarcode(String barcode) {
        String sql = BASE_SELECT + " WHERE p.barcode = ? AND p.is_active = TRUE";
        try (Connection c = getConn(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, barcode);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return Optional.of(map(rs));
            }
        } catch (Exception e) { log.error("findByBarcode failed", e); }
        return Optional.empty();
    }

    public Optional<Product> findById(UUID id) {
        String sql = BASE_SELECT + " WHERE p.id = ?";
        try (Connection c = getConn(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return Optional.of(map(rs));
            }
        } catch (Exception e) { log.error("findById failed", e); }
        return Optional.empty();
    }

    public List<Product> findLowStock() {
        List<Product> list = new ArrayList<>();
        String sql = BASE_SELECT + """
            WHERE p.is_active = TRUE AND p.track_stock = TRUE
            AND p.stock_quantity > 0 AND p.stock_quantity <= p.min_stock_level
            ORDER BY p.stock_quantity ASC
            """;
        try (Connection c = getConn(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(map(rs));
        } catch (Exception e) { log.error("findLowStock failed", e); }
        return list;
    }

    public List<Product> findOutOfStock() {
        List<Product> list = new ArrayList<>();
        String sql = BASE_SELECT + " WHERE p.is_active = TRUE AND p.track_stock = TRUE AND p.stock_quantity <= 0 ORDER BY p.name";
        try (Connection c = getConn(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(map(rs));
        } catch (Exception e) { log.error("findOutOfStock failed", e); }
        return list;
    }

    // ── CRUD ───────────────────────────────────────────────────────────────────

    public UUID save(Product p) throws Exception {
        if (p.getId() == null) return insert(p);
        update(p);
        return p.getId();
    }

    private UUID insert(Product p) throws Exception {
        String sql = """
            INSERT INTO products
            (name, code, barcode, sku, category_id, supplier_id, description, unit,
             purchase_price, selling_price, wholesale_price, tax_rate,
             stock_quantity, min_stock_level, max_stock_level,
             image_path, expiry_date, is_active, track_stock, allow_negative_stock)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            RETURNING id
            """;
        try (Connection c = DatabaseManager.getPostgresConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            bindProduct(ps, p);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    UUID id = UUID.fromString(rs.getString(1));
                    p.setId(id);
                    return id;
                }
            }
        }
        throw new Exception("Insert failed – no ID returned");
    }

    private void update(Product p) throws Exception {
        String sql = """
            UPDATE products SET
                name=?, code=?, barcode=?, sku=?, category_id=?, supplier_id=?,
                description=?, unit=?, purchase_price=?, selling_price=?,
                wholesale_price=?, tax_rate=?, stock_quantity=?,
                min_stock_level=?, max_stock_level=?, image_path=?,
                expiry_date=?, is_active=?, track_stock=?, allow_negative_stock=?,
                updated_at=NOW()
            WHERE id=?
            """;
        try (Connection c = DatabaseManager.getPostgresConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            bindProduct(ps, p);
            ps.setObject(21, p.getId());
            ps.executeUpdate();
        }
    }

    /** Atomic stock deduction – uses SELECT FOR UPDATE to prevent overselling. */
    public boolean deductStock(Connection c, UUID productId, BigDecimal qty) throws SQLException {
        String lockSql = "SELECT stock_quantity, allow_negative_stock FROM products WHERE id = ? FOR UPDATE";
        try (PreparedStatement lock = c.prepareStatement(lockSql)) {
            lock.setObject(1, productId);
            try (ResultSet rs = lock.executeQuery()) {
                if (!rs.next()) return false;
                BigDecimal current = rs.getBigDecimal("stock_quantity");
                boolean allowNeg  = rs.getBoolean("allow_negative_stock");
                if (!allowNeg && current.compareTo(qty) < 0) return false;

                String updateSql = "UPDATE products SET stock_quantity = stock_quantity - ?, updated_at = NOW() WHERE id = ?";
                try (PreparedStatement upd = c.prepareStatement(updateSql)) {
                    upd.setBigDecimal(1, qty);
                    upd.setObject(2, productId);
                    upd.executeUpdate();
                }
                return true;
            }
        }
    }

    /** Atomic stock addition (purchase, return). */
    public void addStock(Connection c, UUID productId, BigDecimal qty) throws SQLException {
        String sql = "UPDATE products SET stock_quantity = stock_quantity + ?, updated_at = NOW() WHERE id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBigDecimal(1, qty);
            ps.setObject(2, productId);
            ps.executeUpdate();
        }
    }

    /** Applies a signed stock adjustment and records it as one transaction. */
    public BigDecimal adjustStock(UUID productId, BigDecimal quantityChange, UUID userId) throws SQLException {
        if (quantityChange == null || quantityChange.compareTo(BigDecimal.ZERO) == 0) {
            throw new IllegalArgumentException("Adjustment quantity must not be zero.");
        }

        try (Connection c = getConn()) {
            boolean postgres = c.getMetaData().getDatabaseProductName().equalsIgnoreCase("PostgreSQL");
            c.setAutoCommit(false);
            try {
                String selectSql = "SELECT stock_quantity, allow_negative_stock FROM products WHERE id = ?"
                    + (postgres ? " FOR UPDATE" : "");
                BigDecimal quantityBefore;
                boolean allowNegative;
                try (PreparedStatement ps = c.prepareStatement(selectSql)) {
                    setUuid(ps, 1, productId, postgres);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new SQLException("Product not found.");
                        quantityBefore = rs.getBigDecimal("stock_quantity");
                        allowNegative = rs.getBoolean("allow_negative_stock");
                    }
                }

                BigDecimal quantityAfter = quantityBefore.add(quantityChange);
                if (!allowNegative && quantityAfter.compareTo(BigDecimal.ZERO) < 0) {
                    throw new IllegalArgumentException("Stock cannot be reduced below zero.");
                }

                String updateSql = "UPDATE products SET stock_quantity = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?";
                try (PreparedStatement ps = c.prepareStatement(updateSql)) {
                    ps.setBigDecimal(1, quantityAfter);
                    setUuid(ps, 2, productId, postgres);
                    if (ps.executeUpdate() != 1) throw new SQLException("Product stock was not updated.");
                }

                String movementSql = """
                    INSERT INTO stock_movements
                        (id, product_id, movement_type, quantity_before, quantity_change,
                         quantity_after, created_at, created_by)
                    VALUES (?, ?, 'ADJUSTMENT', ?, ?, ?, CURRENT_TIMESTAMP, ?)
                    """;
                try (PreparedStatement ps = c.prepareStatement(movementSql)) {
                    setUuid(ps, 1, UUID.randomUUID(), postgres);
                    setUuid(ps, 2, productId, postgres);
                    ps.setBigDecimal(3, quantityBefore);
                    ps.setBigDecimal(4, quantityChange);
                    ps.setBigDecimal(5, quantityAfter);
                    if (userId == null) ps.setNull(6, postgres ? Types.OTHER : Types.VARCHAR);
                    else setUuid(ps, 6, userId, postgres);
                    ps.executeUpdate();
                }

                c.commit();
                return quantityAfter;
            } catch (SQLException | RuntimeException e) {
                try {
                    c.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        }
    }

    private void setUuid(PreparedStatement ps, int index, UUID value, boolean postgres) throws SQLException {
        if (postgres) ps.setObject(index, value);
        else ps.setString(index, value.toString());
    }

    // ── Stats ──────────────────────────────────────────────────────────────────

    public int countAll()          { return countWhere("1=1"); }
    public int countLowStock()     { return countWhere("track_stock=TRUE AND stock_quantity>0 AND stock_quantity<=min_stock_level"); }
    public int countOutOfStock()   { return countWhere("track_stock=TRUE AND stock_quantity<=0"); }

    public BigDecimal totalStockValue() {
        String sql = "SELECT COALESCE(SUM(purchase_price * stock_quantity),0) FROM products WHERE is_active=TRUE AND track_stock=TRUE";
        try (Connection c = getConn(); PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getBigDecimal(1);
        } catch (Exception e) { log.error("totalStockValue failed", e); }
        return BigDecimal.ZERO;
    }

    private int countWhere(String where) {
        String sql = "SELECT COUNT(*) FROM products WHERE is_active=TRUE AND " + where;
        try (Connection c = getConn(); PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getInt(1);
        } catch (Exception e) { log.error("countWhere failed", e); }
        return 0;
    }

    // ── Cache to SQLite ────────────────────────────────────────────────────────

    public void cacheProductsToSQLite(List<Product> products) {
        String sql = """
            INSERT OR REPLACE INTO products
            (id, name, code, barcode, category_id, unit, purchase_price,
             selling_price, tax_rate, stock_quantity, min_stock_level,
             is_active, track_stock, allow_negative_stock, updated_at)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """;
        try (Connection c = DatabaseManager.getSQLiteConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            for (Product p : products) {
                ps.setString(1, p.getId().toString());
                ps.setString(2, p.getName());
                ps.setString(3, p.getCode());
                ps.setString(4, p.getBarcode());
                ps.setInt(5, p.getCategoryId());
                ps.setString(6, p.getUnit());
                ps.setBigDecimal(7, p.getPurchasePrice());
                ps.setBigDecimal(8, p.getSellingPrice());
                ps.setBigDecimal(9, p.getTaxRate());
                ps.setBigDecimal(10, p.getStockQuantity());
                ps.setBigDecimal(11, p.getMinStockLevel());
                ps.setInt(12, p.isActive() ? 1 : 0);
                ps.setInt(13, p.isTrackStock() ? 1 : 0);
                ps.setInt(14, p.isAllowNegativeStock() ? 1 : 0);
                ps.setString(15, p.getUpdatedAt() != null ? p.getUpdatedAt().toString() : null);
                ps.addBatch();
            }
            ps.executeBatch();
            log.debug("Cached {} products to SQLite", products.size());
        } catch (Exception e) {
            log.error("Failed to cache products", e);
        }
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private Connection getConn() throws SQLException {
        return DatabaseManager.getConnection();
    }

    private void bindProduct(PreparedStatement ps, Product p) throws SQLException {
        ps.setString(1, p.getName());
        ps.setString(2, p.getCode());
        ps.setString(3, p.getBarcode());
        ps.setString(4, p.getSku());
        if (p.getCategoryId() > 0) ps.setInt(5, p.getCategoryId()); else ps.setNull(5, Types.INTEGER);
        if (p.getSupplierId() != null) ps.setObject(6, p.getSupplierId()); else ps.setNull(6, Types.OTHER);
        ps.setString(7, p.getDescription());
        ps.setString(8, p.getUnit());
        ps.setBigDecimal(9, p.getPurchasePrice());
        ps.setBigDecimal(10, p.getSellingPrice());
        ps.setBigDecimal(11, p.getWholesalePrice());
        ps.setBigDecimal(12, p.getTaxRate());
        ps.setBigDecimal(13, p.getStockQuantity());
        ps.setBigDecimal(14, p.getMinStockLevel());
        ps.setBigDecimal(15, p.getMaxStockLevel());
        ps.setString(16, p.getImagePath());
        if (p.getExpiryDate() != null) ps.setDate(17, Date.valueOf(p.getExpiryDate())); else ps.setNull(17, Types.DATE);
        ps.setBoolean(18, p.isActive());
        ps.setBoolean(19, p.isTrackStock());
        ps.setBoolean(20, p.isAllowNegativeStock());
    }

    private Product map(ResultSet rs) throws SQLException {
        Product p = new Product();
        p.setId(UUID.fromString(rs.getString("id")));
        p.setName(rs.getString("name"));
        p.setCode(rs.getString("code"));
        p.setBarcode(rs.getString("barcode"));
        p.setSku(rs.getString("sku"));
        p.setCategoryId(rs.getInt("category_id"));
        p.setCategoryName(rs.getString("category_name"));
        try { p.setSupplierId(rs.getString("supplier_id") != null ? UUID.fromString(rs.getString("supplier_id")) : null); } catch (Exception ignored) {}
        p.setDescription(rs.getString("description"));
        p.setUnit(rs.getString("unit"));
        p.setPurchasePrice(rs.getBigDecimal("purchase_price"));
        p.setSellingPrice(rs.getBigDecimal("selling_price"));
        p.setWholesalePrice(rs.getBigDecimal("wholesale_price"));
        p.setTaxRate(rs.getBigDecimal("tax_rate"));
        p.setStockQuantity(rs.getBigDecimal("stock_quantity"));
        p.setMinStockLevel(rs.getBigDecimal("min_stock_level"));
        p.setMaxStockLevel(rs.getBigDecimal("max_stock_level"));
        p.setImagePath(rs.getString("image_path"));
        try { Date ed = rs.getDate("expiry_date"); if (ed != null) p.setExpiryDate(ed.toLocalDate()); } catch (Exception ignored) {}
        p.setActive(rs.getBoolean("is_active"));
        p.setTrackStock(rs.getBoolean("track_stock"));
        p.setAllowNegativeStock(rs.getBoolean("allow_negative_stock"));
        try { Timestamp ca = rs.getTimestamp("created_at"); if (ca != null) p.setCreatedAt(ca.toLocalDateTime()); } catch (Exception ignored) {}
        try { Timestamp ua = rs.getTimestamp("updated_at"); if (ua != null) p.setUpdatedAt(ua.toLocalDateTime()); } catch (Exception ignored) {}
        return p;
    }
}
