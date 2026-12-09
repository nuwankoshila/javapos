package com.smartpos.repositories;

import com.smartpos.database.DatabaseManager;
import com.smartpos.models.Models.*;
import com.smartpos.security.SessionManager;
import com.smartpos.synchronization.SyncQueue;
import com.smartpos.utilities.AppConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Data access for sales.
 *
 * <p>The {@link #completeSale(Sale)} method is the most critical – it atomically:
 * <ol>
 *   <li>Inserts the sale header</li>
 *   <li>Inserts sale items</li>
 *   <li>Inserts payments</li>
 *   <li>Deducts stock (with FOR UPDATE lock)</li>
 *   <li>Inserts stock movement records</li>
 *   <li>Queues for cloud sync</li>
 * </ol>
 */
public class SaleRepository {

    private static final Logger log = LoggerFactory.getLogger(SaleRepository.class);
    private final ProductRepository productRepo = new ProductRepository();

    // ── Complete a Sale (the critical path) ────────────────────────────────────

    public Sale completeSale(Sale sale) throws Exception {
        if (DatabaseManager.isPostgresAvailable()) {
            return completeSalePostgres(sale);
        } else {
            return completeSaleSQLite(sale);
        }
    }

    private Sale completeSalePostgres(Sale sale) throws Exception {
        try (Connection c = DatabaseManager.getPostgresConnection()) {
            c.setAutoCommit(false);
            try {
                // 1. Generate sale number
                if (sale.getSaleNo() == null) {
                    sale.setSaleNo(generateSaleNo(c));
                }
                sale.setId(UUID.randomUUID());
                sale.setTerminalId(AppConfig.getTerminalId());
                sale.setSaleTime(LocalDateTime.now());
                sale.setSaleDate(LocalDate.now());

                // 2. Insert sale header
                insertSaleHeader(c, sale);

                // 3. Process each item: insert + deduct stock
                for (SaleItem item : sale.getItems()) {
                    item.setId(UUID.randomUUID());
                    item.setSaleId(sale.getId());
                    insertSaleItem(c, item);

                    // Atomic stock deduction
                    if (Boolean.TRUE.equals(productRepo.deductStock(c, item.getProductId(), item.getQuantity()))) {
                        // Insert stock movement
                        insertStockMovement(c, item, sale);
                    } else {
                        c.rollback();
                        throw new Exception("Insufficient stock for: " + item.getProductName());
                    }
                }

                // 4. Insert payments
                for (Payment pmt : sale.getPayments()) {
                    pmt.setId(UUID.randomUUID());
                    pmt.setSaleId(sale.getId());
                    insertPayment(c, pmt);
                }

                c.commit();
                log.info("Sale completed: {} total={}", sale.getSaleNo(), sale.getTotalAmount());

                // 5. Queue for cloud sync (non-blocking, after commit)
                SyncQueue.getInstance().enqueueSale(sale);

                return sale;

            } catch (Exception e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        }
    }

    private Sale completeSaleSQLite(Sale sale) throws Exception {
        log.warn("Completing sale in OFFLINE SQLite mode");
        try (Connection c = DatabaseManager.getSQLiteConnection()) {
            c.setAutoCommit(false);
            try {
                if (sale.getSaleNo() == null) {
                    sale.setSaleNo("OFF-" + System.currentTimeMillis());
                }
                sale.setId(UUID.randomUUID());
                sale.setTerminalId(AppConfig.getTerminalId());
                sale.setSaleTime(LocalDateTime.now());
                sale.setSaleDate(LocalDate.now());
                sale.setOfflineSale(true);

                insertSaleHeaderSQLite(c, sale);

                for (SaleItem item : sale.getItems()) {
                    item.setId(UUID.randomUUID());
                    item.setSaleId(sale.getId());
                    insertSaleItemSQLite(c, item);
                    // Deduct from local SQLite cache
                    deductStockSQLite(c, item.getProductId(), item.getQuantity());
                }

                for (Payment pmt : sale.getPayments()) {
                    pmt.setId(UUID.randomUUID());
                    pmt.setSaleId(sale.getId());
                    insertPaymentSQLite(c, pmt);
                }

                c.commit();

                // Add to offline sync queue
                SyncQueue.getInstance().enqueueOfflineSale(sale);
                log.info("Offline sale saved: {}", sale.getSaleNo());
                return sale;

            } catch (Exception e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        }
    }

    // ── Queries ────────────────────────────────────────────────────────────────

    public List<Sale> findByDate(LocalDate date) {
        return findWhere("WHERE sale_date = ?", ps -> ps.setDate(1, Date.valueOf(date)));
    }

    public List<Sale> findByDateRange(LocalDate from, LocalDate to) {
        return findWhere("WHERE sale_date BETWEEN ? AND ?", ps -> {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
        });
    }

    public List<Sale> findByCashier(UUID cashierId, LocalDate date) {
        return findWhere("WHERE cashier_id = ? AND sale_date = ?", ps -> {
            ps.setObject(1, cashierId);
            ps.setDate(2, Date.valueOf(date));
        });
    }

    public Optional<Sale> findById(UUID id) {
        List<Sale> results = findWhere("WHERE id = ?", ps -> ps.setObject(1, id));
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(0));
    }

    public Optional<Sale> findBySaleNo(String saleNo) {
        List<Sale> results = findWhere("WHERE sale_no = ?", ps -> ps.setString(1, saleNo));
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(0));
    }

    // ── Dashboard stats ────────────────────────────────────────────────────────

    public BigDecimal getTodaySales() {
        return getSingleDecimal("SELECT COALESCE(SUM(total_amount),0) FROM sales WHERE sale_date=CURRENT_DATE AND status='COMPLETED'");
    }

    public BigDecimal getTodayProfit() {
        return getSingleDecimal("SELECT COALESCE(SUM(profit_amount),0) FROM sales WHERE sale_date=CURRENT_DATE AND status='COMPLETED'");
    }

    public int getTodayTransactionCount() {
        return getSingleInt("SELECT COUNT(*) FROM sales WHERE sale_date=CURRENT_DATE AND status='COMPLETED'");
    }

    public BigDecimal getAvgSaleValue() {
        return getSingleDecimal("SELECT COALESCE(AVG(total_amount),0) FROM sales WHERE sale_date=CURRENT_DATE AND status='COMPLETED'");
    }

    public int getPendingSyncCount() {
        return getSingleInt("SELECT COUNT(*) FROM sync_queue WHERE status='PENDING'");
    }

    // ── Item loading ───────────────────────────────────────────────────────────

    public List<SaleItem> loadItems(UUID saleId) {
        List<SaleItem> items = new ArrayList<>();
        String sql = "SELECT * FROM sale_items WHERE sale_id = ?";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) items.add(mapItem(rs));
            }
        } catch (Exception e) { log.error("loadItems failed", e); }
        return items;
    }

    public List<Payment> loadPayments(UUID saleId) {
        List<Payment> payments = new ArrayList<>();
        String sql = "SELECT * FROM payments WHERE sale_id = ?";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) payments.add(mapPayment(rs));
            }
        } catch (Exception e) { log.error("loadPayments failed", e); }
        return payments;
    }

    // ── Internal inserts ───────────────────────────────────────────────────────

    private void insertSaleHeader(Connection c, Sale sale) throws SQLException {
        String sql = """
            INSERT INTO sales
            (id, sale_no, terminal_id, workstation_id, cashier_id, cashier_name,
             customer_id, customer_name, sale_date, sale_time,
             subtotal, tax_amount, discount_amount, total_amount,
             paid_amount, change_amount, profit_amount, status, notes, is_offline_sale)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, sale.getId());
            ps.setString(2, sale.getSaleNo());
            ps.setString(3, sale.getTerminalId());
            if (sale.getWorkstationId() != null) ps.setObject(4, sale.getWorkstationId()); else ps.setNull(4, Types.OTHER);
            ps.setObject(5, sale.getCashierId());
            ps.setString(6, sale.getCashierName());
            if (sale.getCustomerId() != null) ps.setObject(7, sale.getCustomerId()); else ps.setNull(7, Types.OTHER);
            ps.setString(8, sale.getCustomerName());
            ps.setDate(9, Date.valueOf(sale.getSaleDate()));
            ps.setTimestamp(10, Timestamp.valueOf(sale.getSaleTime()));
            ps.setBigDecimal(11, sale.getSubtotal());
            ps.setBigDecimal(12, sale.getTaxAmount());
            ps.setBigDecimal(13, sale.getDiscountAmount());
            ps.setBigDecimal(14, sale.getTotalAmount());
            ps.setBigDecimal(15, sale.getPaidAmount());
            ps.setBigDecimal(16, sale.getChangeAmount());
            ps.setBigDecimal(17, sale.getProfitAmount());
            ps.setString(18, sale.getStatus());
            ps.setString(19, sale.getNotes());
            ps.setBoolean(20, sale.isOfflineSale());
            ps.executeUpdate();
        }
    }

    private void insertSaleItem(Connection c, SaleItem item) throws SQLException {
        String sql = """
            INSERT INTO sale_items
            (id, sale_id, product_id, product_name, barcode, unit,
             quantity, unit_price, purchase_price, discount_pct, discount_amount,
             tax_rate, tax_amount, subtotal, profit_amount)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, item.getId());
            ps.setObject(2, item.getSaleId());
            ps.setObject(3, item.getProductId());
            ps.setString(4, item.getProductName());
            ps.setString(5, item.getBarcode());
            ps.setString(6, item.getUnit());
            ps.setBigDecimal(7, item.getQuantity());
            ps.setBigDecimal(8, item.getUnitPrice());
            ps.setBigDecimal(9, item.getPurchasePrice());
            ps.setBigDecimal(10, item.getDiscountPct());
            ps.setBigDecimal(11, item.getDiscountAmount());
            ps.setBigDecimal(12, item.getTaxRate());
            ps.setBigDecimal(13, item.getTaxAmount());
            ps.setBigDecimal(14, item.getSubtotal());
            ps.setBigDecimal(15, item.getProfitAmount());
            ps.executeUpdate();
        }
    }

    private void insertStockMovement(Connection c, SaleItem item, Sale sale) throws SQLException {
        // Get current quantity (after deduction) for the 'after' field
        BigDecimal newQty;
        try (PreparedStatement ps = c.prepareStatement("SELECT stock_quantity FROM products WHERE id=?")) {
            ps.setObject(1, item.getProductId());
            try (ResultSet rs = ps.executeQuery()) {
                newQty = rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO;
            }
        }
        BigDecimal before = newQty.add(item.getQuantity());

        String sql = """
            INSERT INTO stock_movements
            (product_id, movement_type, reference_type, reference_id, reference_no,
             quantity_before, quantity_change, quantity_after, unit_cost,
             created_by, workstation_id)
            VALUES (?, 'SALE', 'SALE', ?, ?, ?, ?, ?, ?, ?, ?)
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, item.getProductId());
            ps.setObject(2, sale.getId());
            ps.setString(3, sale.getSaleNo());
            ps.setBigDecimal(4, before);
            ps.setBigDecimal(5, item.getQuantity().negate());
            ps.setBigDecimal(6, newQty);
            ps.setBigDecimal(7, item.getUnitPrice());
            ps.setObject(8, sale.getCashierId());
            if (sale.getWorkstationId() != null) ps.setObject(9, sale.getWorkstationId()); else ps.setNull(9, Types.OTHER);
            ps.executeUpdate();
        }
    }

    private void insertPayment(Connection c, Payment pmt) throws SQLException {
        String sql = "INSERT INTO payments (id, sale_id, payment_method, amount, reference_no, notes) VALUES (?,?,?,?,?,?)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, pmt.getId());
            ps.setObject(2, pmt.getSaleId());
            ps.setString(3, pmt.getPaymentMethod());
            ps.setBigDecimal(4, pmt.getAmount());
            ps.setString(5, pmt.getReferenceNo());
            ps.setString(6, pmt.getNotes());
            ps.executeUpdate();
        }
    }

    // SQLite offline inserts
    private void insertSaleHeaderSQLite(Connection c, Sale sale) throws SQLException {
        String sql = """
            INSERT INTO sales
            (id, sale_no, terminal_id, cashier_id, cashier_name,
             customer_id, customer_name, sale_date, sale_time,
             subtotal, tax_amount, discount_amount, total_amount,
             paid_amount, change_amount, profit_amount, status, is_offline_sale, created_at)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,1,?)
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, sale.getId().toString());
            ps.setString(2, sale.getSaleNo());
            ps.setString(3, sale.getTerminalId());
            ps.setString(4, sale.getCashierId().toString());
            ps.setString(5, sale.getCashierName());
            ps.setString(6, sale.getCustomerId() != null ? sale.getCustomerId().toString() : null);
            ps.setString(7, sale.getCustomerName());
            ps.setString(8, sale.getSaleDate().toString());
            ps.setString(9, sale.getSaleTime().toString());
            ps.setBigDecimal(10, sale.getSubtotal());
            ps.setBigDecimal(11, sale.getTaxAmount());
            ps.setBigDecimal(12, sale.getDiscountAmount());
            ps.setBigDecimal(13, sale.getTotalAmount());
            ps.setBigDecimal(14, sale.getPaidAmount());
            ps.setBigDecimal(15, sale.getChangeAmount());
            ps.setBigDecimal(16, sale.getProfitAmount());
            ps.setString(17, sale.getStatus());
            ps.setString(18, LocalDateTime.now().toString());
            ps.executeUpdate();
        }
    }

    private void insertSaleItemSQLite(Connection c, SaleItem item) throws SQLException {
        String sql = "INSERT INTO sale_items (id,sale_id,product_id,product_name,barcode,unit,quantity,unit_price,purchase_price,discount_pct,discount_amount,tax_rate,tax_amount,subtotal,profit_amount) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, item.getId().toString());
            ps.setString(2, item.getSaleId().toString());
            ps.setString(3, item.getProductId().toString());
            ps.setString(4, item.getProductName());
            ps.setString(5, item.getBarcode());
            ps.setString(6, item.getUnit());
            ps.setBigDecimal(7, item.getQuantity());
            ps.setBigDecimal(8, item.getUnitPrice());
            ps.setBigDecimal(9, item.getPurchasePrice());
            ps.setBigDecimal(10, item.getDiscountPct());
            ps.setBigDecimal(11, item.getDiscountAmount());
            ps.setBigDecimal(12, item.getTaxRate());
            ps.setBigDecimal(13, item.getTaxAmount());
            ps.setBigDecimal(14, item.getSubtotal());
            ps.setBigDecimal(15, item.getProfitAmount());
            ps.executeUpdate();
        }
    }

    private void deductStockSQLite(Connection c, UUID productId, BigDecimal qty) throws SQLException {
        String sql = "UPDATE products SET stock_quantity = stock_quantity - ? WHERE id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBigDecimal(1, qty);
            ps.setString(2, productId.toString());
            ps.executeUpdate();
        }
    }

    private void insertPaymentSQLite(Connection c, Payment pmt) throws SQLException {
        String sql = "INSERT INTO payments (id,sale_id,payment_method,amount,reference_no,created_at) VALUES (?,?,?,?,?,?)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, pmt.getId().toString());
            ps.setString(2, pmt.getSaleId().toString());
            ps.setString(3, pmt.getPaymentMethod());
            ps.setBigDecimal(4, pmt.getAmount());
            ps.setString(5, pmt.getReferenceNo());
            ps.setString(6, LocalDateTime.now().toString());
            ps.executeUpdate();
        }
    }

    // ── Number generation ──────────────────────────────────────────────────────

    private String generateSaleNo(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT nextval('sale_number_seq')");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return "INV-" + String.format("%06d", rs.getLong(1));
        }
    }

    // ── Helper queries ─────────────────────────────────────────────────────────

    @FunctionalInterface
    interface ParamSetter { void set(PreparedStatement ps) throws SQLException; }

    private List<Sale> findWhere(String where, ParamSetter setter) {
        List<Sale> sales = new ArrayList<>();
        String sql = "SELECT * FROM sales " + where + " ORDER BY sale_time DESC LIMIT 500";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            setter.set(ps);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) sales.add(mapSale(rs));
            }
        } catch (Exception e) { log.error("findWhere failed: {}", where, e); }
        return sales;
    }

    private BigDecimal getSingleDecimal(String sql) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getBigDecimal(1);
        } catch (Exception e) { log.debug("getSingleDecimal failed: {}", e.getMessage()); }
        return BigDecimal.ZERO;
    }

    private int getSingleInt(String sql) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getInt(1);
        } catch (Exception e) { log.debug("getSingleInt failed: {}", e.getMessage()); }
        return 0;
    }

    // ── Mappers ────────────────────────────────────────────────────────────────

    private Sale mapSale(ResultSet rs) throws SQLException {
        Sale s = new Sale();
        s.setId(UUID.fromString(rs.getString("id")));
        s.setSaleNo(rs.getString("sale_no"));
        s.setTerminalId(rs.getString("terminal_id"));
        try { s.setCashierId(UUID.fromString(rs.getString("cashier_id"))); } catch (Exception ignored) {}
        s.setCashierName(rs.getString("cashier_name"));
        try { String cid = rs.getString("customer_id"); if (cid!=null) s.setCustomerId(UUID.fromString(cid)); } catch (Exception ignored) {}
        s.setCustomerName(rs.getString("customer_name"));
        try { Date d = rs.getDate("sale_date"); if (d!=null) s.setSaleDate(d.toLocalDate()); } catch (Exception ignored) {}
        try { Timestamp t = rs.getTimestamp("sale_time"); if (t!=null) s.setSaleTime(t.toLocalDateTime()); } catch (Exception ignored) {}
        s.setSubtotal(rs.getBigDecimal("subtotal"));
        s.setTaxAmount(rs.getBigDecimal("tax_amount"));
        s.setDiscountAmount(rs.getBigDecimal("discount_amount"));
        s.setTotalAmount(rs.getBigDecimal("total_amount"));
        s.setPaidAmount(rs.getBigDecimal("paid_amount"));
        s.setChangeAmount(rs.getBigDecimal("change_amount"));
        s.setProfitAmount(rs.getBigDecimal("profit_amount"));
        s.setStatus(rs.getString("status"));
        s.setNotes(rs.getString("notes"));
        s.setOfflineSale(rs.getBoolean("is_offline_sale"));
        return s;
    }

    private SaleItem mapItem(ResultSet rs) throws SQLException {
        SaleItem i = new SaleItem();
        i.setId(UUID.fromString(rs.getString("id")));
        i.setSaleId(UUID.fromString(rs.getString("sale_id")));
        i.setProductId(UUID.fromString(rs.getString("product_id")));
        i.setProductName(rs.getString("product_name"));
        i.setBarcode(rs.getString("barcode"));
        i.setUnit(rs.getString("unit"));
        i.setQuantity(rs.getBigDecimal("quantity"));
        i.setUnitPrice(rs.getBigDecimal("unit_price"));
        i.setPurchasePrice(rs.getBigDecimal("purchase_price"));
        i.setDiscountPct(rs.getBigDecimal("discount_pct"));
        i.setDiscountAmount(rs.getBigDecimal("discount_amount"));
        i.setTaxRate(rs.getBigDecimal("tax_rate"));
        i.setTaxAmount(rs.getBigDecimal("tax_amount"));
        i.setSubtotal(rs.getBigDecimal("subtotal"));
        i.setProfitAmount(rs.getBigDecimal("profit_amount"));
        return i;
    }

    private Payment mapPayment(ResultSet rs) throws SQLException {
        Payment p = new Payment();
        p.setId(UUID.fromString(rs.getString("id")));
        p.setSaleId(UUID.fromString(rs.getString("sale_id")));
        p.setPaymentMethod(rs.getString("payment_method"));
        p.setAmount(rs.getBigDecimal("amount"));
        p.setReferenceNo(rs.getString("reference_no"));
        p.setNotes(rs.getString("notes"));
        return p;
    }
}
