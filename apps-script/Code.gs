/**
 * SmartPOS – Google Apps Script Mobile Dashboard
 *
 * Deploy this as a Web App:
 *   Extensions → Apps Script → Deploy → New Deployment → Web App
 *   - Execute as: Me
 *   - Who has access: (set to your preference, e.g. Only myself or specific users)
 *
 * The JavaFX app writes data to Google Sheets via the Sheets API.
 * This script reads from those sheets to serve the mobile dashboard.
 */

// ── Configuration ──────────────────────────────────────────────────────────────

const CONFIG = {
  // The spreadsheet ID is baked into the script's container spreadsheet
  // No need to hardcode it — SpreadsheetApp.getActiveSpreadsheet() gets it
  SHEET_NAMES: {
    DASHBOARD:    'Dashboard_Data',
    SALES:        'Sales',
    SALE_ITEMS:   'Sale_Items',
    PRODUCTS:     'Products',
    INVENTORY:    'Inventory',
    EXPENSES:     'Expenses',
    CASH:         'Cash_Sessions',
    DAILY:        'Daily_Summary',
  },
  LOW_STOCK_THRESHOLD: 10,
  CURRENCY_SYMBOL: 'Rs.',
  SHOP_NAME: PropertiesService.getScriptProperties().getProperty('SHOP_NAME') || 'SmartPOS Shop',
};

// ── Web App Entry Point ────────────────────────────────────────────────────────

function doGet(e) {
  const page   = (e && e.parameter && e.parameter.page) ? e.parameter.page : 'dashboard';
  const output = HtmlService.createTemplateFromFile('Dashboard');
  output.page = page;
  return output.evaluate()
    .setTitle('SmartPOS Dashboard')
    .addMetaTag('viewport', 'width=device-width, initial-scale=1')
    .setXFrameOptionsMode(HtmlService.XFrameOptionsMode.ALLOWALL);
}

function include(filename) {
  return HtmlService.createHtmlOutputFromFile(filename).getContent();
}

// ── Data API Functions (called from client-side JS) ───────────────────────────

/**
 * Get all dashboard KPIs in one call.
 */
function getDashboardData() {
  try {
    const ss         = SpreadsheetApp.getActiveSpreadsheet();
    const salesSheet = ss.getSheetByName(CONFIG.SHEET_NAMES.SALES);
    const prodSheet  = ss.getSheetByName(CONFIG.SHEET_NAMES.PRODUCTS);

    const today      = Utilities.formatDate(new Date(), Session.getScriptTimeZone(), 'yyyy-MM-dd');

    // ── Today's sales ──────────────────────────────────────────────────────────
    let todaySales = 0, todayProfit = 0, todayTransactions = 0;
    if (salesSheet && salesSheet.getLastRow() > 1) {
      const salesData = salesSheet.getDataRange().getValues();
      for (let i = 1; i < salesData.length; i++) {
        const row    = salesData[i];
        const date   = row[2]  ? String(row[2]).substring(0, 10) : '';
        const total  = parseFloat(row[10]) || 0;
        const profit = parseFloat(row[13]) || 0;
        const status = String(row[14]);
        if (date === today && status === 'COMPLETED') {
          todaySales       += total;
          todayProfit      += profit;
          todayTransactions++;
        }
      }
    }

    // ── Products & stock ───────────────────────────────────────────────────────
    let totalProducts = 0, lowStock = 0, outOfStock = 0, totalStockValue = 0;
    if (prodSheet && prodSheet.getLastRow() > 1) {
      const prodData = prodSheet.getDataRange().getValues();
      for (let i = 1; i < prodData.length; i++) {
        const row   = prodData[i];
        const qty   = parseFloat(row[8])  || 0;
        const cost  = parseFloat(row[6])  || 0;
        const minQty= parseFloat(row[9])  || CONFIG.LOW_STOCK_THRESHOLD;
        const active= String(row[11]);
        if (active === 'true' || active === '1' || active === 'TRUE') {
          totalProducts++;
          totalStockValue += qty * cost;
          if (qty <= 0) outOfStock++;
          else if (qty <= minQty) lowStock++;
        }
      }
    }

    const avgSale = todayTransactions > 0 ? (todaySales / todayTransactions) : 0;

    return {
      success: true,
      shopName: CONFIG.SHOP_NAME,
      currency: CONFIG.CURRENCY_SYMBOL,
      todaySales:        todaySales.toFixed(2),
      todayProfit:       todayProfit.toFixed(2),
      todayTransactions: todayTransactions,
      avgSaleValue:      avgSale.toFixed(2),
      totalProducts:     totalProducts,
      lowStockProducts:  lowStock,
      outOfStockProducts: outOfStock,
      totalStockValue:   totalStockValue.toFixed(2),
      updatedAt:         new Date().toISOString(),
    };
  } catch (err) {
    return { success: false, error: err.message };
  }
}

/**
 * Get sales for a date range (YYYY-MM-DD strings).
 */
function getSalesData(fromDate, toDate) {
  try {
    const ss         = SpreadsheetApp.getActiveSpreadsheet();
    const salesSheet = ss.getSheetByName(CONFIG.SHEET_NAMES.SALES);
    if (!salesSheet || salesSheet.getLastRow() < 2) return { success: true, sales: [] };

    const rows = salesSheet.getDataRange().getValues();
    const header = rows[0];
    const sales  = [];

    for (let i = 1; i < rows.length; i++) {
      const row  = rows[i];
      const date = row[2] ? String(row[2]).substring(0, 10) : '';
      if (date >= fromDate && date <= toDate && String(row[14]) === 'COMPLETED') {
        sales.push({
          id:         row[0],
          saleNo:     row[1],
          date:       row[2],
          time:       row[3],
          terminal:   row[4],
          cashier:    row[5],
          customer:   row[6],
          subtotal:   parseFloat(row[7])  || 0,
          discount:   parseFloat(row[8])  || 0,
          tax:        parseFloat(row[9])  || 0,
          total:      parseFloat(row[10]) || 0,
          paid:       parseFloat(row[11]) || 0,
          change:     parseFloat(row[12]) || 0,
          profit:     parseFloat(row[13]) || 0,
          status:     row[14],
          itemCount:  row[15],
        });
      }
    }
    return { success: true, sales: sales };
  } catch (err) {
    return { success: false, error: err.message };
  }
}

/**
 * Get top selling products for a date range.
 */
function getTopProducts(fromDate, toDate, limit) {
  try {
    limit = limit || 10;
    const ss        = SpreadsheetApp.getActiveSpreadsheet();
    const itemSheet = ss.getSheetByName(CONFIG.SHEET_NAMES.SALE_ITEMS);
    const salesSheet= ss.getSheetByName(CONFIG.SHEET_NAMES.SALES);
    if (!itemSheet || itemSheet.getLastRow() < 2) return { success: true, products: [] };

    // Build a set of qualifying sale IDs
    const qualifyingIds = new Set();
    if (salesSheet && salesSheet.getLastRow() > 1) {
      const sRows = salesSheet.getDataRange().getValues();
      for (let i = 1; i < sRows.length; i++) {
        const date = String(sRows[i][2]).substring(0, 10);
        if (date >= fromDate && date <= toDate && String(sRows[i][14]) === 'COMPLETED') {
          qualifyingIds.add(String(sRows[i][0]));
        }
      }
    }

    // Aggregate by product name
    const productMap = {};
    const iRows = itemSheet.getDataRange().getValues();
    for (let i = 1; i < iRows.length; i++) {
      const row    = iRows[i];
      const saleId = String(row[1]);
      if (!qualifyingIds.has(saleId)) continue;
      const name = String(row[4]);
      const qty  = parseFloat(row[7]) || 0;
      const sub  = parseFloat(row[13]) || 0;
      if (!productMap[name]) productMap[name] = { name, qty: 0, revenue: 0 };
      productMap[name].qty     += qty;
      productMap[name].revenue += sub;
    }

    const products = Object.values(productMap)
      .sort((a, b) => b.qty - a.qty)
      .slice(0, limit)
      .map(p => ({ ...p, qty: p.qty.toFixed(0), revenue: p.revenue.toFixed(2) }));

    return { success: true, products };
  } catch (err) {
    return { success: false, error: err.message };
  }
}

/**
 * Get daily summary chart data for the last N days.
 */
function getDailySummary(days) {
  days = days || 7;
  try {
    const ss         = SpreadsheetApp.getActiveSpreadsheet();
    const salesSheet = ss.getSheetByName(CONFIG.SHEET_NAMES.SALES);
    if (!salesSheet || salesSheet.getLastRow() < 2) return { success: true, days: [] };

    const tz    = Session.getScriptTimeZone();
    const today = new Date();
    const result= [];

    for (let d = days - 1; d >= 0; d--) {
      const dt   = new Date(today);
      dt.setDate(today.getDate() - d);
      const dateStr = Utilities.formatDate(dt, tz, 'yyyy-MM-dd');
      const label   = Utilities.formatDate(dt, tz, 'MM/dd');

      let sales = 0, profit = 0, count = 0;
      const rows = salesSheet.getDataRange().getValues();
      for (let i = 1; i < rows.length; i++) {
        const row = rows[i];
        const rowDate = String(row[2]).substring(0, 10);
        if (rowDate === dateStr && String(row[14]) === 'COMPLETED') {
          sales  += parseFloat(row[10]) || 0;
          profit += parseFloat(row[13]) || 0;
          count++;
        }
      }
      result.push({ date: dateStr, label, sales: sales.toFixed(2), profit: profit.toFixed(2), count });
    }

    return { success: true, days: result };
  } catch (err) {
    return { success: false, error: err.message };
  }
}

/**
 * Get inventory (low stock) report.
 */
function getInventoryReport() {
  try {
    const ss        = SpreadsheetApp.getActiveSpreadsheet();
    const prodSheet = ss.getSheetByName(CONFIG.SHEET_NAMES.PRODUCTS);
    if (!prodSheet || prodSheet.getLastRow() < 2) return { success: true, products: [] };

    const rows = prodSheet.getDataRange().getValues();
    const products = [];

    for (let i = 1; i < rows.length; i++) {
      const row    = rows[i];
      const qty    = parseFloat(row[8]) || 0;
      const minQty = parseFloat(row[9]) || CONFIG.LOW_STOCK_THRESHOLD;
      const active = String(row[11]);
      if (active !== 'true' && active !== '1' && active !== 'TRUE') continue;

      let status = 'IN_STOCK';
      if (qty <= 0)      status = 'OUT_OF_STOCK';
      else if (qty <= minQty) status = 'LOW_STOCK';

      products.push({
        id:          row[0],
        code:        row[1],
        barcode:     row[2],
        name:        row[3],
        category:    row[4],
        unit:        row[5],
        buyPrice:    parseFloat(row[6]) || 0,
        sellPrice:   parseFloat(row[7]) || 0,
        stock:       qty,
        minStock:    minQty,
        status:      status,
        stockValue:  (qty * (parseFloat(row[6]) || 0)).toFixed(2),
        updated:     row[11],
      });
    }

    products.sort((a, b) => {
      const o = { OUT_OF_STOCK: 0, LOW_STOCK: 1, IN_STOCK: 2 };
      return (o[a.status] || 3) - (o[b.status] || 3);
    });

    return { success: true, products };
  } catch (err) {
    return { success: false, error: err.message };
  }
}

/**
 * Get cashier performance report.
 */
function getCashierReport(fromDate, toDate) {
  try {
    const ss         = SpreadsheetApp.getActiveSpreadsheet();
    const salesSheet = ss.getSheetByName(CONFIG.SHEET_NAMES.SALES);
    if (!salesSheet || salesSheet.getLastRow() < 2) return { success: true, cashiers: [] };

    const rows = salesSheet.getDataRange().getValues();
    const cashierMap = {};

    for (let i = 1; i < rows.length; i++) {
      const row    = rows[i];
      const date   = String(row[2]).substring(0, 10);
      if (date < fromDate || date > toDate) continue;
      if (String(row[14]) !== 'COMPLETED') continue;

      const cashier = String(row[5]) || 'Unknown';
      if (!cashierMap[cashier]) cashierMap[cashier] = { cashier, sales: 0, profit: 0, count: 0 };
      cashierMap[cashier].sales  += parseFloat(row[10]) || 0;
      cashierMap[cashier].profit += parseFloat(row[13]) || 0;
      cashierMap[cashier].count++;
    }

    const cashiers = Object.values(cashierMap)
      .sort((a, b) => b.sales - a.sales)
      .map(c => ({
        ...c,
        sales:  c.sales.toFixed(2),
        profit: c.profit.toFixed(2),
        avg:    c.count > 0 ? (c.sales / c.count).toFixed(2) : '0.00',
      }));

    return { success: true, cashiers };
  } catch (err) {
    return { success: false, error: err.message };
  }
}
