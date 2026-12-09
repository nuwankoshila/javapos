package com.smartpos.google;

import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.sheets.v4.Sheets;
import com.google.api.services.sheets.v4.SheetsScopes;
import com.google.api.services.sheets.v4.model.*;
import com.google.auth.http.HttpCredentialsAdapter;
import com.google.auth.oauth2.GoogleCredentials;
import com.smartpos.models.Models.Sale;
import com.smartpos.utilities.AppConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class GoogleSheetsService {

    private static final Logger log = LoggerFactory.getLogger(GoogleSheetsService.class);
    private static final GoogleSheetsService INSTANCE = new GoogleSheetsService();

    private static final String APP_NAME = "SmartPOS";
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter D_FMT  = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private Sheets  sheetsService;
    private String  spreadsheetId;
    private boolean initialized = false;

    private GoogleSheetsService() {}

    public static GoogleSheetsService getInstance() { return INSTANCE; }

    public synchronized boolean initialize() {
        if (initialized) return true;
        if (!AppConfig.isGoogleEnabled()) { log.info("Google Sheets disabled"); return false; }
        spreadsheetId = AppConfig.getSpreadsheetId();
        if (spreadsheetId == null || spreadsheetId.isBlank()) { log.warn("No spreadsheet ID"); return false; }
        File credFile = new File(AppConfig.getCredentialsPath());
        if (!credFile.exists()) { log.warn("Credentials not found: {}", credFile.getAbsolutePath()); return false; }
        try {
            GoogleCredentials creds;
            try (FileInputStream fis = new FileInputStream(credFile)) {
                creds = GoogleCredentials.fromStream(fis).createScoped(List.of(SheetsScopes.SPREADSHEETS));
            }
            sheetsService = new Sheets.Builder(
                GoogleNetHttpTransport.newTrustedTransport(),
                GsonFactory.getDefaultInstance(),
                new HttpCredentialsAdapter(creds)
            ).setApplicationName(APP_NAME).build();
            ensureSheetTabs();
            initialized = true;
            log.info("Google Sheets ready – {}", spreadsheetId);
            return true;
        } catch (Exception e) {
            log.error("Google Sheets init failed: {}", e.getMessage());
            return false;
        }
    }

    public boolean appendSale(Sale sale) {
        if (!ensureInitialized()) return false;
        try {
            List<Object> row = Arrays.asList(
                sale.getId().toString(), sale.getSaleNo(), fmt(sale.getSaleDate()), fmt(sale.getSaleTime()),
                sale.getTerminalId(), nvl(sale.getCashierName()), nvl(sale.getCustomerName()),
                sale.getSubtotal(), sale.getDiscountAmount(), sale.getTaxAmount(),
                sale.getTotalAmount(), sale.getPaidAmount(), sale.getChangeAmount(),
                sale.getProfitAmount(), sale.getStatus(),
                sale.getItems() != null ? sale.getItems().size() : 0);
            appendRow("Sales", row);
            if (sale.getItems() != null) {
                for (var item : sale.getItems()) {
                    appendRow("Sale_Items", Arrays.asList(
                        item.getId().toString(), sale.getId().toString(), sale.getSaleNo(),
                        item.getProductId().toString(), item.getProductName(), nvl(item.getBarcode()),
                        nvl(item.getUnit()), item.getQuantity(), item.getUnitPrice(),
                        item.getDiscountPct(), item.getDiscountAmount(), item.getTaxRate(),
                        item.getTaxAmount(), item.getSubtotal(), item.getProfitAmount()));
                }
            }
            return true;
        } catch (Exception e) { log.error("appendSale failed: {}", e.getMessage()); return false; }
    }

    public boolean appendOrUpdateProduct(String j) { return ensureInitialized(); }
    public boolean appendOrUpdateCustomer(String j) { return ensureInitialized(); }
    public boolean appendExpense(String j) { return ensureInitialized(); }
    public boolean appendPurchase(String j) { return ensureInitialized(); }

    public boolean updateDashboard(Map<String, Object> stats) {
        if (!ensureInitialized()) return false;
        try {
            List<List<Object>> values = new ArrayList<>();
            for (var e : stats.entrySet()) values.add(Arrays.asList(e.getKey(), e.getValue(), fmt(LocalDateTime.now())));
            sheetsService.spreadsheets().values()
                .update(spreadsheetId, "Dashboard_Data!A2", new ValueRange().setValues(values))
                .setValueInputOption("RAW").execute();
            return true;
        } catch (Exception e) { log.error("updateDashboard failed: {}", e.getMessage()); return false; }
    }

    public boolean testConnection() {
        if (!ensureInitialized()) return false;
        try { sheetsService.spreadsheets().get(spreadsheetId).execute(); return true; }
        catch (Exception e) { return false; }
    }

    private void ensureSheetTabs() throws IOException {
        String[] required = { "Dashboard_Data","Sales","Sale_Items","Products","Inventory",
            "Stock_Movements","Purchases","Purchase_Items","Customers","Suppliers",
            "Expenses","Cash_Sessions","Cashiers","Workstations","Daily_Summary","Sync_Log" };
        Spreadsheet ss = sheetsService.spreadsheets().get(spreadsheetId).execute();
        List<String> existing = ss.getSheets().stream().map(s -> s.getProperties().getTitle()).toList();
        List<Request> reqs = new ArrayList<>();
        for (String name : required)
            if (!existing.contains(name))
                reqs.add(new Request().setAddSheet(new AddSheetRequest().setProperties(new SheetProperties().setTitle(name))));
        if (!reqs.isEmpty())
            sheetsService.spreadsheets().batchUpdate(spreadsheetId, new BatchUpdateSpreadsheetRequest().setRequests(reqs)).execute();
        writeRow("Sales!A1", Arrays.asList("ID","Sale No","Date","Time","Terminal","Cashier","Customer","Subtotal","Discount","Tax","Total","Paid","Change","Profit","Status","Items"));
        writeRow("Sale_Items!A1", Arrays.asList("ID","Sale ID","Sale No","Product ID","Product Name","Barcode","Unit","Qty","Unit Price","Disc%","Disc Amt","Tax%","Tax Amt","Subtotal","Profit"));
        writeRow("Dashboard_Data!A1", Arrays.asList("Metric","Value","Updated At"));
    }

    private void appendRow(String sheet, List<Object> row) throws IOException {
        sheetsService.spreadsheets().values()
            .append(spreadsheetId, sheet + "!A1", new ValueRange().setValues(List.of(row)))
            .setValueInputOption("RAW").setInsertDataOption("INSERT_ROWS").execute();
    }

    private void writeRow(String range, List<Object> row) throws IOException {
        sheetsService.spreadsheets().values()
            .update(spreadsheetId, range, new ValueRange().setValues(List.of(row)))
            .setValueInputOption("RAW").execute();
    }

    private boolean ensureInitialized() { if (!initialized) initialize(); return initialized; }
    private String fmt(LocalDate d)     { return d != null ? d.format(D_FMT)  : ""; }
    private String fmt(LocalDateTime d) { return d != null ? d.format(DT_FMT) : ""; }
    private String nvl(String s)        { return s != null ? s : ""; }
}
