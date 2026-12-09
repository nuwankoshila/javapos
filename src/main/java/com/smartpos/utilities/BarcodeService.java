package com.smartpos.utilities;

import com.google.zxing.*;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.oned.EAN13Writer;
import com.google.zxing.oned.Code128Writer;
import com.smartpos.database.DatabaseManager;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.image.Image;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import javax.imageio.ImageIO;

/**
 * BarcodeService – Generates, stores, and renders barcodes for all products.
 *
 * <p>Strategy:
 * <ul>
 *   <li>If a product already has a barcode, generate a scannable image for it.</li>
 *   <li>If a product has no barcode, auto-generate a unique EAN-13 and persist it.</li>
 *   <li>System-generated barcodes start with prefix "200" (private-use EAN range).</li>
 *   <li>All barcodes (original + generated) produce valid scannable images.</li>
 * </ul>
 */
public final class BarcodeService {

    private static final Logger log = LoggerFactory.getLogger(BarcodeService.class);

    /** EAN-13 private-use prefix for auto-generated barcodes. */
    private static final String AUTO_PREFIX = "200";

    /** Width and height of generated barcode images. */
    private static final int BARCODE_WIDTH  = 300;
    private static final int BARCODE_HEIGHT = 100;

    private static final Random RNG = new Random();

    private BarcodeService() {}

    // ── Barcode generation ─────────────────────────────────────────────────────

    /**
     * Ensure the product has a barcode. If it does not, generate and persist one.
     *
     * @param productId  UUID of the product
     * @param existingBarcode  current barcode value (may be null/blank)
     * @return the barcode string (original or newly generated)
     */
    public static String ensureBarcode(UUID productId, String existingBarcode) {
        if (existingBarcode != null && !existingBarcode.isBlank()) {
            return existingBarcode.trim();
        }
        // Generate a new unique EAN-13
        String newBarcode = generateUniqueEAN13();
        persistBarcode(productId, newBarcode);
        log.info("Auto-generated barcode {} for product {}", newBarcode, productId);
        return newBarcode;
    }

    /**
     * Generate a valid EAN-13 starting with "200" (private range).
     * Format: 200 + 9 digits + 1 check digit = 13 digits total.
     */
    public static String generateUniqueEAN13() {
        while (true) {
            // 9 random digits after the 3-digit prefix
            StringBuilder sb = new StringBuilder(AUTO_PREFIX);
            for (int i = 0; i < 9; i++) {
                sb.append(RNG.nextInt(10));
            }
            String partial = sb.toString(); // 12 digits
            String barcode  = partial + calculateEAN13CheckDigit(partial);

            if (!barcodeExists(barcode)) {
                return barcode;
            }
            // Collision (extremely rare) – retry
        }
    }

    /**
     * Calculate EAN-13 check digit for a 12-digit string.
     */
    public static int calculateEAN13CheckDigit(String digits12) {
        if (digits12.length() != 12) throw new IllegalArgumentException("Need exactly 12 digits");
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int d = Character.getNumericValue(digits12.charAt(i));
            sum += (i % 2 == 0) ? d : d * 3;
        }
        int check = (10 - (sum % 10)) % 10;
        return check;
    }

    /**
     * Validate an EAN-13 barcode's check digit.
     */
    public static boolean isValidEAN13(String barcode) {
        if (barcode == null || barcode.length() != 13) return false;
        try {
            String digits12 = barcode.substring(0, 12);
            int expected = calculateEAN13CheckDigit(digits12);
            int actual   = Character.getNumericValue(barcode.charAt(12));
            return expected == actual;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Generate a Code-128 barcode for arbitrary strings (product codes, SKUs).
     * Useful when the existing barcode is not numeric/EAN.
     */
    public static String generateCode128ForProduct(UUID productId, String productCode) {
        // For non-numeric existing codes, use Code128; for new products use EAN-13
        String barcode = "SMP" + String.format("%09d", Math.abs(productCode.hashCode() % 1_000_000_000));
        if (!barcodeExists(barcode)) {
            persistBarcode(productId, barcode);
        }
        return barcode;
    }

    // ── Image rendering ────────────────────────────────────────────────────────

    /**
     * Render a barcode string as a JavaFX Image.
     * Automatically chooses EAN-13 or Code-128 based on content.
     *
     * @param barcodeValue  the barcode string
     * @param width         image width in pixels
     * @param height        image height in pixels
     * @return JavaFX Image, or null on failure
     */
    public static Image renderToFXImage(String barcodeValue, int width, int height) {
        try {
            BufferedImage bi = renderToBufferedImage(barcodeValue, width, height);
            if (bi == null) return null;
            return SwingFXUtils.toFXImage(bi, null);
        } catch (Exception e) {
            log.error("Failed to render barcode image for {}: {}", barcodeValue, e.getMessage());
            return null;
        }
    }

    /** Render with default dimensions. */
    public static Image renderToFXImage(String barcodeValue) {
        return renderToFXImage(barcodeValue, BARCODE_WIDTH, BARCODE_HEIGHT);
    }

    /**
     * Render barcode to a BufferedImage (useful for printing).
     */
    public static BufferedImage renderToBufferedImage(String barcodeValue, int width, int height) {
        if (barcodeValue == null || barcodeValue.isBlank()) return null;
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 2);

            BitMatrix matrix;
            if (isNumericOnly(barcodeValue) && barcodeValue.length() == 13) {
                // EAN-13
                hints.put(EncodeHintType.ERROR_CORRECTION, null);
                matrix = new EAN13Writer().encode(barcodeValue, BarcodeFormat.EAN_13, width, height, hints);
            } else if (isNumericOnly(barcodeValue) && barcodeValue.length() == 12) {
                // Try as EAN-13 with check digit appended
                String withCheck = barcodeValue + calculateEAN13CheckDigit(barcodeValue);
                matrix = new EAN13Writer().encode(withCheck, BarcodeFormat.EAN_13, width, height, hints);
            } else {
                // Code-128 for alphanumeric
                matrix = new Code128Writer().encode(barcodeValue, BarcodeFormat.CODE_128, width, height, hints);
            }

            return MatrixToImageWriter.toBufferedImage(matrix);
        } catch (Exception e) {
            log.error("renderToBufferedImage failed for '{}': {}", barcodeValue, e.getMessage());
            return null;
        }
    }

    /**
     * Render barcode to a PNG byte array (for database storage or file export).
     */
    public static byte[] renderToPngBytes(String barcodeValue, int width, int height) {
        try {
            BufferedImage bi = renderToBufferedImage(barcodeValue, width, height);
            if (bi == null) return null;
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(bi, "PNG", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            log.error("renderToPngBytes failed", e);
            return null;
        }
    }

    // ── Batch operations ───────────────────────────────────────────────────────

    /**
     * Scan all products in the database and assign barcodes to any that are missing one.
     * Called on first startup and after bulk imports.
     *
     * @return count of barcodes generated
     */
    public static int assignMissingBarcodes() {
        int count = 0;
        String selectSql = "SELECT id, barcode FROM products WHERE is_active = TRUE AND (barcode IS NULL OR barcode = '')";
        String updateSql = "UPDATE products SET barcode = ?, updated_at = NOW() WHERE id = ?";

        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement sel = c.prepareStatement(selectSql);
             ResultSet rs = sel.executeQuery()) {

            try (PreparedStatement upd = c.prepareStatement(updateSql)) {
                while (rs.next()) {
                    String id      = rs.getString("id");
                    UUID   pid     = UUID.fromString(id);
                    String newCode = generateUniqueEAN13();
                    upd.setString(1, newCode);
                    upd.setObject(2, pid);
                    upd.executeUpdate();
                    count++;
                    log.debug("Assigned barcode {} to product {}", newCode, pid);
                }
            }
        } catch (Exception e) {
            log.error("assignMissingBarcodes failed", e);
        }

        if (count > 0) {
            log.info("Assigned {} missing barcodes", count);
        }
        return count;
    }

    /**
     * Get all products with their barcodes (for label printing).
     */
    public static java.util.List<BarcodeEntry> getAllProductBarcodes() {
        java.util.List<BarcodeEntry> list = new java.util.ArrayList<>();
        String sql = "SELECT id, name, code, barcode, selling_price FROM products WHERE is_active = TRUE ORDER BY name";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                BarcodeEntry entry = new BarcodeEntry();
                entry.productId   = UUID.fromString(rs.getString("id"));
                entry.productName = rs.getString("name");
                entry.productCode = rs.getString("code");
                entry.barcode     = rs.getString("barcode");
                entry.price       = rs.getBigDecimal("selling_price");
                list.add(entry);
            }
        } catch (Exception e) {
            log.error("getAllProductBarcodes failed", e);
        }
        return list;
    }

    // ── Internal helpers ───────────────────────────────────────────────────────

    private static void persistBarcode(UUID productId, String barcode) {
        String sql = "UPDATE products SET barcode = ?, updated_at = NOW() WHERE id = ?";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, barcode);
            ps.setObject(2, productId);
            ps.executeUpdate();
        } catch (Exception e) {
            log.error("Failed to persist barcode {} for product {}", barcode, productId, e);
        }
    }

    private static boolean barcodeExists(String barcode) {
        String sql = "SELECT 1 FROM products WHERE barcode = ? LIMIT 1";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, barcode);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isNumericOnly(String s) {
        return s != null && s.matches("\\d+");
    }

    // ── Data classes ───────────────────────────────────────────────────────────

    public static class BarcodeEntry {
        public UUID   productId;
        public String productName;
        public String productCode;
        public String barcode;
        public java.math.BigDecimal price;
    }
}
