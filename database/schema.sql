-- ============================================================
-- SmartPOS PostgreSQL Database Schema
-- ============================================================

-- Enable UUID extension
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- ============================================================
-- ROLES & USERS
-- ============================================================

CREATE TABLE roles (
    id          SERIAL PRIMARY KEY,
    name        VARCHAR(50) UNIQUE NOT NULL,
    description TEXT,
    created_at  TIMESTAMP DEFAULT NOW()
);

INSERT INTO roles (name, description) VALUES
    ('ADMIN',   'Full system access'),
    ('MANAGER', 'Inventory, purchases, reports, monitoring'),
    ('CASHIER', 'POS operations only');

CREATE TABLE users (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    username        VARCHAR(50) UNIQUE NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    full_name       VARCHAR(100) NOT NULL,
    email           VARCHAR(100),
    phone           VARCHAR(20),
    role_id         INTEGER REFERENCES roles(id),
    is_active       BOOLEAN DEFAULT TRUE,
    pin             VARCHAR(10),
    last_login      TIMESTAMP,
    login_attempts  INTEGER DEFAULT 0,
    locked_until    TIMESTAMP,
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW(),
    created_by      UUID REFERENCES users(id),
    sync_id         UUID DEFAULT uuid_generate_v4(),
    synced_at       TIMESTAMP
);

-- Default admin user (password: admin123 — change immediately)
INSERT INTO users (username, password_hash, full_name, role_id)
VALUES ('admin', '$2a$12$LxGPEK8nmOqJ1LbJ2Ck/0.bwnDxE1JerV4PX2p8XT2dNJYJiJvNDa', 'Administrator', 1);

-- ============================================================
-- WORKSTATIONS
-- ============================================================

CREATE TABLE workstations (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    terminal_id     VARCHAR(50) UNIQUE NOT NULL,
    name            VARCHAR(100) NOT NULL,
    description     TEXT,
    ip_address      VARCHAR(45),
    mac_address     VARCHAR(17),
    is_active       BOOLEAN DEFAULT TRUE,
    is_online       BOOLEAN DEFAULT FALSE,
    last_seen       TIMESTAMP,
    created_at      TIMESTAMP DEFAULT NOW(),
    sync_id         UUID DEFAULT uuid_generate_v4(),
    synced_at       TIMESTAMP
);

INSERT INTO workstations (terminal_id, name, description)
VALUES ('TERMINAL-01', 'Main Counter', 'Primary cashier workstation');

-- ============================================================
-- CATEGORIES
-- ============================================================

CREATE TABLE categories (
    id          SERIAL PRIMARY KEY,
    name        VARCHAR(100) UNIQUE NOT NULL,
    description TEXT,
    color       VARCHAR(7) DEFAULT '#3498DB',
    icon        VARCHAR(50),
    is_active   BOOLEAN DEFAULT TRUE,
    sort_order  INTEGER DEFAULT 0,
    parent_id   INTEGER REFERENCES categories(id),
    created_at  TIMESTAMP DEFAULT NOW(),
    updated_at  TIMESTAMP DEFAULT NOW(),
    sync_id     UUID DEFAULT uuid_generate_v4(),
    synced_at   TIMESTAMP
);

INSERT INTO categories (name, color) VALUES
    ('General',     '#3498DB'),
    ('Food',        '#2ECC71'),
    ('Beverages',   '#E74C3C'),
    ('Household',   '#9B59B6'),
    ('Electronics', '#F39C12'),
    ('Clothing',    '#1ABC9C');

-- ============================================================
-- SUPPLIERS
-- ============================================================

CREATE TABLE suppliers (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name            VARCHAR(150) NOT NULL,
    contact_person  VARCHAR(100),
    email           VARCHAR(100),
    phone           VARCHAR(20),
    phone2          VARCHAR(20),
    address         TEXT,
    city            VARCHAR(100),
    tax_number      VARCHAR(50),
    credit_limit    DECIMAL(12,2) DEFAULT 0,
    payment_terms   INTEGER DEFAULT 30,
    is_active       BOOLEAN DEFAULT TRUE,
    notes           TEXT,
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW(),
    sync_id         UUID DEFAULT uuid_generate_v4(),
    synced_at       TIMESTAMP
);

-- ============================================================
-- CUSTOMERS
-- ============================================================

CREATE TABLE customers (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name            VARCHAR(150) NOT NULL,
    email           VARCHAR(100),
    phone           VARCHAR(20),
    phone2          VARCHAR(20),
    address         TEXT,
    city            VARCHAR(100),
    tax_number      VARCHAR(50),
    loyalty_points  INTEGER DEFAULT 0,
    credit_limit    DECIMAL(12,2) DEFAULT 0,
    outstanding_balance DECIMAL(12,2) DEFAULT 0,
    is_active       BOOLEAN DEFAULT TRUE,
    notes           TEXT,
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW(),
    sync_id         UUID DEFAULT uuid_generate_v4(),
    synced_at       TIMESTAMP
);

INSERT INTO customers (name, phone) VALUES ('Walk-in Customer', '');

-- ============================================================
-- PRODUCTS
-- ============================================================

CREATE TABLE products (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name            VARCHAR(200) NOT NULL,
    code            VARCHAR(50) UNIQUE,
    barcode         VARCHAR(100),
    sku             VARCHAR(100),
    category_id     INTEGER REFERENCES categories(id),
    supplier_id     UUID REFERENCES suppliers(id),
    description     TEXT,
    unit            VARCHAR(20) DEFAULT 'pcs',
    purchase_price  DECIMAL(12,2) DEFAULT 0,
    selling_price   DECIMAL(12,2) NOT NULL,
    wholesale_price DECIMAL(12,2),
    tax_rate        DECIMAL(5,2) DEFAULT 0,
    stock_quantity  DECIMAL(12,3) DEFAULT 0,
    min_stock_level DECIMAL(12,3) DEFAULT 0,
    max_stock_level DECIMAL(12,3) DEFAULT 0,
    image_path      TEXT,
    expiry_date     DATE,
    is_active       BOOLEAN DEFAULT TRUE,
    allow_negative_stock BOOLEAN DEFAULT FALSE,
    track_stock     BOOLEAN DEFAULT TRUE,
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW(),
    created_by      UUID REFERENCES users(id),
    sync_id         UUID DEFAULT uuid_generate_v4(),
    synced_at       TIMESTAMP
);

CREATE INDEX idx_products_barcode  ON products(barcode);
CREATE INDEX idx_products_code     ON products(code);
CREATE INDEX idx_products_name     ON products(LOWER(name));
CREATE INDEX idx_products_category ON products(category_id);

-- ============================================================
-- STOCK MOVEMENTS
-- ============================================================

CREATE TABLE stock_movements (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    product_id      UUID NOT NULL REFERENCES products(id),
    movement_type   VARCHAR(30) NOT NULL,
    -- Types: PURCHASE, SALE, ADJUSTMENT, RETURN_IN, RETURN_OUT,
    --        DAMAGE, EXPIRY, OPENING, TRANSFER_IN, TRANSFER_OUT
    reference_type  VARCHAR(30),
    reference_id    UUID,
    reference_no    VARCHAR(50),
    quantity_before DECIMAL(12,3) NOT NULL,
    quantity_change DECIMAL(12,3) NOT NULL,
    quantity_after  DECIMAL(12,3) NOT NULL,
    unit_cost       DECIMAL(12,2),
    notes           TEXT,
    created_at      TIMESTAMP DEFAULT NOW(),
    created_by      UUID REFERENCES users(id),
    workstation_id  UUID REFERENCES workstations(id),
    sync_id         UUID DEFAULT uuid_generate_v4(),
    synced_at       TIMESTAMP
);

CREATE INDEX idx_stock_movements_product   ON stock_movements(product_id);
CREATE INDEX idx_stock_movements_type      ON stock_movements(movement_type);
CREATE INDEX idx_stock_movements_created   ON stock_movements(created_at);

-- ============================================================
-- PURCHASES
-- ============================================================

CREATE TABLE purchases (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    purchase_no     VARCHAR(50) UNIQUE NOT NULL,
    supplier_id     UUID REFERENCES suppliers(id),
    supplier_name   VARCHAR(150),
    purchase_date   DATE NOT NULL DEFAULT CURRENT_DATE,
    due_date        DATE,
    subtotal        DECIMAL(12,2) DEFAULT 0,
    tax_amount      DECIMAL(12,2) DEFAULT 0,
    discount_amount DECIMAL(12,2) DEFAULT 0,
    total_amount    DECIMAL(12,2) DEFAULT 0,
    paid_amount     DECIMAL(12,2) DEFAULT 0,
    status          VARCHAR(20) DEFAULT 'PENDING',
    -- PENDING, RECEIVED, PARTIAL, CANCELLED
    payment_status  VARCHAR(20) DEFAULT 'UNPAID',
    -- UNPAID, PARTIAL, PAID
    notes           TEXT,
    received_at     TIMESTAMP,
    received_by     UUID REFERENCES users(id),
    created_at      TIMESTAMP DEFAULT NOW(),
    created_by      UUID REFERENCES users(id),
    workstation_id  UUID REFERENCES workstations(id),
    sync_id         UUID DEFAULT uuid_generate_v4(),
    synced_at       TIMESTAMP
);

CREATE TABLE purchase_items (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    purchase_id     UUID NOT NULL REFERENCES purchases(id) ON DELETE CASCADE,
    product_id      UUID NOT NULL REFERENCES products(id),
    product_name    VARCHAR(200) NOT NULL,
    unit            VARCHAR(20),
    quantity        DECIMAL(12,3) NOT NULL,
    unit_cost       DECIMAL(12,2) NOT NULL,
    tax_rate        DECIMAL(5,2) DEFAULT 0,
    tax_amount      DECIMAL(12,2) DEFAULT 0,
    discount_amount DECIMAL(12,2) DEFAULT 0,
    total_amount    DECIMAL(12,2) NOT NULL,
    received_qty    DECIMAL(12,3) DEFAULT 0,
    sync_id         UUID DEFAULT uuid_generate_v4()
);

-- ============================================================
-- SALES
-- ============================================================

CREATE TABLE sales (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    sale_no         VARCHAR(50) UNIQUE NOT NULL,
    terminal_id     VARCHAR(50) NOT NULL,
    workstation_id  UUID REFERENCES workstations(id),
    cashier_id      UUID NOT NULL REFERENCES users(id),
    cashier_name    VARCHAR(100),
    customer_id     UUID REFERENCES customers(id),
    customer_name   VARCHAR(150),
    sale_date       DATE NOT NULL DEFAULT CURRENT_DATE,
    sale_time       TIMESTAMP NOT NULL DEFAULT NOW(),
    subtotal        DECIMAL(12,2) NOT NULL DEFAULT 0,
    tax_amount      DECIMAL(12,2) DEFAULT 0,
    discount_amount DECIMAL(12,2) DEFAULT 0,
    total_amount    DECIMAL(12,2) NOT NULL DEFAULT 0,
    paid_amount     DECIMAL(12,2) DEFAULT 0,
    change_amount   DECIMAL(12,2) DEFAULT 0,
    profit_amount   DECIMAL(12,2) DEFAULT 0,
    status          VARCHAR(20) DEFAULT 'COMPLETED',
    -- COMPLETED, SUSPENDED, CANCELLED, REFUNDED
    notes           TEXT,
    is_offline_sale BOOLEAN DEFAULT FALSE,
    created_at      TIMESTAMP DEFAULT NOW(),
    sync_id         UUID DEFAULT uuid_generate_v4(),
    synced_at       TIMESTAMP
);

CREATE INDEX idx_sales_date           ON sales(sale_date);
CREATE INDEX idx_sales_cashier        ON sales(cashier_id);
CREATE INDEX idx_sales_terminal       ON sales(terminal_id);
CREATE INDEX idx_sales_customer       ON sales(customer_id);
CREATE INDEX idx_sales_status         ON sales(status);
CREATE INDEX idx_sales_synced         ON sales(synced_at) WHERE synced_at IS NULL;

CREATE TABLE sale_items (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    sale_id         UUID NOT NULL REFERENCES sales(id) ON DELETE CASCADE,
    product_id      UUID NOT NULL REFERENCES products(id),
    product_name    VARCHAR(200) NOT NULL,
    barcode         VARCHAR(100),
    unit            VARCHAR(20),
    quantity        DECIMAL(12,3) NOT NULL,
    unit_price      DECIMAL(12,2) NOT NULL,
    purchase_price  DECIMAL(12,2) DEFAULT 0,
    discount_pct    DECIMAL(5,2) DEFAULT 0,
    discount_amount DECIMAL(12,2) DEFAULT 0,
    tax_rate        DECIMAL(5,2) DEFAULT 0,
    tax_amount      DECIMAL(12,2) DEFAULT 0,
    subtotal        DECIMAL(12,2) NOT NULL,
    profit_amount   DECIMAL(12,2) DEFAULT 0,
    sync_id         UUID DEFAULT uuid_generate_v4()
);

-- ============================================================
-- PAYMENTS
-- ============================================================

CREATE TABLE payments (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    sale_id         UUID NOT NULL REFERENCES sales(id) ON DELETE CASCADE,
    payment_method  VARCHAR(30) NOT NULL,
    -- CASH, CARD, MOBILE, CREDIT, VOUCHER
    amount          DECIMAL(12,2) NOT NULL,
    reference_no    VARCHAR(100),
    notes           TEXT,
    created_at      TIMESTAMP DEFAULT NOW(),
    sync_id         UUID DEFAULT uuid_generate_v4()
);

-- ============================================================
-- SALES RETURNS
-- ============================================================

CREATE TABLE returns (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    return_no       VARCHAR(50) UNIQUE NOT NULL,
    original_sale_id UUID REFERENCES sales(id),
    original_sale_no VARCHAR(50),
    cashier_id      UUID REFERENCES users(id),
    return_date     TIMESTAMP DEFAULT NOW(),
    total_amount    DECIMAL(12,2) NOT NULL DEFAULT 0,
    refund_method   VARCHAR(30),
    reason          TEXT,
    notes           TEXT,
    status          VARCHAR(20) DEFAULT 'COMPLETED',
    created_at      TIMESTAMP DEFAULT NOW(),
    sync_id         UUID DEFAULT uuid_generate_v4(),
    synced_at       TIMESTAMP
);

CREATE TABLE return_items (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    return_id       UUID NOT NULL REFERENCES returns(id) ON DELETE CASCADE,
    product_id      UUID NOT NULL REFERENCES products(id),
    product_name    VARCHAR(200) NOT NULL,
    quantity        DECIMAL(12,3) NOT NULL,
    unit_price      DECIMAL(12,2) NOT NULL,
    total_amount    DECIMAL(12,2) NOT NULL,
    restock         BOOLEAN DEFAULT TRUE,
    sync_id         UUID DEFAULT uuid_generate_v4()
);

-- ============================================================
-- EXPENSES
-- ============================================================

CREATE TABLE expense_categories (
    id          SERIAL PRIMARY KEY,
    name        VARCHAR(100) UNIQUE NOT NULL,
    description TEXT
);

INSERT INTO expense_categories (name) VALUES
    ('Utilities'), ('Rent'), ('Salaries'), ('Supplies'),
    ('Maintenance'), ('Marketing'), ('Transport'), ('Other');

CREATE TABLE expenses (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    expense_no      VARCHAR(50) UNIQUE NOT NULL,
    category_id     INTEGER REFERENCES expense_categories(id),
    category_name   VARCHAR(100),
    description     TEXT NOT NULL,
    amount          DECIMAL(12,2) NOT NULL,
    expense_date    DATE NOT NULL DEFAULT CURRENT_DATE,
    payment_method  VARCHAR(30) DEFAULT 'CASH',
    reference_no    VARCHAR(100),
    notes           TEXT,
    recorded_by     UUID REFERENCES users(id),
    created_at      TIMESTAMP DEFAULT NOW(),
    sync_id         UUID DEFAULT uuid_generate_v4(),
    synced_at       TIMESTAMP
);

-- ============================================================
-- CASH SESSIONS
-- ============================================================

CREATE TABLE cash_sessions (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    session_no      VARCHAR(50) UNIQUE NOT NULL,
    terminal_id     VARCHAR(50) NOT NULL,
    workstation_id  UUID REFERENCES workstations(id),
    cashier_id      UUID REFERENCES users(id),
    cashier_name    VARCHAR(100),
    opening_amount  DECIMAL(12,2) NOT NULL DEFAULT 0,
    closing_amount  DECIMAL(12,2),
    expected_amount DECIMAL(12,2),
    difference      DECIMAL(12,2),
    opened_at       TIMESTAMP NOT NULL DEFAULT NOW(),
    closed_at       TIMESTAMP,
    status          VARCHAR(20) DEFAULT 'OPEN',
    -- OPEN, CLOSED
    notes           TEXT,
    sync_id         UUID DEFAULT uuid_generate_v4(),
    synced_at       TIMESTAMP
);

-- ============================================================
-- STOCK ADJUSTMENTS
-- ============================================================

CREATE TABLE stock_adjustments (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    adjustment_no   VARCHAR(50) UNIQUE NOT NULL,
    adjustment_date DATE NOT NULL DEFAULT CURRENT_DATE,
    reason          VARCHAR(100) NOT NULL,
    -- DAMAGE, EXPIRY, THEFT, COUNT, CORRECTION, OTHER
    notes           TEXT,
    total_items     INTEGER DEFAULT 0,
    status          VARCHAR(20) DEFAULT 'COMPLETED',
    created_by      UUID REFERENCES users(id),
    approved_by     UUID REFERENCES users(id),
    created_at      TIMESTAMP DEFAULT NOW(),
    sync_id         UUID DEFAULT uuid_generate_v4(),
    synced_at       TIMESTAMP
);

CREATE TABLE stock_adjustment_items (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    adjustment_id   UUID NOT NULL REFERENCES stock_adjustments(id) ON DELETE CASCADE,
    product_id      UUID NOT NULL REFERENCES products(id),
    product_name    VARCHAR(200) NOT NULL,
    quantity_before DECIMAL(12,3) NOT NULL,
    quantity_adjusted DECIMAL(12,3) NOT NULL,
    quantity_after  DECIMAL(12,3) NOT NULL,
    reason          TEXT,
    sync_id         UUID DEFAULT uuid_generate_v4()
);

-- ============================================================
-- SYNCHRONIZATION
-- ============================================================

CREATE TABLE sync_queue (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    entity_type     VARCHAR(50) NOT NULL,
    entity_id       UUID NOT NULL,
    operation       VARCHAR(20) NOT NULL,
    -- INSERT, UPDATE, DELETE
    payload         JSONB,
    idempotency_key VARCHAR(100) UNIQUE NOT NULL,
    created_at      TIMESTAMP DEFAULT NOW(),
    retry_count     INTEGER DEFAULT 0,
    last_attempt    TIMESTAMP,
    status          VARCHAR(20) DEFAULT 'PENDING',
    -- PENDING, PROCESSING, SYNCED, FAILED, CONFLICT
    error_message   TEXT,
    synced_at       TIMESTAMP
);

CREATE INDEX idx_sync_queue_status    ON sync_queue(status);
CREATE INDEX idx_sync_queue_entity    ON sync_queue(entity_type, entity_id);
CREATE INDEX idx_sync_queue_created   ON sync_queue(created_at);

CREATE TABLE sync_history (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    sync_started_at TIMESTAMP NOT NULL,
    sync_ended_at   TIMESTAMP,
    records_pending INTEGER DEFAULT 0,
    records_synced  INTEGER DEFAULT 0,
    records_failed  INTEGER DEFAULT 0,
    status          VARCHAR(20),
    error_message   TEXT,
    entity_types    TEXT
);

-- ============================================================
-- AUDIT LOGS
-- ============================================================

CREATE TABLE audit_logs (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    table_name  VARCHAR(50) NOT NULL,
    record_id   UUID,
    action      VARCHAR(20) NOT NULL,
    old_values  JSONB,
    new_values  JSONB,
    user_id     UUID REFERENCES users(id),
    username    VARCHAR(50),
    terminal_id VARCHAR(50),
    ip_address  VARCHAR(45),
    created_at  TIMESTAMP DEFAULT NOW()
);

CREATE INDEX idx_audit_table   ON audit_logs(table_name, record_id);
CREATE INDEX idx_audit_user    ON audit_logs(user_id);
CREATE INDEX idx_audit_created ON audit_logs(created_at);

-- ============================================================
-- SYSTEM SETTINGS
-- ============================================================

CREATE TABLE system_settings (
    key         VARCHAR(100) PRIMARY KEY,
    value       TEXT,
    description TEXT,
    updated_at  TIMESTAMP DEFAULT NOW(),
    updated_by  UUID REFERENCES users(id)
);

INSERT INTO system_settings (key, value, description) VALUES
    ('shop.name',          'My Retail Shop',  'Shop display name'),
    ('shop.address',       '123 Main Street', 'Shop address'),
    ('shop.phone',         '',                'Shop phone number'),
    ('shop.tax.number',    '',                'Tax registration number'),
    ('currency.symbol',    'Rs.',             'Currency symbol'),
    ('currency.code',      'LKR',             'Currency code'),
    ('tax.rate',           '0.00',            'Default tax rate (%)'),
    ('receipt.footer',     'Thank you!',      'Receipt footer text'),
    ('low.stock.threshold','10',              'Low stock warning threshold'),
    ('sale.no.prefix',     'INV',             'Sale number prefix'),
    ('purchase.no.prefix', 'PO',              'Purchase number prefix'),
    ('return.no.prefix',   'RET',             'Return number prefix'),
    ('expense.no.prefix',  'EXP',             'Expense number prefix'),
    ('sync.enabled',       'true',            'Enable cloud sync'),
    ('sync.interval',      '300',             'Sync interval in seconds');

-- ============================================================
-- SEQUENCES FOR NUMBER GENERATION
-- ============================================================

CREATE SEQUENCE sale_number_seq    START 1000;
CREATE SEQUENCE purchase_number_seq START 1000;
CREATE SEQUENCE return_number_seq  START 1000;
CREATE SEQUENCE expense_number_seq START 1000;
CREATE SEQUENCE adjustment_number_seq START 1000;
CREATE SEQUENCE session_number_seq START 1000;

-- ============================================================
-- VIEWS
-- ============================================================

CREATE OR REPLACE VIEW v_daily_summary AS
SELECT
    sale_date,
    COUNT(*)                            AS total_transactions,
    SUM(total_amount)                   AS total_sales,
    SUM(discount_amount)                AS total_discounts,
    SUM(tax_amount)                     AS total_tax,
    SUM(profit_amount)                  AS total_profit,
    AVG(total_amount)                   AS avg_transaction_value
FROM sales
WHERE status = 'COMPLETED'
GROUP BY sale_date;

CREATE OR REPLACE VIEW v_product_stock AS
SELECT
    p.id,
    p.code,
    p.barcode,
    p.name,
    c.name AS category,
    p.unit,
    p.purchase_price,
    p.selling_price,
    p.stock_quantity,
    p.min_stock_level,
    p.max_stock_level,
    p.is_active,
    CASE
        WHEN p.stock_quantity <= 0                      THEN 'OUT_OF_STOCK'
        WHEN p.stock_quantity <= p.min_stock_level      THEN 'LOW_STOCK'
        ELSE                                                 'IN_STOCK'
    END AS stock_status,
    (p.stock_quantity * p.purchase_price) AS stock_value
FROM products p
LEFT JOIN categories c ON p.category_id = c.id;

COMMENT ON TABLE sales          IS 'POS sales transactions';
COMMENT ON TABLE products       IS 'Product master data';
COMMENT ON TABLE stock_movements IS 'All stock movements audit trail';
COMMENT ON TABLE sync_queue     IS 'Pending cloud synchronization queue';
