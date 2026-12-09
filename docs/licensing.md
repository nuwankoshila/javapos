# SmartPOS – Licensing & Barcode System

## Part 1: Barcode Auto-Generation

### How it works

Every product in SmartPOS must have a scannable barcode. SmartPOS handles this automatically:

| Scenario | Behaviour |
|----------|-----------|
| Product entered **with** a barcode | Original barcode is kept and used for scanning |
| Product entered **without** a barcode | System auto-generates a valid **EAN-13** barcode |
| System-generated barcodes | Prefixed with `200` (private-use EAN range, ISO 15420 compliant) |
| Startup | Scans all products and assigns barcodes to any that are missing one |

### EAN-13 Format
```
200 + 9 random digits + 1 check digit = 13 digits total

Example: 2001234567894
         ↑↑↑ prefix (private range)
            ↑↑↑↑↑↑↑↑↑ random
                     ↑ check digit (calculated)
```

The check digit is computed using the standard EAN-13 Luhn algorithm, making these barcodes valid for all standard barcode scanners.

### Barcode Manager screen

Navigate to **Inventory → Barcodes** to:
- View all products with their barcodes
- Distinguish **Original** (green) vs **Auto-Generated** (blue) barcodes
- Print individual barcode labels with product name, price, and code
- Batch-print labels for all products or a filtered selection
- Export barcode images as PNG files
- Trigger barcode assignment for any missing ones

### Label printing

Label sizes supported:
- **Small** – 38×25mm (shelf tags)
- **Medium** – 57×32mm (standard product labels)
- **Large** – 90×29mm (box labels)

Each label shows (configurable):
- Product name
- Barcode image (scannable)
- Barcode number
- Product code
- Selling price

### Barcode scanning in POS

The POS search field accepts:
- Product name (fuzzy search)
- Product code
- **Any barcode** (original or auto-generated) – detected automatically when 8–13 digits are entered

---

## Part 2: Licensing System

### License file location

```
config/
├── smartpos.lic    ← AES-256-GCM encrypted license payload
└── .trial          ← AES-256-GCM encrypted trial start date
```

Both files are encrypted. Opening them in a text editor shows only binary data.

### Trial period

- **7 days** from first run
- Trial state is encrypted and machine-tied to prevent date rollback
- Shows trial banner with days remaining in POS header
- After expiry, the activation screen is shown before login
- Trial limited to **1 terminal**

### License editions

| Edition | Key Prefix | Terminals | Type |
|---------|-----------|-----------|------|
| Starter | `SPOS-1...` | 1 | 1-year subscription |
| Professional | `SPOS-2...` | 5 | Perpetual |
| Enterprise | `SPOS-3...` | Unlimited | Perpetual |

### Serial key format

```
SPOS-XXXX-XXXX-XXXX-CCCC

Where:
  SPOS = SmartPOS prefix
  X    = Random hex digit (A-F, 0-9)
  CCCC = 4-char HMAC-SHA256 checksum

Example:
  SPOS-2A4F-B3C8-D7E1-9F2A
        ↑ Edition digit: 2 = Professional
```

### Key security

1. **Format check** – 20 hex chars in 4 groups after `SPOS-`
2. **Checksum verification** – HMAC-SHA256 of the key body using the master secret
3. **Hardware fingerprint** – SHA-256 of MAC addresses + OS info
4. **License file encryption** – AES-256-GCM with key derived from `SHA-256(MASTER_SECRET + fingerprint)`
5. **Signature verification** – SHA-256(serialKey + fingerprint + licensedTo + MASTER_SECRET) stored inside the encrypted payload

### Activation flow

```
Customer receives serial key
         ↓
SmartPOS launches → trial/activation screen
         ↓
Customer enters: serial key + name + email
         ↓
System validates key format and checksum
         ↓
System computes hardware fingerprint
         ↓
Builds license JSON payload with fingerprint + signature
         ↓
Encrypts payload with AES-256-GCM (key derived from fingerprint)
         ↓
Writes config/smartpos.lic
         ↓
On next start: decrypts, verifies fingerprint + signature → VALID
```

### License transfer

If a customer changes hardware:
1. The old `config/smartpos.lic` will fail fingerprint check
2. Customer contacts support with their **Machine ID** (shown in License screen)
3. Vendor issues a new activation for the new machine
4. Customer deletes old `.lic` and re-activates with the same serial key

### In-app license management

Navigate to **Admin → License** to:
- View current license status and details
- See machine ID (for support)
- Enter a new serial key to upgrade or re-activate
- Revoke the license (for transfers)

---

## Part 3: KeyGen Tool (Vendor Only)

### Building the KeyGen JAR

```bash
mvn clean package -DskipTests
# Output: target/SmartPOS-KeyGen.jar
```

### Running the KeyGen UI

```bash
java --module-path /path/to/javafx-sdk/lib \
     --add-modules javafx.controls,javafx.fxml \
     -jar target/SmartPOS-KeyGen.jar
```

Or with the fat JAR (includes JavaFX for Windows):
```bash
java -jar SmartPOS-KeyGen.jar
```

### Command-line key generation

```bash
java -cp SmartPOS-KeyGen.jar com.smartpos.security.KeyGenerator
```

Interactive prompts:
1. Select edition (1/2/3)
2. Number of keys (1–100)
3. Keys printed to console with validity indicator

### Key validation

Use the **Validate** tab in the KeyGen tool, or:
```bash
# In Java code:
boolean valid = LicenseManager.isValidKeyFormat(key) 
             && LicenseManager.verifyKeyChecksum(key);
```

### Customizing for your build

Before shipping SmartPOS to customers, **change the master secret** in both files:

1. `src/main/java/com/smartpos/security/LicenseManager.java` – line 46:
   ```java
   private static final String MASTER_SECRET = "YOUR_OWN_40+_CHAR_SECRET_HERE";
   ```

2. `src/main/java/com/smartpos/security/KeyGenerator.java` – line 51:
   ```java
   private static final String MASTER_SECRET = "YOUR_OWN_40+_CHAR_SECRET_HERE";
   ```

Both must be **identical**. Use a cryptographically strong random string of 40+ characters.

Generate a good secret:
```bash
# Linux/Mac:
openssl rand -base64 48

# Or use a password manager to generate a 48+ char random string
```

> ⚠️ **Never commit the master secret to a public repository.**
> Keep the KeyGen JAR secure – it generates valid keys for your software.

---

## Troubleshooting

| Problem | Solution |
|---------|----------|
| "License not valid for this machine" | Hardware changed; contact support with Machine ID |
| Trial file corrupted | Delete `config/.trial`; trial restarts (use on new installs only) |
| License file missing after update | Re-activate with the same serial key |
| "Checksum failed" on key entry | Key was mistyped or is forged |
| KeyGen JAR not running | Ensure JavaFX is on module path or use the fat JAR |
