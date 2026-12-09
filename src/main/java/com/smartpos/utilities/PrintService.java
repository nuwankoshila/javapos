package com.smartpos.utilities;

import com.itextpdf.io.image.ImageDataFactory;
import com.itextpdf.kernel.colors.ColorConstants;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.borders.SolidBorder;
import com.itextpdf.layout.element.*;
import com.itextpdf.layout.properties.HorizontalAlignment;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;
import com.smartpos.models.Models.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.print.*;
import javax.print.attribute.HashPrintRequestAttributeSet;
import javax.print.attribute.PrintRequestAttributeSet;
import javax.print.attribute.standard.*;
import java.awt.*;

import java.awt.image.BufferedImage;
import java.awt.print.*;
import java.io.*;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * PrintService – Universal printing and PDF generation.
 *
 * <p>Supports:
 * <ul>
 *   <li>All Java-compatible printers (thermal, inkjet, laser) via Java Print Service API</li>
 *   <li>Receipt printing (58mm and 80mm thermal rolls)</li>
 *   <li>A4/Letter invoice/report printing</li>
 *   <li>Barcode label printing (various sizes)</li>
 *   <li>PDF export for all document types</li>
 *   <li>Print preview via JavaFX</li>
 * </ul>
 */
public final class PrintService {

    private static final Logger log = LoggerFactory.getLogger(PrintService.class);

    // Thermal receipt widths in mm
    public static final int RECEIPT_58MM  = 58;
    public static final int RECEIPT_80MM  = 80;
    public static final int RECEIPT_A4    = 210;

    private static final DateTimeFormatter RECEIPT_DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final DateTimeFormatter FILE_DT     = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private PrintService() {}

    // ── Printer discovery ──────────────────────────────────────────────────────

    /**
     * List all available print services on this machine.
     */
    public static javax.print.PrintService[] listPrinters() {
        return javax.print.PrintServiceLookup.lookupPrintServices(null, null);
    }

    /**
     * Find the default printer.
     */
    public static javax.print.PrintService getDefaultPrinter() {
        return javax.print.PrintServiceLookup.lookupDefaultPrintService();
    }

    /**
     * Find a printer by name (partial, case-insensitive match).
     */
    public static javax.print.PrintService findPrinterByName(String name) {
        for (javax.print.PrintService ps : listPrinters()) {
            if (ps.getName().toLowerCase().contains(name.toLowerCase())) return ps;
        }
        return getDefaultPrinter();
    }

    // ── Receipt printing ───────────────────────────────────────────────────────

    /**
     * Print a receipt to the default/configured printer.
     * Uses raw text for thermal printers, falls back to graphic rendering.
     *
     * @param sale      completed sale
     * @param printerName  name of target printer (null = default)
     * @param copies    number of copies
     */
    public static void printReceipt(Sale sale, String printerName, int copies) {
        try {
            // Build receipt as PrinterJob graphic (works on all printers)
            PrinterJob job = PrinterJob.getPrinterJob();

            // Select printer
            if (printerName != null && !printerName.isBlank()) {
                for (javax.print.PrintService ps : PrinterJob.lookupPrintServices()) {
                    if (ps.getName().toLowerCase().contains(printerName.toLowerCase())) {
                        job.setPrintService(ps);
                        break;
                    }
                }
            }

            // Set page format for thermal receipt (58mm wide)
            PageFormat pf = job.defaultPage();
            Paper paper   = new Paper();
            // 58mm receipt: 164px @ 72dpi
            double widthPt  = mmToPoints(80); // default 80mm
            double heightPt = mmToPoints(200);
            paper.setSize(widthPt, heightPt);
            paper.setImageableArea(4, 4, widthPt - 8, heightPt - 8);
            pf.setPaper(paper);
            pf.setOrientation(PageFormat.PORTRAIT);

            PageFormat validated = job.validatePage(pf);

            ReceiptPrintable printable = new ReceiptPrintable(sale, (int) widthPt);
            job.setPrintable(printable, validated);
            job.setCopies(copies);

            job.print();
            log.info("Receipt printed: {}", sale.getSaleNo());

        } catch (Exception e) {
            log.error("Receipt print failed", e);
            throw new RuntimeException("Print failed: " + e.getMessage(), e);
        }
    }

    /**
     * Show the system print dialog, then print.
     */
    public static boolean printReceiptWithDialog(Sale sale) {
        try {
            PrinterJob job = PrinterJob.getPrinterJob();
            PageFormat pf  = configureReceiptPageFormat(job);
            job.setPrintable(new ReceiptPrintable(sale, (int) mmToPoints(80)), pf);

            if (job.printDialog()) {
                job.print();
                return true;
            }
            return false;
        } catch (Exception e) {
            log.error("Receipt print dialog failed", e);
            return false;
        }
    }

    // ── PDF generation ─────────────────────────────────────────────────────────

    /**
     * Save a sale receipt as PDF and return the file path.
     */
    public static String saveReceiptAsPdf(Sale sale, String outputDir) {
        new File(outputDir).mkdirs();
        String filename  = "Receipt_" + sale.getSaleNo() + "_" + LocalDateTime.now().format(FILE_DT) + ".pdf";
        String filePath  = outputDir + File.separator + filename;

        try (PdfWriter writer   = new PdfWriter(filePath);
             PdfDocument pdf    = new PdfDocument(writer);
             Document doc       = new Document(pdf, new PageSize((float) mmToPoints(80), (float) mmToPoints(250)))) {

            doc.setMargins(10, 8, 10, 8);
            buildReceiptPdf(doc, sale);
            log.info("Receipt PDF saved: {}", filePath);
            return filePath;

        } catch (Exception e) {
            log.error("PDF save failed", e);
            throw new RuntimeException("PDF save failed: " + e.getMessage(), e);
        }
    }

    /**
     * Save an A4 invoice PDF.
     */
    public static String saveInvoiceAsPdf(Sale sale, String outputDir) {
        new File(outputDir).mkdirs();
        String filename = "Invoice_" + sale.getSaleNo() + "_" + LocalDateTime.now().format(FILE_DT) + ".pdf";
        String filePath = outputDir + File.separator + filename;

        try (PdfWriter writer = new PdfWriter(filePath);
             PdfDocument pdf  = new PdfDocument(writer);
             Document doc     = new Document(pdf, PageSize.A4)) {

            doc.setMargins(36, 36, 36, 36);
            buildInvoicePdf(doc, sale);
            log.info("Invoice PDF saved: {}", filePath);
            return filePath;

        } catch (Exception e) {
            log.error("Invoice PDF save failed", e);
            throw new RuntimeException("Invoice PDF failed: " + e.getMessage(), e);
        }
    }

    /**
     * Save a sales report as PDF.
     */
    public static String saveReportAsPdf(String title, List<String[]> headers,
                                          List<String[]> rows, String outputDir) {
        new File(outputDir).mkdirs();
        String filename = title.replaceAll("[^a-zA-Z0-9]", "_") + "_" +
                          LocalDateTime.now().format(FILE_DT) + ".pdf";
        String filePath = outputDir + File.separator + filename;

        try (PdfWriter writer = new PdfWriter(filePath);
             PdfDocument pdf  = new PdfDocument(writer);
             Document doc     = new Document(pdf, PageSize.A4.rotate())) {

            doc.setMargins(30, 30, 30, 30);

            // Title
            doc.add(new Paragraph(title)
                .setFontSize(18).setBold()
                .setTextAlignment(TextAlignment.CENTER)
                .setMarginBottom(6));

            doc.add(new Paragraph("Generated: " + LocalDateTime.now().format(RECEIPT_DT))
                .setFontSize(9).setFontColor(ColorConstants.GRAY)
                .setTextAlignment(TextAlignment.CENTER).setMarginBottom(16));

            // Table
            if (!headers.isEmpty() && !rows.isEmpty()) {
                float[] colWidths = new float[headers.get(0).length];
                java.util.Arrays.fill(colWidths, 1f);
                Table table = new Table(UnitValue.createPercentArray(colWidths)).useAllAvailableWidth();

                // Header row
                for (String h : headers.get(0)) {
                    table.addHeaderCell(new Cell()
                        .add(new Paragraph(h).setBold().setFontSize(9))
                        .setBackgroundColor(new DeviceRgb(26, 35, 64))
                        .setFontColor(ColorConstants.WHITE)
                        .setPadding(6));
                }

                // Data rows
                for (int r = 0; r < rows.size(); r++) {
                    for (String val : rows.get(r)) {
                        Cell cell = new Cell()
                            .add(new Paragraph(val != null ? val : "").setFontSize(9))
                            .setPadding(5);
                        if (r % 2 == 0) cell.setBackgroundColor(new DeviceRgb(248, 250, 252));
                        table.addCell(cell);
                    }
                }
                doc.add(table);
            }

            log.info("Report PDF saved: {}", filePath);
            return filePath;

        } catch (Exception e) {
            log.error("Report PDF save failed", e);
            throw new RuntimeException("Report PDF failed: " + e.getMessage(), e);
        }
    }

    /**
     * Save barcode label sheet as PDF.
     */
    public static String saveBarcodesPdf(List<BarcodeService.BarcodeEntry> entries,
                                          boolean showPrice, boolean showName,
                                          int columns, String outputDir) {
        new File(outputDir).mkdirs();
        String filename = "Barcodes_" + LocalDateTime.now().format(FILE_DT) + ".pdf";
        String filePath = outputDir + File.separator + filename;

        try (PdfWriter writer = new PdfWriter(filePath);
             PdfDocument pdf  = new PdfDocument(writer);
             Document doc     = new Document(pdf, PageSize.A4)) {

            doc.setMargins(20, 20, 20, 20);
            doc.add(new Paragraph("Barcode Labels – SmartPOS")
                .setBold().setFontSize(14).setTextAlignment(TextAlignment.CENTER)
                .setMarginBottom(12));

            float[] widths = new float[columns];
            java.util.Arrays.fill(widths, 1f);
            Table table = new Table(UnitValue.createPercentArray(widths)).useAllAvailableWidth();
            table.setMarginBottom(0);

            for (BarcodeService.BarcodeEntry entry : entries) {
                if (entry.barcode == null || entry.barcode.isBlank()) continue;

                // Render barcode image
                byte[] pngBytes = BarcodeService.renderToPngBytes(entry.barcode, 280, 90);
                Cell cell = new Cell().setBorder(new SolidBorder(0.5f)).setPadding(6);
                cell.setTextAlignment(TextAlignment.CENTER);

                if (showName) {
                    cell.add(new Paragraph(entry.productName)
                        .setFontSize(7).setBold()
                        .setTextAlignment(TextAlignment.CENTER)
                        .setMaxWidth(UnitValue.createPercentValue(100))
                        .setMarginBottom(2));
                }

                if (pngBytes != null) {
                    com.itextpdf.layout.element.Image img =
                        new com.itextpdf.layout.element.Image(ImageDataFactory.create(pngBytes));
                    img.setWidth(UnitValue.createPercentValue(90));
                    img.setHorizontalAlignment(HorizontalAlignment.CENTER);
                    cell.add(img);
                }

                cell.add(new Paragraph(entry.barcode)
                    .setFontSize(7).setTextAlignment(TextAlignment.CENTER));

                if (showPrice && entry.price != null) {
                    cell.add(new Paragraph(AppConfig.getCurrencySymbol() + " " +
                        String.format("%,.2f", entry.price))
                        .setFontSize(9).setBold()
                        .setTextAlignment(TextAlignment.CENTER));
                }

                table.addCell(cell);
            }

            // Fill remaining cells in last row
            int remaining = columns - (entries.size() % columns);
            if (remaining < columns) {
                for (int i = 0; i < remaining; i++) {
                    table.addCell(new Cell().setBorder(Border.NO_BORDER));
                }
            }

            doc.add(table);
            log.info("Barcode PDF saved: {}", filePath);
            return filePath;

        } catch (Exception e) {
            log.error("Barcode PDF save failed", e);
            throw new RuntimeException("Barcode PDF failed: " + e.getMessage(), e);
        }
    }

    // ── PDF receipt content builder ────────────────────────────────────────────

    private static void buildReceiptPdf(Document doc, Sale sale) throws Exception {
        String shop   = AppConfig.getShopName();
        String addr   = AppConfig.getShopAddress();
        String phone  = AppConfig.getShopPhone();
        String sym    = AppConfig.getCurrencySymbol();

        // Header
        doc.add(centeredBold(shop, 13));
        if (!addr.isBlank())  doc.add(centeredSmall(addr));
        if (!phone.isBlank()) doc.add(centeredSmall("Tel: " + phone));
        doc.add(divider());

        // Sale info
        doc.add(twoColRow("Sale No:", sale.getSaleNo()));
        doc.add(twoColRow("Date:", sale.getSaleTime() != null ? sale.getSaleTime().format(RECEIPT_DT) : ""));
        doc.add(twoColRow("Cashier:", nvl(sale.getCashierName())));
        if (sale.getCustomerName() != null && !sale.getCustomerName().isBlank()) {
            doc.add(twoColRow("Customer:", sale.getCustomerName()));
        }
        doc.add(divider());

        // Items table
        Table items = new Table(new float[]{3f, 1f, 1f, 1.5f}).useAllAvailableWidth();
        items.addHeaderCell(headerCell("Item"));
        items.addHeaderCell(headerCell("Qty").setTextAlignment(TextAlignment.CENTER));
        items.addHeaderCell(headerCell("Price").setTextAlignment(TextAlignment.RIGHT));
        items.addHeaderCell(headerCell("Total").setTextAlignment(TextAlignment.RIGHT));

        if (sale.getItems() != null) {
            for (SaleItem item : sale.getItems()) {
                items.addCell(dataCell(truncate(item.getProductName(), 22)));
                items.addCell(dataCell(fmt0(item.getQuantity())).setTextAlignment(TextAlignment.CENTER));
                items.addCell(dataCell(fmt(item.getUnitPrice())).setTextAlignment(TextAlignment.RIGHT));
                items.addCell(dataCell(fmt(item.getSubtotal())).setTextAlignment(TextAlignment.RIGHT));
            }
        }
        doc.add(items);
        doc.add(divider());

        // Totals
        doc.add(twoColRow("Subtotal:", sym + " " + fmt(sale.getSubtotal())));
        if (sale.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0)
            doc.add(twoColRow("Discount:", "-" + sym + " " + fmt(sale.getDiscountAmount())));
        if (sale.getTaxAmount().compareTo(BigDecimal.ZERO) > 0)
            doc.add(twoColRow("Tax:", sym + " " + fmt(sale.getTaxAmount())));
        doc.add(divider());
        doc.add(twoColRowBold("TOTAL:", sym + " " + fmt(sale.getTotalAmount())));
        doc.add(twoColRow("Paid:", sym + " " + fmt(sale.getPaidAmount())));
        doc.add(twoColRow("Change:", sym + " " + fmt(sale.getChangeAmount())));
        doc.add(divider());

        // Footer
        String footer = AppConfig.getReceiptFooter();
        if (!footer.isBlank()) doc.add(centeredSmall(footer));
        doc.add(centeredSmall("★ Thank you for shopping with us ★"));

        // Barcode of sale number
        byte[] bc = BarcodeService.renderToPngBytes(
            sale.getSaleNo().replaceAll("[^0-9A-Z]", ""), 240, 50);
        if (bc != null) {
            com.itextpdf.layout.element.Image img =
                new com.itextpdf.layout.element.Image(ImageDataFactory.create(bc));
            img.setWidth(UnitValue.createPercentValue(80));
            img.setHorizontalAlignment(HorizontalAlignment.CENTER);
            img.setMarginTop(6);
            doc.add(img);
        }
    }

    private static void buildInvoicePdf(Document doc, Sale sale) throws Exception {
        String sym = AppConfig.getCurrencySymbol();

        // Company header
        doc.add(new Paragraph(AppConfig.getShopName())
            .setFontSize(22).setBold()
            .setFontColor(new DeviceRgb(26, 35, 64)));
        doc.add(new Paragraph(AppConfig.getShopAddress() + " | " + AppConfig.getShopPhone())
            .setFontSize(10).setFontColor(ColorConstants.GRAY).setMarginBottom(20));

        // Invoice title
        Table header = new Table(new float[]{1f, 1f}).useAllAvailableWidth();
        Cell leftCell = new Cell().setBorder(Border.NO_BORDER)
            .add(new Paragraph("INVOICE").setFontSize(28).setBold()
                .setFontColor(new DeviceRgb(41, 128, 185)));
        Cell rightCell = new Cell().setBorder(Border.NO_BORDER)
            .setTextAlignment(TextAlignment.RIGHT)
            .add(new Paragraph("Invoice No: " + sale.getSaleNo()).setFontSize(11).setBold())
            .add(new Paragraph("Date: " + (sale.getSaleTime() != null ? sale.getSaleTime().format(RECEIPT_DT) : ""))
                .setFontSize(10))
            .add(new Paragraph("Cashier: " + nvl(sale.getCashierName())).setFontSize(10));
        header.addCell(leftCell);
        header.addCell(rightCell);
        doc.add(header);
        doc.add(new LineSeparator(new com.itextpdf.kernel.pdf.canvas.draw.SolidLine()).setMarginTop(8).setMarginBottom(16));

        if (sale.getCustomerName() != null && !sale.getCustomerName().isBlank()) {
            doc.add(new Paragraph("Bill To:").setBold().setFontSize(10).setMarginBottom(2));
            doc.add(new Paragraph(sale.getCustomerName()).setFontSize(10).setMarginBottom(16));
        }

        // Items table
        Table tbl = new Table(new float[]{0.5f, 3f, 1f, 1.5f, 1f, 1.5f}).useAllAvailableWidth();
        for (String h : new String[]{"#", "Description", "Qty", "Unit Price", "Disc%", "Total"}) {
            tbl.addHeaderCell(new Cell()
                .add(new Paragraph(h).setBold().setFontSize(10))
                .setBackgroundColor(new DeviceRgb(26, 35, 64))
                .setFontColor(ColorConstants.WHITE).setPadding(8));
        }

        if (sale.getItems() != null) {
            int idx = 1;
            for (SaleItem item : sale.getItems()) {
                boolean alt = idx % 2 == 0;
                com.itextpdf.kernel.colors.Color bg = alt ? new DeviceRgb(248, 250, 252) : ColorConstants.WHITE;
                tbl.addCell(dataCell(String.valueOf(idx++)).setBackgroundColor(bg));
                tbl.addCell(dataCell(item.getProductName()).setBackgroundColor(bg));
                tbl.addCell(dataCell(fmt0(item.getQuantity())).setBackgroundColor(bg).setTextAlignment(TextAlignment.CENTER));
                tbl.addCell(dataCell(sym + " " + fmt(item.getUnitPrice())).setBackgroundColor(bg).setTextAlignment(TextAlignment.RIGHT));
                tbl.addCell(dataCell(fmt(item.getDiscountPct()) + "%").setBackgroundColor(bg).setTextAlignment(TextAlignment.CENTER));
                tbl.addCell(dataCell(sym + " " + fmt(item.getSubtotal())).setBackgroundColor(bg).setTextAlignment(TextAlignment.RIGHT));
            }
        }
        doc.add(tbl);

        // Totals (right-aligned)
        Table totals = new Table(new float[]{3f, 1.5f}).useAllAvailableWidth();
        totals.setHorizontalAlignment(HorizontalAlignment.RIGHT).setWidth(UnitValue.createPercentValue(40));

        addTotalRow(totals, "Subtotal:", sym + " " + fmt(sale.getSubtotal()), false);
        if (sale.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0)
            addTotalRow(totals, "Discount:", "-" + sym + " " + fmt(sale.getDiscountAmount()), false);
        if (sale.getTaxAmount().compareTo(BigDecimal.ZERO) > 0)
            addTotalRow(totals, "Tax:", sym + " " + fmt(sale.getTaxAmount()), false);
        addTotalRow(totals, "TOTAL DUE:", sym + " " + fmt(sale.getTotalAmount()), true);
        doc.add(totals);

        // Footer
        doc.add(new Paragraph("\n" + AppConfig.getReceiptFooter())
            .setFontSize(9).setTextAlignment(TextAlignment.CENTER)
            .setFontColor(ColorConstants.GRAY));
    }

    private static void addTotalRow(Table t, String label, String value, boolean bold) {
        Cell lc = new Cell().add(new Paragraph(label).setFontSize(10))
            .setBorder(Border.NO_BORDER).setTextAlignment(TextAlignment.RIGHT);
        Cell vc = new Cell().add(new Paragraph(value).setFontSize(10))
            .setBorder(Border.NO_BORDER).setTextAlignment(TextAlignment.RIGHT);
        if (bold) { lc.setBold(); vc.setBold(); }
        t.addCell(lc); t.addCell(vc);
    }

    // ── Print to any printer (AWT PrinterJob) ──────────────────────────────────

    /**
     * Print any document with a dialog – works on all Java-supported printers.
     */
    public static boolean printWithDialog(java.awt.print.Printable printable, String jobName) {
        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName(jobName);
        job.setPrintable(printable);
        if (job.printDialog()) {
            try {
                job.print();
                return true;
            } catch (PrinterException e) {
                log.error("Print failed: {}", e.getMessage());
            }
        }
        return false;
    }

    /**
     * Silent print to a named printer (no dialog).
     */
    public static void printSilent(java.awt.print.Printable printable,
                                   String printerName, String jobName, int copies) {
        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName(jobName);
        job.setPrintable(printable);
        job.setCopies(copies);

        if (printerName != null && !printerName.isBlank()) {
            for (javax.print.PrintService ps : PrinterJob.lookupPrintServices()) {
                if (ps.getName().toLowerCase().contains(printerName.toLowerCase())) {
                    try { job.setPrintService(ps); } catch (Exception ignored) {}
                    break;
                }
            }
        }

        try {
            job.print();
        } catch (PrinterException e) {
            log.error("Silent print failed: {}", e.getMessage());
            throw new RuntimeException("Print failed: " + e.getMessage(), e);
        }
    }

    // ── Open PDF/file with system default app ──────────────────────────────────

    /**
     * Open a file with the system's default application (PDF viewer, etc.)
     */
    public static void openWithSystemDefault(String filePath) {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(new File(filePath));
            }
        } catch (Exception e) {
            log.warn("Could not open file with system default: {}", e.getMessage());
        }
    }

    // ── Utility helpers ────────────────────────────────────────────────────────

    private static PageFormat configureReceiptPageFormat(PrinterJob job) {
        PageFormat pf = job.defaultPage();
        Paper paper   = new Paper();
        double w = mmToPoints(80);
        double h = mmToPoints(220);
        paper.setSize(w, h);
        paper.setImageableArea(4, 4, w - 8, h - 8);
        pf.setPaper(paper);
        return job.validatePage(pf);
    }

    private static double mmToPoints(double mm) { return mm * 72.0 / 25.4; }

    private static Paragraph centeredBold(String text, int size) {
        return new Paragraph(text).setBold().setFontSize(size).setTextAlignment(TextAlignment.CENTER);
    }
    private static Paragraph centeredSmall(String text) {
        return new Paragraph(text).setFontSize(8).setTextAlignment(TextAlignment.CENTER).setMarginBottom(1);
    }
    private static Paragraph divider() {
        return new Paragraph("─".repeat(38)).setFontSize(7).setMarginTop(2).setMarginBottom(2);
    }

    private static Table twoColRow(String label, String value) {
        Table t = new Table(new float[]{1.5f, 2f}).useAllAvailableWidth().setMarginBottom(1);
        t.addCell(new Cell().add(new Paragraph(label).setFontSize(8)).setBorder(Border.NO_BORDER));
        t.addCell(new Cell().add(new Paragraph(value).setFontSize(8)).setBorder(Border.NO_BORDER)
            .setTextAlignment(TextAlignment.RIGHT));
        return t;
    }
    private static Table twoColRowBold(String label, String value) {
        Table t = new Table(new float[]{1.5f, 2f}).useAllAvailableWidth().setMarginBottom(1);
        t.addCell(new Cell().add(new Paragraph(label).setFontSize(10).setBold()).setBorder(Border.NO_BORDER));
        t.addCell(new Cell().add(new Paragraph(value).setFontSize(10).setBold()).setBorder(Border.NO_BORDER)
            .setTextAlignment(TextAlignment.RIGHT));
        return t;
    }
    private static Cell headerCell(String text) {
        return new Cell().add(new Paragraph(text).setBold().setFontSize(8))
            .setBackgroundColor(new DeviceRgb(240, 244, 248)).setPadding(4);
    }
    private static Cell dataCell(String text) {
        return new Cell().add(new Paragraph(text != null ? text : "").setFontSize(8)).setPadding(3);
    }

    private static String fmt(BigDecimal v)  { return v != null ? String.format("%,.2f", v) : "0.00"; }
    private static String fmt0(BigDecimal v) { return v != null ? String.format("%,.0f", v) : "0"; }
    private static String nvl(String s)      { return s != null ? s : ""; }
    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max - 1) + "…" : s;
    }

    // ── Inner: Receipt AWT Printable ───────────────────────────────────────────

    /**
     * AWT Printable implementation for receipt printing.
     * Renders the receipt using Java2D – works on ALL printer types including thermal.
     */
    public static class ReceiptPrintable implements java.awt.print.Printable {

        private final Sale sale;
        private final int widthPt;

        public ReceiptPrintable(Sale sale, int widthPt) {
            this.sale    = sale;
            this.widthPt = widthPt;
        }

        @Override
        public int print(Graphics g, PageFormat pf, int pageIndex) {
            if (pageIndex > 0) return NO_SUCH_PAGE;

            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(pf.getImageableX(), pf.getImageableY());

            String sym   = AppConfig.getCurrencySymbol();
            int    x     = 0;
            int    y     = 0;
            int    width = (int) pf.getImageableWidth();
            int    LINE  = 14;

            // Header
            g2.setFont(new Font("Monospaced", Font.BOLD, 11));
            y = drawCentered(g2, AppConfig.getShopName(), x, y += LINE, width);
            g2.setFont(new Font("Monospaced", Font.PLAIN, 8));
            y = drawCentered(g2, AppConfig.getShopAddress(), x, y += LINE, width);
            y = drawCentered(g2, "Tel: " + AppConfig.getShopPhone(), x, y += LINE, width);
            y = drawLine(g2, repeat('-', 42), x, y += LINE);

            // Info
            g2.setFont(new Font("Monospaced", Font.PLAIN, 8));
            y = drawKV(g2, "No:", sale.getSaleNo(), x, y += LINE, width);
            y = drawKV(g2, "Date:", sale.getSaleTime() != null ?
                sale.getSaleTime().format(RECEIPT_DT) : "", x, y += LINE, width);
            y = drawKV(g2, "Cashier:", nvl(sale.getCashierName()), x, y += LINE, width);
            y = drawLine(g2, repeat('-', 42), x, y += LINE);

            // Items header
            g2.setFont(new Font("Monospaced", Font.BOLD, 8));
            y = drawLine(g2, String.format("%-20s %4s %7s %7s", "Item","Qty","Price","Total"), x, y += LINE);
            g2.setFont(new Font("Monospaced", Font.PLAIN, 8));
            y = drawLine(g2, repeat('-', 42), x, y += LINE);

            if (sale.getItems() != null) {
                for (SaleItem item : sale.getItems()) {
                    String name = truncate(item.getProductName(), 20);
                    String line = String.format("%-20s %4s %7s %7s",
                        name,
                        fmt0(item.getQuantity()),
                        fmt(item.getUnitPrice()),
                        fmt(item.getSubtotal()));
                    y = drawLine(g2, line, x, y += LINE);
                }
            }

            y = drawLine(g2, repeat('-', 42), x, y += LINE);

            // Totals
            y = drawKV(g2, "Subtotal:", sym + " " + fmt(sale.getSubtotal()), x, y += LINE, width);
            if (sale.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0)
                y = drawKV(g2, "Discount:", "-" + sym + " " + fmt(sale.getDiscountAmount()), x, y += LINE, width);
            if (sale.getTaxAmount().compareTo(BigDecimal.ZERO) > 0)
                y = drawKV(g2, "Tax:", sym + " " + fmt(sale.getTaxAmount()), x, y += LINE, width);
            y = drawLine(g2, repeat('-', 42), x, y += LINE);

            g2.setFont(new Font("Monospaced", Font.BOLD, 10));
            y = drawKV(g2, "TOTAL:", sym + " " + fmt(sale.getTotalAmount()), x, y += 16, width);
            g2.setFont(new Font("Monospaced", Font.PLAIN, 8));
            y = drawKV(g2, "Paid:", sym + " " + fmt(sale.getPaidAmount()), x, y += LINE, width);
            y = drawKV(g2, "Change:", sym + " " + fmt(sale.getChangeAmount()), x, y += LINE, width);
            y = drawLine(g2, repeat('-', 42), x, y += LINE);

            // Footer
            g2.setFont(new Font("Monospaced", Font.PLAIN, 8));
            String footer = AppConfig.getReceiptFooter();
            if (!footer.isBlank()) y = drawCentered(g2, footer, x, y += LINE, width);
            drawCentered(g2, "** Thank you! **", x, y += LINE, width);

            return PAGE_EXISTS;
        }

        private int drawLine(Graphics2D g, String text, int x, int y) {
            g.drawString(text, x, y);
            return y;
        }
        private int drawCentered(Graphics2D g, String text, int x, int y, int width) {
            if (text == null || text.isBlank()) return y;
            FontMetrics fm = g.getFontMetrics();
            int tw = fm.stringWidth(text);
            g.drawString(text, x + (width - tw) / 2, y);
            return y;
        }
        private int drawKV(Graphics2D g, String k, String v, int x, int y, int width) {
            g.drawString(k, x, y);
            FontMetrics fm = g.getFontMetrics();
            int vw = fm.stringWidth(v);
            g.drawString(v, x + width - vw, y);
            return y;
        }
        private String repeat(char c, int n) {
            return String.valueOf(c).repeat(n);
        }
        private String fmt(BigDecimal v)  { return v != null ? String.format("%,.2f", v) : "0.00"; }
        private String fmt0(BigDecimal v) { return v != null ? String.format("%,.0f", v) : "0"; }
        private String nvl(String s)      { return s != null ? s : ""; }
        private String truncate(String s, int max) {
            if (s == null) return "";
            return s.length() > max ? s.substring(0, max - 1) + "~" : s;
        }
    }
}