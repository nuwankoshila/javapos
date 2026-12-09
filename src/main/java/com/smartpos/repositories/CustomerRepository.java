package com.smartpos.repositories;

import com.smartpos.database.DatabaseManager;
import com.smartpos.models.Models.Customer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class CustomerRepository {

    private static final Logger log = LoggerFactory.getLogger(CustomerRepository.class);

    public List<Customer> findAll(boolean activeOnly) {
        List<Customer> list = new ArrayList<>();
        String sql = "SELECT * FROM customers" + (activeOnly ? " WHERE is_active=TRUE" : "") + " ORDER BY name";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(map(rs));
        } catch (Exception e) { log.error("findAll customers failed", e); }
        return list;
    }

    public List<Customer> search(String query) {
        List<Customer> list = new ArrayList<>();
        String sql = "SELECT * FROM customers WHERE is_active=TRUE AND (LOWER(name) LIKE ? OR phone LIKE ?) ORDER BY name LIMIT 30";
        String like = "%" + query + "%";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, like); ps.setString(2, like);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) list.add(map(rs)); }
        } catch (Exception e) { log.error("search customers failed", e); }
        return list;
    }

    public Optional<Customer> findById(UUID id) {
        String sql = "SELECT * FROM customers WHERE id=?";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) return Optional.of(map(rs)); }
        } catch (Exception e) { log.error("findById customer failed", e); }
        return Optional.empty();
    }

    public UUID save(Customer customer) throws Exception {
        if (customer.getId() == null) return insert(customer);
        update(customer);
        return customer.getId();
    }

    private UUID insert(Customer c) throws Exception {
        String sql = "INSERT INTO customers (name,email,phone,address,city,is_active,notes) VALUES (?,?,?,?,?,?,?) RETURNING id";
        try (Connection conn = DatabaseManager.getPostgresConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, c.getName()); ps.setString(2, c.getEmail()); ps.setString(3, c.getPhone());
            ps.setString(4, c.getAddress()); ps.setString(5, c.getCity());
            ps.setBoolean(6, c.isActive()); ps.setString(7, c.getNotes());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) { UUID id = UUID.fromString(rs.getString(1)); c.setId(id); return id; }
            }
        }
        throw new Exception("Insert failed");
    }

    private void update(Customer c) throws Exception {
        String sql = "UPDATE customers SET name=?,email=?,phone=?,address=?,city=?,is_active=?,notes=?,updated_at=NOW() WHERE id=?";
        try (Connection conn = DatabaseManager.getPostgresConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1,c.getName()); ps.setString(2,c.getEmail()); ps.setString(3,c.getPhone());
            ps.setString(4,c.getAddress()); ps.setString(5,c.getCity());
            ps.setBoolean(6,c.isActive()); ps.setString(7,c.getNotes()); ps.setObject(8,c.getId());
            ps.executeUpdate();
        }
    }

    public int countAll() {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM customers WHERE is_active=TRUE");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getInt(1);
        } catch (Exception e) { /* ignore */ }
        return 0;
    }

    private Customer map(ResultSet rs) throws SQLException {
        Customer c = new Customer();
        c.setId(UUID.fromString(rs.getString("id")));
        c.setName(rs.getString("name"));
        try { c.setEmail(rs.getString("email")); } catch (Exception ignored) {}
        try { c.setPhone(rs.getString("phone")); } catch (Exception ignored) {}
        try { c.setAddress(rs.getString("address")); } catch (Exception ignored) {}
        try { c.setCity(rs.getString("city")); } catch (Exception ignored) {}
        c.setActive(rs.getBoolean("is_active"));
        try { c.setNotes(rs.getString("notes")); } catch (Exception ignored) {}
        try { c.setLoyaltyPoints(rs.getInt("loyalty_points")); } catch (Exception ignored) {}
        try { c.setCreditLimit(rs.getBigDecimal("credit_limit")); } catch (Exception ignored) {}
        try { c.setOutstandingBalance(rs.getBigDecimal("outstanding_balance")); } catch (Exception ignored) {}
        try { Timestamp t = rs.getTimestamp("created_at"); if (t!=null) c.setCreatedAt(t.toLocalDateTime()); } catch (Exception ignored) {}
        return c;
    }
}
