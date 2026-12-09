package com.smartpos.synchronization;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.smartpos.database.DatabaseManager;
import com.smartpos.models.Models.Sale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Manages the durable synchronization queue in the local database.
 * Records are written here on every POS operation; the SyncWorker
 * drains them when internet/cloud is available.
 */
public final class SyncQueue {

    private static final Logger log = LoggerFactory.getLogger(SyncQueue.class);
    private static final SyncQueue INSTANCE = new SyncQueue();

    private final ObjectMapper json = new ObjectMapper()
        .registerModule(new JavaTimeModule());

    private SyncQueue() {}

    public static SyncQueue getInstance() { return INSTANCE; }

    // ── Enqueue operations ─────────────────────────────────────────────────────

    public void enqueueSale(Sale sale) {
        try {
            String payload = json.writeValueAsString(sale);
            enqueue("SALE", sale.getId(), "INSERT", payload,
                "SALE:" + sale.getId());
        } catch (Exception e) {
            log.error("Failed to enqueue sale for sync", e);
        }
    }

    public void enqueueOfflineSale(Sale sale) {
        try {
            String payload = json.writeValueAsString(sale);
            enqueueToSQLite("SALE", sale.getId().toString(), "INSERT", payload,
                "SALE:" + sale.getId());
        } catch (Exception e) {
            log.error("Failed to enqueue offline sale", e);
        }
    }

    public void enqueue(String entityType, UUID entityId, String operation,
                        String payload, String idempotencyKey) {
        String sql = """
            INSERT INTO sync_queue
            (entity_type, entity_id, operation, payload, idempotency_key, status)
            VALUES (?,?,?,?::jsonb,?,'PENDING')
            ON CONFLICT (idempotency_key) DO NOTHING
            """;
        try (Connection c = DatabaseManager.getPostgresConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, entityType);
            ps.setObject(2, entityId);
            ps.setString(3, operation);
            ps.setString(4, payload);
            ps.setString(5, idempotencyKey);
            ps.executeUpdate();
        } catch (Exception e) {
            log.error("Failed to enqueue sync record (PG)", e);
            // Fallback to SQLite
            enqueueToSQLite(entityType, entityId.toString(), operation, payload, idempotencyKey);
        }
    }

    private void enqueueToSQLite(String entityType, String entityId, String operation,
                                  String payload, String idempotencyKey) {
        String sql = """
            INSERT OR IGNORE INTO sync_queue
            (id, entity_type, entity_id, operation, payload, idempotency_key, status, created_at)
            VALUES (?,?,?,?,?,?,'PENDING',?)
            """;
        try (Connection c = DatabaseManager.getSQLiteConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, entityType);
            ps.setString(3, entityId);
            ps.setString(4, operation);
            ps.setString(5, payload);
            ps.setString(6, idempotencyKey);
            ps.setString(7, LocalDateTime.now().toString());
            ps.executeUpdate();
        } catch (Exception e) {
            log.error("Failed to enqueue sync record (SQLite)", e);
        }
    }

    // ── Queue management ───────────────────────────────────────────────────────

    public List<SyncRecord> getPendingRecords(int limit) {
        List<SyncRecord> records = new ArrayList<>();
        String sql = """
            SELECT id, entity_type, entity_id, operation, payload, idempotency_key,
                   retry_count, created_at
            FROM sync_queue
            WHERE status = 'PENDING'
            ORDER BY created_at ASC
            LIMIT ?
            """;
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    SyncRecord r = new SyncRecord();
                    r.id              = rs.getString("id");
                    r.entityType      = rs.getString("entity_type");
                    r.entityId        = rs.getString("entity_id");
                    r.operation       = rs.getString("operation");
                    r.payload         = rs.getString("payload");
                    r.idempotencyKey  = rs.getString("idempotency_key");
                    r.retryCount      = rs.getInt("retry_count");
                    records.add(r);
                }
            }
        } catch (Exception e) {
            log.error("Failed to get pending sync records", e);
        }
        return records;
    }

    public int countPending() {
        String sql = "SELECT COUNT(*) FROM sync_queue WHERE status='PENDING'";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getInt(1);
        } catch (Exception e) { /* ignore */ }
        return 0;
    }

    public int countFailed() {
        String sql = "SELECT COUNT(*) FROM sync_queue WHERE status='FAILED'";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getInt(1);
        } catch (Exception e) { /* ignore */ }
        return 0;
    }

    public void markSynced(String id) {
        updateStatus(id, "SYNCED", null);
    }

    public void markFailed(String id, String error, int retryCount) {
        String status = retryCount >= 5 ? "FAILED" : "PENDING";
        String sql = """
            UPDATE sync_queue SET status=?, error_message=?, retry_count=?, last_attempt=NOW()
            WHERE id=?
            """;
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setString(2, error);
            ps.setInt(3, retryCount + 1);
            ps.setObject(4, UUID.fromString(id));
            ps.executeUpdate();
        } catch (Exception e) {
            log.error("Failed to mark sync record as failed", e);
        }
    }

    public void markProcessing(String id) {
        updateStatus(id, "PROCESSING", null);
    }

    public void retryAllFailed() {
        String sql = "UPDATE sync_queue SET status='PENDING', retry_count=0, error_message=NULL WHERE status='FAILED'";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            int count = ps.executeUpdate();
            log.info("Reset {} failed sync records to PENDING", count);
        } catch (Exception e) {
            log.error("Failed to retry failed records", e);
        }
    }

    private void updateStatus(String id, String status, String error) {
        String sql = "UPDATE sync_queue SET status=?, synced_at=NOW() WHERE id=?";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, status);
            try { ps.setObject(2, UUID.fromString(id)); } catch (Exception e2) { ps.setString(2, id); }
            ps.executeUpdate();
        } catch (Exception e) {
            log.error("Failed to update sync status", e);
        }
    }

    // ── Data class ─────────────────────────────────────────────────────────────

    public static class SyncRecord {
        public String id;
        public String entityType;
        public String entityId;
        public String operation;
        public String payload;
        public String idempotencyKey;
        public int    retryCount;
    }
}
