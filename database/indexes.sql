-- ============================================================
-- SmartPOS – Additional Performance Indexes
-- ============================================================

-- Sales performance indexes
CREATE INDEX IF NOT EXISTS idx_sales_date_status ON sales(sale_date, status);
CREATE INDEX IF NOT EXISTS idx_sales_cashier_date ON sales(cashier_id, sale_date);
CREATE INDEX IF NOT EXISTS idx_sales_total ON sales(total_amount);

-- Sale items for top-products reporting
CREATE INDEX IF NOT EXISTS idx_sale_items_sale ON sale_items(sale_id);
CREATE INDEX IF NOT EXISTS idx_sale_items_product ON sale_items(product_id);
CREATE INDEX IF NOT EXISTS idx_sale_items_product_name ON sale_items(product_name);

-- Products
CREATE INDEX IF NOT EXISTS idx_products_active ON products(is_active);
CREATE INDEX IF NOT EXISTS idx_products_stock_active ON products(stock_quantity, is_active) WHERE track_stock=TRUE;

-- Stock movements
CREATE INDEX IF NOT EXISTS idx_stock_movements_created_product ON stock_movements(created_at, product_id);

-- Sync queue performance
CREATE INDEX IF NOT EXISTS idx_sync_queue_pending ON sync_queue(status, created_at) WHERE status='PENDING';
CREATE INDEX IF NOT EXISTS idx_sync_queue_entity_status ON sync_queue(entity_type, status);

-- Expenses
CREATE INDEX IF NOT EXISTS idx_expenses_date ON expenses(expense_date);

-- Cash sessions
CREATE INDEX IF NOT EXISTS idx_cash_sessions_terminal ON cash_sessions(terminal_id, status);

-- Customers
CREATE INDEX IF NOT EXISTS idx_customers_name ON customers(LOWER(name));
CREATE INDEX IF NOT EXISTS idx_customers_phone ON customers(phone);

-- Users
CREATE INDEX IF NOT EXISTS idx_users_username ON users(LOWER(username));
CREATE INDEX IF NOT EXISTS idx_users_active ON users(is_active);

ANALYZE;
