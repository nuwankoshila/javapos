package com.smartpos.security;

import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Security;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * LicenseManager – Full software licensing system.
 *
 * <h2>Design</h2>
 * <ul>
 *   <li><b>License file:</b> {@code config/smartpos.lic} – AES-256-GCM encrypted JSON payload</li>
 *   <li><b>Key derivation:</b> SHA-256(MASTER_SECRET + hardware fingerprint) – ties license to machine</li>
 *   <li><b>Trial:</b> 7-day trial starts on first run; trial state stored encrypted in {@code config/.trial}</li>
 *   <li><b>Serial key format:</b> {@code SPOS-XXXX-XXXX-XXXX-XXXX} (20 hex chars in 4 groups)</li>
 *   <li><b>Validation:</b> Serial verified with HMAC-SHA256 checksum embedded in key structure</li>
 * </ul>
 *
 * <h2>License payload (JSON inside encrypted blob)</h2>
 * <pre>
 * {
 *   "serialKey":    "SPOS-XXXX-XXXX-XXXX-XXXX",
 *   "licensedTo":   "Shop Name",
 *   "email":        "owner@email.com",
 *   "edition":      "PROFESSIONAL",
 *   "issuedDate":   "2024-01-01",
 *   "expiryDate":   "2025-01-01",   // null = perpetual
 *   "maxTerminals": 5,
 *   "fingerprint":  "abc123...",
 *   "signature":    "sha256hex..."
 * }
 * </pre>
 */
public final class LicenseManager {

    private static final Logger log = LoggerFactory.getLogger(LicenseManager.class);

    // ── Constants ──────────────────────────────────────────────────────────────

    /** This secret is compiled into the application. Change before shipping. */
    private static final String MASTER_SECRET = "SmartPOS@2024#SecureLicenseMaster!Key$XYZ";

    private static final String LICENSE_FILE  = "config/smartpos.lic";
    private static final String TRIAL_FILE    = "config/.trial";
    private static final int    TRIAL_DAYS    = 7;
    private static final String SERIAL_PREFIX = "SPOS";
    private static final int    GCM_TAG_LEN   = 128;
    private static final int    IV_LEN        = 12;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;

    // Singleton state
    private static LicenseStatus currentStatus;
    private static LicenseInfo   currentInfo;

    static {
        Security.addProvider(new BouncyCastleProvider());
    }

    private LicenseManager() {}

    // ── Public API ─────────────────────────────────────────────────────────────

    public enum LicenseStatus {
        VALID,          // Active paid license
        TRIAL_ACTIVE,   // Within 7-day trial
        TRIAL_EXPIRED,  // Trial ended, no license
        INVALID,        // License file tampered or wrong machine
        NOT_FOUND,      // No license file and trial not started
        EXPIRED         // Paid license past expiry date
    }

    public static class LicenseInfo {
        public LicenseStatus status;
        public String  serialKey;
        public String  licensedTo;
        public String  email;
        public String  edition;
        public LocalDate issuedDate;
        public LocalDate expiryDate;
        public int     maxTerminals;
        public int     trialDaysRemaining;
        public String  errorMessage;
        public boolean isTrial() { return status == LicenseStatus.TRIAL_ACTIVE; }
        public boolean isValid() { return status == LicenseStatus.VALID || status == LicenseStatus.TRIAL_ACTIVE; }
    }

    /**
     * Validate the license on application startup.
     * Returns immediately from cache after first call.
     */
    public static LicenseInfo validate() {
        if (currentInfo != null) return currentInfo;

        LicenseInfo info = new LicenseInfo();
        try {
            // 1. Try to load and decrypt license file
            File licFile = new File(LICENSE_FILE);
            if (licFile.exists()) {
                info = loadAndVerifyLicense(licFile);
            } else {
                // 2. No license → check/start trial
                info = checkTrial();
            }
        } catch (Exception e) {
            log.error("License validation error", e);
            info.status       = LicenseStatus.INVALID;
            info.errorMessage = "License validation failed: " + e.getMessage();
        }

        currentInfo   = info;
        currentStatus = info.status;
        log.info("License status: {} ({})", info.status, nvl(info.licensedTo, "Trial"));
        return info;
    }

    /** Activate with a serial key. Returns updated LicenseInfo. */
    public static LicenseInfo activate(String serialKey, String licensedTo, String email) throws Exception {
        // Validate key structure first
        if (!isValidKeyFormat(serialKey)) throw new Exception("Invalid serial key format.");
        if (!verifyKeyChecksum(serialKey)) throw new Exception("Serial key checksum failed. The key may be invalid or tampered.");

        String fingerprint = getHardwareFingerprint();

        // Build license payload
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("serialKey",    serialKey.toUpperCase().trim());
        payload.put("licensedTo",   licensedTo.trim());
        payload.put("email",        email.trim());
        payload.put("edition",      deriveEdition(serialKey));
        payload.put("issuedDate",   LocalDate.now().format(DATE_FMT));
        payload.put("expiryDate",   deriveExpiry(serialKey));
        payload.put("maxTerminals", deriveMaxTerminals(serialKey));
        payload.put("fingerprint",  fingerprint);
        payload.put("signature",    computeSignature(serialKey, fingerprint, licensedTo));

        String json = mapToJson(payload);

        // Encrypt and write license file
        new File("config").mkdirs();
        byte[] encrypted = encrypt(json, deriveKey(fingerprint));
        Files.write(Paths.get(LICENSE_FILE), encrypted);

        // Invalidate cache
        currentInfo = null;
        return validate();
    }

    /** Revoke/delete the current license (for testing or reinstall). */
    public static void revoke() {
        try {
            Files.deleteIfExists(Paths.get(LICENSE_FILE));
            Files.deleteIfExists(Paths.get(TRIAL_FILE));
            currentInfo = null;
        } catch (Exception e) {
            log.error("Revoke failed", e);
        }
    }

    public static LicenseInfo getCurrentInfo() {
        return currentInfo != null ? currentInfo : validate();
    }

    // ── License loading ────────────────────────────────────────────────────────

    private static LicenseInfo loadAndVerifyLicense(File licFile) throws Exception {
        LicenseInfo info = new LicenseInfo();
        String fingerprint = getHardwareFingerprint();

        byte[] encrypted = Files.readAllBytes(licFile.toPath());
        String json;
        try {
            json = decrypt(encrypted, deriveKey(fingerprint));
        } catch (Exception e) {
            // Wrong machine or tampered file
            info.status       = LicenseStatus.INVALID;
            info.errorMessage = "License is not valid for this machine. Please contact support.";
            return info;
        }

        Map<String, String> payload = jsonToMap(json);

        info.serialKey    = payload.get("serialKey");
        info.licensedTo   = payload.get("licensedTo");
        info.email        = payload.get("email");
        info.edition      = payload.get("edition");
        info.maxTerminals = parseInt(payload.get("maxTerminals"), 1);

        String issuedStr  = payload.get("issuedDate");
        String expiryStr  = payload.get("expiryDate");
        info.issuedDate   = issuedStr != null ? LocalDate.parse(issuedStr, DATE_FMT) : null;
        info.expiryDate   = (expiryStr != null && !expiryStr.isBlank() && !"null".equals(expiryStr))
                            ? LocalDate.parse(expiryStr, DATE_FMT) : null;

        // Verify fingerprint matches
        String storedFp   = payload.get("fingerprint");
        if (!fingerprint.equals(storedFp)) {
            info.status       = LicenseStatus.INVALID;
            info.errorMessage = "License fingerprint mismatch. This license is registered to a different machine.";
            return info;
        }

        // Verify signature
        String storedSig   = payload.get("signature");
        String expectedSig = computeSignature(info.serialKey, fingerprint, info.licensedTo);
        if (!expectedSig.equals(storedSig)) {
            info.status       = LicenseStatus.INVALID;
            info.errorMessage = "License signature verification failed. File may be tampered.";
            return info;
        }

        // Check expiry
        if (info.expiryDate != null && LocalDate.now().isAfter(info.expiryDate)) {
            info.status       = LicenseStatus.EXPIRED;
            info.errorMessage = "Your license expired on " + info.expiryDate.format(DATE_FMT) + ". Please renew.";
            return info;
        }

        info.status = LicenseStatus.VALID;
        return info;
    }

    // ── Trial management ───────────────────────────────────────────────────────

    private static LicenseInfo checkTrial() throws Exception {
        LicenseInfo info = new LicenseInfo();
        File trialFile = new File(TRIAL_FILE);

        if (!trialFile.exists()) {
            // First run – start trial
            startTrial(trialFile);
        }

        // Read trial start date
        byte[] enc = Files.readAllBytes(trialFile.toPath());
        String dateStr;
        try {
            dateStr = decrypt(enc, deriveTrialKey()).trim();
        } catch (Exception e) {
            // Trial file tampered
            info.status       = LicenseStatus.TRIAL_EXPIRED;
            info.errorMessage = "Trial data invalid. Please purchase a license.";
            return info;
        }

        LocalDate trialStart    = LocalDate.parse(dateStr, DATE_FMT);
        LocalDate trialEnd      = trialStart.plusDays(TRIAL_DAYS);
        int       daysRemaining = (int) java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), trialEnd);

        if (LocalDate.now().isAfter(trialEnd)) {
            info.status            = LicenseStatus.TRIAL_EXPIRED;
            info.trialDaysRemaining= 0;
            info.errorMessage      = "Your 7-day trial has expired. Please activate SmartPOS with a valid serial key.";
        } else {
            info.status            = LicenseStatus.TRIAL_ACTIVE;
            info.trialDaysRemaining= Math.max(0, daysRemaining);
            info.licensedTo        = "Trial Version";
            info.edition           = "TRIAL";
            info.maxTerminals      = 1;
        }
        return info;
    }

    private static void startTrial(File trialFile) throws Exception {
        new File("config").mkdirs();
        String dateStr  = LocalDate.now().format(DATE_FMT);
        byte[] encrypted= encrypt(dateStr, deriveTrialKey());
        Files.write(trialFile.toPath(), encrypted);
        log.info("Trial period started: {} (expires {})", dateStr, LocalDate.now().plusDays(TRIAL_DAYS).format(DATE_FMT));
    }

    // ── Crypto utilities ───────────────────────────────────────────────────────

    private static byte[] encrypt(String plaintext, SecretKey key) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding", "BC");
        byte[] iv     = new byte[IV_LEN];
        new SecureRandom().nextBytes(iv);
        GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LEN, iv);
        cipher.init(Cipher.ENCRYPT_MODE, key, spec);
        byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

        // Prepend IV to ciphertext
        byte[] result = new byte[IV_LEN + ciphertext.length];
        System.arraycopy(iv,         0, result, 0,      IV_LEN);
        System.arraycopy(ciphertext, 0, result, IV_LEN, ciphertext.length);
        return result;
    }

    private static String decrypt(byte[] data, SecretKey key) throws Exception {
        if (data.length < IV_LEN + 1) throw new Exception("Invalid encrypted data");
        byte[] iv         = Arrays.copyOfRange(data, 0, IV_LEN);
        byte[] ciphertext = Arrays.copyOfRange(data, IV_LEN, data.length);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding", "BC");
        GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LEN, iv);
        cipher.init(Cipher.DECRYPT_MODE, key, spec);
        byte[] plaintext = cipher.doFinal(ciphertext);
        return new String(plaintext, StandardCharsets.UTF_8);
    }

    /** Derive AES-256 key from hardware fingerprint + master secret. */
    private static SecretKey deriveKey(String fingerprint) throws Exception {
        String combined = MASTER_SECRET + "|" + fingerprint;
        byte[] hash     = MessageDigest.getInstance("SHA-256").digest(
            combined.getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(hash, "AES");
    }

    /** Derive a stable key for the trial file (not machine-tied). */
    private static SecretKey deriveTrialKey() throws Exception {
        // Use a combination of master secret and a machine-specific constant
        String combined = MASTER_SECRET + "|TRIAL|" + getHardwareFingerprint();
        byte[] hash     = MessageDigest.getInstance("SHA-256").digest(
            combined.getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(hash, "AES");
    }

    // ── Hardware fingerprint ───────────────────────────────────────────────────

    /**
     * Compute a hardware fingerprint from MAC addresses and OS info.
     * Deterministic: same machine always produces the same fingerprint.
     */
    public static String getHardwareFingerprint() {
        try {
            StringBuilder sb = new StringBuilder();

            // Collect all non-loopback MAC addresses
            List<String> macs = new ArrayList<>();
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            if (nics != null) {
                while (nics.hasMoreElements()) {
                    NetworkInterface nic = nics.nextElement();
                    byte[] mac = nic.getHardwareAddress();
                    if (mac != null && mac.length == 6) {
                        StringBuilder macStr = new StringBuilder();
                        for (byte b : mac) macStr.append(String.format("%02X", b));
                        macs.add(macStr.toString());
                    }
                }
            }
            Collections.sort(macs); // Deterministic order
            for (String mac : macs) sb.append(mac).append("|");

            // Add OS info (stable per machine)
            sb.append(System.getProperty("os.name", "")).append("|");
            sb.append(System.getProperty("user.name", "")).append("|");

            // Hash it all
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(
                sb.toString().getBytes(StandardCharsets.UTF_8));

            // Return first 32 hex chars
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < Math.min(16, hash.length); i++) {
                hex.append(String.format("%02x", hash[i]));
            }
            return hex.toString();

        } catch (Exception e) {
            log.warn("Could not compute full hardware fingerprint, using fallback");
            return "FALLBACK-" + System.getProperty("user.name", "default").hashCode();
        }
    }

    // ── Serial key validation ──────────────────────────────────────────────────

    /**
     * Validate serial key format: SPOS-XXXX-XXXX-XXXX-XXXX
     */
    public static boolean isValidKeyFormat(String key) {
        if (key == null) return false;
        return key.trim().toUpperCase().matches("SPOS-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}");
    }

    /**
     * Verify the checksum embedded in the serial key.
     * Key structure: SPOS-{TYPE}{RAND6}-{RAND8}-{RAND8}-{CHECK4}
     */
    public static boolean verifyKeyChecksum(String rawKey) {
        try {
            String key = rawKey.trim().toUpperCase();
            String[] parts = key.split("-");
            if (parts.length != 5) return false;

            // Compute HMAC checksum of parts 1-4
            String body    = parts[1] + parts[2] + parts[3];
            String checksum= computeKeyChecksum(body);
            String expected= checksum.substring(0, 4).toUpperCase();
            return expected.equals(parts[4]);
        } catch (Exception e) {
            return false;
        }
    }

    private static String computeKeyChecksum(String body) throws Exception {
        byte[] keyBytes = MASTER_SECRET.getBytes(StandardCharsets.UTF_8);
        byte[] msgBytes = body.getBytes(StandardCharsets.UTF_8);
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(keyBytes, "HmacSHA256"));
        byte[] result = mac.doFinal(msgBytes);
        StringBuilder hex = new StringBuilder();
        for (byte b : result) hex.append(String.format("%02X", b));
        return hex.toString();
    }

    private static String computeSignature(String serialKey, String fingerprint, String licensedTo) throws Exception {
        String data = serialKey + "|" + fingerprint + "|" + licensedTo + "|" + MASTER_SECRET;
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(data.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : hash) hex.append(String.format("%02x", b));
        return hex.toString();
    }

    // ── Key decoding ───────────────────────────────────────────────────────────

    private static String deriveEdition(String key) {
        try {
            char type = key.toUpperCase().charAt(5); // First char after SPOS-
            return switch (type) {
                case '1' -> "STARTER";
                case '2' -> "PROFESSIONAL";
                case '3' -> "ENTERPRISE";
                default  -> "PROFESSIONAL";
            };
        } catch (Exception e) { return "PROFESSIONAL"; }
    }

    private static String deriveExpiry(String key) {
        try {
            char type = key.toUpperCase().charAt(5);
            return switch (type) {
                case '1' -> LocalDate.now().plusYears(1).format(DATE_FMT);  // 1-year subscription
                case '2' -> null;                                            // Perpetual
                case '3' -> null;                                            // Perpetual Enterprise
                default  -> null;
            };
        } catch (Exception e) { return null; }
    }

    private static int deriveMaxTerminals(String key) {
        try {
            char type = key.toUpperCase().charAt(5);
            return switch (type) {
                case '1' -> 1;
                case '2' -> 5;
                case '3' -> 999;
                default  -> 5;
            };
        } catch (Exception e) { return 5; }
    }

    // ── Minimal JSON helpers (no external dependency) ──────────────────────────

    private static String mapToJson(Map<String, Object> map) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (!first) sb.append(",");
            sb.append("\"").append(e.getKey()).append("\":");
            Object v = e.getValue();
            if (v == null)                    sb.append("null");
            else if (v instanceof Number)     sb.append(v);
            else                              sb.append("\"").append(escape(v.toString())).append("\"");
            first = false;
        }
        return sb.append("}").toString();
    }

    private static Map<String, String> jsonToMap(String json) {
        Map<String, String> map = new LinkedHashMap<>();
        json = json.trim();
        if (json.startsWith("{")) json = json.substring(1);
        if (json.endsWith("}"))   json = json.substring(0, json.length()-1);

        // Simple key-value parser (not full JSON – sufficient for our payload)
        String[] tokens = json.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
        for (String token : tokens) {
            String[] kv = token.split(":(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)", 2);
            if (kv.length == 2) {
                String k = kv[0].trim().replaceAll("^\"|\"$", "");
                String v = kv[1].trim().replaceAll("^\"|\"$", "");
                if ("null".equals(v)) v = null;
                map.put(k, v);
            }
        }
        return map;
    }

    private static String escape(String s) {
        return s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r");
    }

    private static int parseInt(String s, int def) {
        try { return Integer.parseInt(s); } catch (Exception e) { return def; }
    }

    private static String nvl(String s, String def) { return s != null ? s : def; }
}
