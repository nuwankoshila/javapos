package com.smartpos.repositories;

import at.favre.lib.crypto.bcrypt.BCrypt;
import com.smartpos.database.DatabaseManager;
import com.smartpos.models.Models.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Data access for users table (PostgreSQL + SQLite fallback).
 */
public class UserRepository {

    private static final Logger log = LoggerFactory.getLogger(UserRepository.class);

    // ── Authentication ─────────────────────────────────────────────────────────

    public Optional<User> authenticate(String username, String password) {
        String sql = """
            SELECT u.id, u.username, u.password_hash, u.full_name, u.email, u.phone,
                   u.role_id, r.name AS role_name, u.is_active, u.pin,
                   u.login_attempts, u.locked_until, u.last_login
            FROM users u
            LEFT JOIN roles r ON u.role_id = r.id
            WHERE u.username = ?
            """;

        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();

                User user = mapUser(rs);
                if (!user.isActive()) return Optional.empty();

                // Check lockout
                Timestamp lockedUntil = rs.getTimestamp("locked_until");
                if (lockedUntil != null && lockedUntil.toLocalDateTime().isAfter(LocalDateTime.now())) {
                    return Optional.empty(); // still locked
                }

                // Verify password
                BCrypt.Result result = BCrypt.verifyer().verify(
                    password.toCharArray(), user.getPasswordHash()
                );

                if (!result.verified) {
                    incrementFailedAttempts(c, user.getId());
                    return Optional.empty();
                }

                resetFailedAttempts(c, user.getId());
                return Optional.of(user);
            }

        } catch (Exception e) {
            log.error("Authentication error", e);
            // Try SQLite fallback for offline login
            return authenticateSQLite(username, password);
        }
    }

    private Optional<User> authenticateSQLite(String username, String password) {
        try (Connection c = DatabaseManager.getSQLiteConnection();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT * FROM users WHERE username = ? AND is_active = 1")) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                User user = new User();
                user.setId(UUID.fromString(rs.getString("id")));
                user.setUsername(rs.getString("username"));
                user.setPasswordHash(rs.getString("password_hash"));
                user.setFullName(rs.getString("full_name"));
                user.setRoleId(rs.getInt("role_id"));
                user.setActive(rs.getInt("is_active") == 1);
                user.setPin(rs.getString("pin"));

                BCrypt.Result r = BCrypt.verifyer().verify(
                    password.toCharArray(), user.getPasswordHash()
                );
                return r.verified ? Optional.of(user) : Optional.empty();
            }
        } catch (Exception e) {
            log.error("SQLite auth fallback failed", e);
            return Optional.empty();
        }
    }

    private void incrementFailedAttempts(Connection c, UUID userId) throws SQLException {
        String sql = """
            UPDATE users SET login_attempts = login_attempts + 1,
            locked_until = CASE WHEN login_attempts >= 4
                THEN NOW() + INTERVAL '15 minutes' ELSE locked_until END
            WHERE id = ?
            """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, userId);
            ps.executeUpdate();
        }
    }

    private void resetFailedAttempts(Connection c, UUID userId) throws SQLException {
        String sql = "UPDATE users SET login_attempts = 0, locked_until = NULL, last_login = NOW() WHERE id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, userId);
            ps.executeUpdate();
        }
    }

    // ── CRUD ───────────────────────────────────────────────────────────────────

    public List<User> findAll() {
        List<User> users = new ArrayList<>();
        String sql = """
            SELECT u.*, r.name AS role_name
            FROM users u LEFT JOIN roles r ON u.role_id = r.id
            ORDER BY u.full_name
            """;
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) users.add(mapUser(rs));
        } catch (Exception e) {
            log.error("Failed to list users", e);
        }
        return users;
    }

    public Optional<User> findById(UUID id) {
        String sql = "SELECT u.*, r.name AS role_name FROM users u LEFT JOIN roles r ON u.role_id = r.id WHERE u.id = ?";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return Optional.of(mapUser(rs));
            }
        } catch (Exception e) {
            log.error("Failed to find user by id", e);
        }
        return Optional.empty();
    }

    public void save(User user) throws Exception {
        if (user.getId() == null) {
            insert(user);
        } else {
            update(user);
        }
    }

    private void insert(User user) throws SQLException {
        String sql = """
            INSERT INTO users (username, password_hash, full_name, email, phone, role_id, is_active, pin)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            RETURNING id
            """;
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, user.getUsername());
            ps.setString(2, user.getPasswordHash());
            ps.setString(3, user.getFullName());
            ps.setString(4, user.getEmail());
            ps.setString(5, user.getPhone());
            ps.setInt(6, user.getRoleId());
            ps.setBoolean(7, user.isActive());
            ps.setString(8, user.getPin());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) user.setId(UUID.fromString(rs.getString(1)));
            }
        }
    }

    private void update(User user) throws SQLException {
        String sql = """
            UPDATE users SET full_name=?, email=?, phone=?, role_id=?,
            is_active=?, pin=?, updated_at=NOW()
            WHERE id=?
            """;
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, user.getFullName());
            ps.setString(2, user.getEmail());
            ps.setString(3, user.getPhone());
            ps.setInt(4, user.getRoleId());
            ps.setBoolean(5, user.isActive());
            ps.setString(6, user.getPin());
            ps.setObject(7, user.getId());
            ps.executeUpdate();
        }
    }

    public void changePassword(UUID userId, String newPassword) throws SQLException {
        String hash = BCrypt.withDefaults().hashToString(12, newPassword.toCharArray());
        String sql  = "UPDATE users SET password_hash = ?, updated_at = NOW() WHERE id = ?";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, hash);
            ps.setObject(2, userId);
            ps.executeUpdate();
        }
    }

    public static String hashPassword(String password) {
        return BCrypt.withDefaults().hashToString(12, password.toCharArray());
    }

    // ── Sync user cache to SQLite ──────────────────────────────────────────────

    public void cacheUsersLocally(List<User> users) {
        String sql = """
            INSERT OR REPLACE INTO users (id, username, password_hash, full_name, role_id, is_active, pin)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;
        try (Connection c = DatabaseManager.getSQLiteConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            for (User u : users) {
                ps.setString(1, u.getId().toString());
                ps.setString(2, u.getUsername());
                ps.setString(3, u.getPasswordHash());
                ps.setString(4, u.getFullName());
                ps.setInt(5, u.getRoleId());
                ps.setInt(6, u.isActive() ? 1 : 0);
                ps.setString(7, u.getPin());
                ps.addBatch();
            }
            ps.executeBatch();
        } catch (Exception e) {
            log.error("Failed to cache users locally", e);
        }
    }

    // ── Mapping ────────────────────────────────────────────────────────────────

    private User mapUser(ResultSet rs) throws SQLException {
        User u = new User();
        u.setId(UUID.fromString(rs.getString("id")));
        u.setUsername(rs.getString("username"));
        u.setPasswordHash(rs.getString("password_hash"));
        u.setFullName(rs.getString("full_name"));
        try { u.setEmail(rs.getString("email")); } catch (Exception ignored) {}
        try { u.setPhone(rs.getString("phone")); } catch (Exception ignored) {}
        u.setRoleId(rs.getInt("role_id"));
        try { u.setRoleName(rs.getString("role_name")); } catch (Exception ignored) {}
        u.setActive(rs.getBoolean("is_active"));
        try { u.setPin(rs.getString("pin")); } catch (Exception ignored) {}
        try {
            Timestamp ll = rs.getTimestamp("last_login");
            if (ll != null) u.setLastLogin(ll.toLocalDateTime());
        } catch (Exception ignored) {}
        return u;
    }
}
