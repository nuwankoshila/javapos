package com.smartpos.repositories;

import com.smartpos.database.DatabaseManager;
import com.smartpos.models.Models.Category;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class CategoryRepository {

    private static final Logger log = LoggerFactory.getLogger(CategoryRepository.class);

    public List<Category> findAll() {
        List<Category> list = new ArrayList<>();
        String sql = "SELECT * FROM categories WHERE is_active=TRUE ORDER BY sort_order, name";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(map(rs));
        } catch (Exception e) { log.error("findAll categories failed", e); }
        return list;
    }

    public Optional<Category> findById(int id) {
        String sql = "SELECT * FROM categories WHERE id=?";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return Optional.of(map(rs));
            }
        } catch (Exception e) { log.error("findById category failed", e); }
        return Optional.empty();
    }

    public void save(Category cat) throws Exception {
        if (cat.getId() == 0) insert(cat); else update(cat);
    }

    private void insert(Category cat) throws Exception {
        String sql = "INSERT INTO categories (name,description,color,icon,is_active,sort_order) VALUES (?,?,?,?,?,?)";
        try (Connection c = DatabaseManager.getPostgresConnection();
             PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, cat.getName()); ps.setString(2, cat.getDescription());
            ps.setString(3, cat.getColor()); ps.setString(4, cat.getIcon());
            ps.setBoolean(5, cat.isActive()); ps.setInt(6, cat.getSortOrder());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { if (rs.next()) cat.setId(rs.getInt(1)); }
        }
    }

    private void update(Category cat) throws Exception {
        String sql = "UPDATE categories SET name=?,description=?,color=?,icon=?,is_active=?,sort_order=?,updated_at=NOW() WHERE id=?";
        try (Connection c = DatabaseManager.getPostgresConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, cat.getName()); ps.setString(2, cat.getDescription());
            ps.setString(3, cat.getColor()); ps.setString(4, cat.getIcon());
            ps.setBoolean(5, cat.isActive()); ps.setInt(6, cat.getSortOrder()); ps.setInt(7, cat.getId());
            ps.executeUpdate();
        }
    }

    private Category map(ResultSet rs) throws SQLException {
        Category c = new Category();
        c.setId(rs.getInt("id"));
        c.setName(rs.getString("name"));
        try { c.setDescription(rs.getString("description")); } catch (Exception ignored) {}
        try { c.setColor(rs.getString("color")); } catch (Exception ignored) {}
        try { c.setIcon(rs.getString("icon")); } catch (Exception ignored) {}
        c.setActive(rs.getBoolean("is_active"));
        try { c.setSortOrder(rs.getInt("sort_order")); } catch (Exception ignored) {}
        return c;
    }
}
