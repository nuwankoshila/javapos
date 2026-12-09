package com.smartpos.security;

import org.bouncycastle.jce.provider.BouncyCastleProvider;

import java.security.Security;
import java.util.Random;
import java.util.Scanner;

/**
 * KeyGenerator – Standalone serial key generator for SmartPOS.
 *
 * <p>This tool is meant to be run by the software vendor (you) to generate
 * license keys for customers. It should NOT be distributed with the application.
 *
 * <h2>Usage</h2>
 * <pre>
 *   java -cp SmartPOS.jar com.smartpos.security.KeyGenerator
 * </pre>
 *
 * <h2>Key Format</h2>
 * <pre>
 *   SPOS-{T}{R5}-{R8}-{R8}-{C4}
 *
 *   T    = Edition type: 1=Starter, 2=Professional, 3=Enterprise
 *   R5   = 5 random hex digits
 *   R8   = 8 random hex digits (×2 groups)
 *   C4   = 4-digit HMAC checksum for validation
 * </pre>
 *
 * <h2>Editions</h2>
 * <ul>
 *   <li>Starter     (1) – 1 terminal,  1-year subscription</li>
 *   <li>Professional(2) – 5 terminals, perpetual</li>
 *   <li>Enterprise  (3) – unlimited,   perpetual</li>
 * </ul>
 */
public class KeyGenerator {

    private static final String MASTER_SECRET = "SmartPOS@2024#SecureLicenseMaster!Key$XYZ";
    private static final Random RNG = new Random();

    static {
        Security.addProvider(new BouncyCastleProvider());
    }

    public static void main(String[] args) throws Exception {
        System.out.println("╔══════════════════════════════════════════════╗");
        System.out.println("║      SmartPOS License Key Generator          ║");
        System.out.println("║      (Vendor Tool – Do Not Distribute)       ║");
        System.out.println("╚══════════════════════════════════════════════╝");
        System.out.println();

        Scanner scanner = new Scanner(System.in);

        System.out.println("Select edition:");
        System.out.println("  1 = Starter     (1 terminal, 1-year)");
        System.out.println("  2 = Professional (5 terminals, perpetual)");
        System.out.println("  3 = Enterprise   (unlimited, perpetual)");
        System.out.print("Enter choice [1-3]: ");
        int edition = Integer.parseInt(scanner.nextLine().trim());
        if (edition < 1 || edition > 3) edition = 2;

        System.out.print("How many keys to generate? [1-100]: ");
        int count = Integer.parseInt(scanner.nextLine().trim());
        count = Math.max(1, Math.min(count, 100));

        System.out.println();
        System.out.println("Generated Keys:");
        System.out.println("─".repeat(50));

        for (int i = 0; i < count; i++) {
            String key = generateKey(edition);
            boolean valid = LicenseManager.isValidKeyFormat(key) && LicenseManager.verifyKeyChecksum(key);
            System.out.printf("  %s   [%s]%n", key, valid ? "✓ VALID" : "✗ ERROR");
        }

        System.out.println("─".repeat(50));
        System.out.println("Generated " + count + " key(s).");
        System.out.println();
        System.out.println("IMPORTANT: Keep these keys secure. Each key is validated");
        System.out.println("with a cryptographic checksum and ties to the customer's machine.");
    }

    /**
     * Generate a single valid serial key for the given edition.
     *
     * @param edition 1=Starter, 2=Professional, 3=Enterprise
     * @return formatted key: SPOS-XXXX-XXXX-XXXX-XXXX
     */
    public static String generateKey(int edition) throws Exception {
        char typeChar = (char)('0' + edition);  // '1', '2', or '3'
        String group1 = typeChar + randomHex(3); // e.g. "2A4F"
        String group2 = randomHex(4);
        String group3 = randomHex(4);

        String body   = group1 + group2 + group3;
        String checksum = computeChecksum(body).substring(0, 4).toUpperCase();

        return String.format("SPOS-%s-%s-%s-%s", group1, group2, group3, checksum);
    }

    private static String randomHex(int digits) {
        StringBuilder sb = new StringBuilder();
        String chars = "0123456789ABCDEF";
        for (int i = 0; i < digits; i++) {
            sb.append(chars.charAt(RNG.nextInt(chars.length())));
        }
        return sb.toString();
    }

    private static String computeChecksum(String body) throws Exception {
        byte[] keyBytes = MASTER_SECRET.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] msgBytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(keyBytes, "HmacSHA256"));
        byte[] result = mac.doFinal(msgBytes);
        StringBuilder hex = new StringBuilder();
        for (byte b : result) hex.append(String.format("%02X", b));
        return hex.toString();
    }

    /**
     * Programmatic key generation (for embedding in a vendor portal).
     * Returns a list of keys.
     */
    public static java.util.List<String> generateBatch(int edition, int count) throws Exception {
        java.util.List<String> keys = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) keys.add(generateKey(edition));
        return keys;
    }
}
