# SmartPOS v1.2 – Complete Retail POS System

Offline-first, multi-cashier retail POS built with JavaFX 21, PostgreSQL, iText PDF, and Google Sheets cloud sync.

## New in v1.2: Dual Billing + Calculator + Universal Print + Barcode Scanner

### Dual Billing Mode POS
- BARCODE MODE: USB HID scanners plug-and-play, serial COM scanners, manual barcode entry
- MANUAL MODE: search by product name/code/SKU, manual code entry when label missing
- Both modes in same transaction — switch freely mid-sale
- Per-item discount in cart, suspend/resume multiple sales

### Embedded Calculator
- Full arithmetic + memory (MC MR M+ M−)
- Qty×Price mode: select product → type qty → Add to Cart
- Change Calculator mode, Discount Calculator mode
- Keyboard numpad support, calculation history

### Universal Printing & PDF (all printers supported)
- 58mm/80mm thermal receipt printing
- A4 branded invoice printing
- Barcode label sheets (multiple per A4)
- PDF export: receipt, invoice, report, barcode labels
- System print dialog shows ALL installed printers
- Reprint from Sales History with one click
- PDF auto-open after save

### Universal Barcode Scanner
- USB HID (keyboard-wedge): zero config, plug and scan
- Serial COM port: configure in Hardware Settings
- Auto-detects scanner vs human typing (< 80ms threshold)
- Formats: EAN-13, EAN-8, Code-128, Code-39, QR, UPC-A, ISBN

## Billing Workflow

Scenario A - Product has barcode label:
  Barcode Mode → scan with USB scanner OR type barcode + Enter

Scenario B - Label missing/forgotten:
  Manual Mode → search by product name OR enter code manually in "Add by Code" field

Scenario C - Mixed transaction:
  Use barcode for some, manual search for others — both work in same sale

## Stack: Java 21, JavaFX, PostgreSQL, SQLite, iText 7, ZXing, jSerialComm, BouncyCastle, HikariCP, Google Sheets API

## Quick Start
1. psql: CREATE USER smartpos_user WITH PASSWORD 'pass'; CREATE DATABASE smartpos OWNER smartpos_user;
2. psql -U smartpos_user -d smartpos -f database/schema.sql
3. Edit config/application.properties
4. mvn clean package -DskipTests
5. java -jar target/SmartPOS-1.0.0.jar
6. Login: admin / admin123 (change immediately)

## License: 7-day trial, run run-keygen.bat for customer keys. See docs/licensing.md
