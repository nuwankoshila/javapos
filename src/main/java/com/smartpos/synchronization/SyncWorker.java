package com.smartpos.synchronization;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.smartpos.google.GoogleSheetsService;
import com.smartpos.models.Models.Sale;
import com.smartpos.synchronization.SyncQueue.SyncRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Processes the sync_queue in batches.
 * For each record it serializes the payload and writes to Google Sheets.
 * Uses idempotency keys to prevent duplicate uploads.
 */
public class SyncWorker {

    private static final Logger log = LoggerFactory.getLogger(SyncWorker.class);

    private final SyncQueue            queue;
    private final GoogleSheetsService  sheets;
    private final ObjectMapper         json;

    public SyncWorker(SyncQueue queue, GoogleSheetsService sheets) {
        this.queue  = queue;
        this.sheets = sheets;
        this.json   = new ObjectMapper().registerModule(new JavaTimeModule());
    }

    /**
     * Process up to {@code limit} pending records.
     * @return number of successfully synced records
     */
    public int processPending(int limit) {
        List<SyncRecord> pending = queue.getPendingRecords(limit);
        if (pending.isEmpty()) return 0;

        int synced = 0;
        for (SyncRecord record : pending) {
            queue.markProcessing(record.id);
            try {
                boolean ok = processRecord(record);
                if (ok) {
                    queue.markSynced(record.id);
                    synced++;
                } else {
                    queue.markFailed(record.id, "Processing returned false", record.retryCount);
                }
            } catch (Exception e) {
                log.warn("Failed to sync record {} ({}): {}", record.id, record.entityType, e.getMessage());
                queue.markFailed(record.id, e.getMessage(), record.retryCount);

                // Exponential backoff: sleep between failures
                try {
                    long delay = Math.min(30_000L, 1000L * (long) Math.pow(2, Math.min(record.retryCount, 5)));
                    Thread.sleep(delay);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        log.debug("Sync batch: {}/{} records uploaded", synced, pending.size());
        return synced;
    }

    private boolean processRecord(SyncRecord record) throws Exception {
        return switch (record.entityType) {
            case "SALE"       -> syncSale(record);
            case "PRODUCT"    -> syncProduct(record);
            case "CUSTOMER"   -> syncCustomer(record);
            case "EXPENSE"    -> syncExpense(record);
            case "PURCHASE"   -> syncPurchase(record);
            default -> {
                log.warn("Unknown entity type: {}", record.entityType);
                yield true; // skip unknown types
            }
        };
    }

    private boolean syncSale(SyncRecord record) throws Exception {
        Sale sale = json.readValue(record.payload, Sale.class);
        return sheets.appendSale(sale);
    }

    private boolean syncProduct(SyncRecord record) throws Exception {
        // Product sync to Sheets "Products" tab
        return sheets.appendOrUpdateProduct(record.payload);
    }

    private boolean syncCustomer(SyncRecord record) throws Exception {
        return sheets.appendOrUpdateCustomer(record.payload);
    }

    private boolean syncExpense(SyncRecord record) throws Exception {
        return sheets.appendExpense(record.payload);
    }

    private boolean syncPurchase(SyncRecord record) throws Exception {
        return sheets.appendPurchase(record.payload);
    }
}
