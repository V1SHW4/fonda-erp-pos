package com.fonda.erp.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * Local-first normalized SQLite database for Fonda ERP Solutions.
 * Enforces foreign keys, decimal-safe integer minor units (cents = x100, qtyMilli = x1000),
 * immutable posted records, unique constraints, indexes, and versioned migrations.
 */
public class DatabaseHelper extends SQLiteOpenHelper {
    public static final String DB_NAME = "fonda_erp.db";
    public static final int DB_VERSION = 1;

    private static DatabaseHelper instance;
    private final Context appContext;

    public static synchronized DatabaseHelper getInstance(Context ctx) {
        if (instance == null) {
            instance = new DatabaseHelper(ctx.getApplicationContext());
        }
        return instance;
    }

    public static synchronized void resetInstance() {
        if (instance != null) {
            instance.close();
            instance = null;
        }
    }

    private DatabaseHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
        this.appContext = context;
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        createSchemaV1(db);
        seedDefaults(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Versioned migrations preserve existing user data across app upgrades.
        if (oldVersion < 1) {
            createSchemaV1(db);
        }
    }

    private void createSchemaV1(SQLiteDatabase db) {
        // 1. Key-value app settings
        db.execSQL("CREATE TABLE IF NOT EXISTS app_settings (" +
                "key TEXT PRIMARY KEY, " +
                "value TEXT NOT NULL, " +
                "updated_at INTEGER NOT NULL)");

        // 2. Business profile (single-store, versioned snapshot support)
        db.execSQL("CREATE TABLE IF NOT EXISTS business_profile (" +
                "id INTEGER PRIMARY KEY CHECK (id = 1), " +
                "business_name TEXT NOT NULL, " +
                "logo_path TEXT, " +
                "phone TEXT, " +
                "address TEXT, " +
                "website TEXT, " +
                "currency TEXT NOT NULL DEFAULT 'LKR', " +
                "timezone TEXT NOT NULL DEFAULT 'Asia/Colombo', " +
                "tax_enabled INTEGER NOT NULL DEFAULT 0, " +
                "tax_reg_no TEXT, " +
                "tax_rate_bps INTEGER NOT NULL DEFAULT 0, " +
                "tax_inclusive INTEGER NOT NULL DEFAULT 0, " +
                "receipt_footer TEXT, " +
                "profile_version INTEGER NOT NULL DEFAULT 1, " +
                "updated_at INTEGER NOT NULL)");

        // 3. Users & Roles (owner first; multi-staff ready)
        db.execSQL("CREATE TABLE IF NOT EXISTS users (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "username TEXT NOT NULL UNIQUE, " +
                "display_name TEXT NOT NULL, " +
                "role TEXT NOT NULL, " + // OWNER, MANAGER, CASHIER, ACCOUNTANT, VIEWER
                "pin_hash TEXT NOT NULL, " +
                "pin_salt TEXT NOT NULL, " +
                "pin_iterations INTEGER NOT NULL, " +
                "discount_limit_bps INTEGER NOT NULL DEFAULT 10000, " +
                "active INTEGER NOT NULL DEFAULT 1, " +
                "created_at INTEGER NOT NULL)");

        // 4. Categories & Brands
        db.execSQL("CREATE TABLE IF NOT EXISTS categories (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL UNIQUE, " +
                "parent_id INTEGER REFERENCES categories(id) ON DELETE RESTRICT, " +
                "active INTEGER NOT NULL DEFAULT 1)");

        db.execSQL("CREATE TABLE IF NOT EXISTS brands (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL UNIQUE, " +
                "active INTEGER NOT NULL DEFAULT 1)");

        // 5. Products & extra barcodes
        db.execSQL("CREATE TABLE IF NOT EXISTS products (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "sku TEXT NOT NULL UNIQUE, " +
                "name TEXT NOT NULL, " +
                "barcode TEXT UNIQUE, " +
                "description TEXT, " +
                "category_id INTEGER REFERENCES categories(id) ON DELETE RESTRICT, " +
                "brand_id INTEGER REFERENCES brands(id) ON DELETE RESTRICT, " +
                "unit TEXT NOT NULL DEFAULT 'pcs', " +
                "allow_fractional INTEGER NOT NULL DEFAULT 0, " +
                "cost_cents INTEGER NOT NULL DEFAULT 0, " +
                "price_cents INTEGER NOT NULL DEFAULT 0, " +
                "wholesale_price_cents INTEGER NOT NULL DEFAULT 0, " +
                "reorder_level_milli INTEGER NOT NULL DEFAULT 5000, " +
                "expiry_controlled INTEGER NOT NULL DEFAULT 0, " +
                "is_favorite INTEGER NOT NULL DEFAULT 0, " +
                "image_path TEXT, " +
                "active INTEGER NOT NULL DEFAULT 1, " +
                "created_at INTEGER NOT NULL, " +
                "updated_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_products_name ON products(name)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_products_sku ON products(sku)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_products_barcode ON products(barcode)");

        db.execSQL("CREATE TABLE IF NOT EXISTS product_barcodes (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE, " +
                "barcode TEXT NOT NULL UNIQUE, " +
                "barcode_type TEXT NOT NULL DEFAULT 'EAN13', " +
                "is_primary INTEGER NOT NULL DEFAULT 0)");

        // 6. Suppliers & Customers
        db.execSQL("CREATE TABLE IF NOT EXISTS suppliers (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "code TEXT UNIQUE, " +
                "name TEXT NOT NULL, " +
                "contact_person TEXT, " +
                "phone TEXT, " +
                "address TEXT, " +
                "email TEXT, " +
                "tax_details TEXT, " +
                "opening_balance_cents INTEGER NOT NULL DEFAULT 0, " +
                "balance_cents INTEGER NOT NULL DEFAULT 0, " +
                "notes TEXT, " +
                "active INTEGER NOT NULL DEFAULT 1, " +
                "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE IF NOT EXISTS customers (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "code TEXT UNIQUE, " +
                "name TEXT NOT NULL, " +
                "phone TEXT, " +
                "address TEXT, " +
                "email TEXT, " +
                "credit_limit_cents INTEGER NOT NULL DEFAULT 0, " +
                "balance_cents INTEGER NOT NULL DEFAULT 0, " +
                "notes TEXT, " +
                "is_default INTEGER NOT NULL DEFAULT 0, " +
                "active INTEGER NOT NULL DEFAULT 1, " +
                "created_at INTEGER NOT NULL)");

        // 7. Batches & Stock Movements (FIFO / FEFO)
        db.execSQL("CREATE TABLE IF NOT EXISTS batches (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE RESTRICT, " +
                "batch_no TEXT NOT NULL, " +
                "supplier_id INTEGER REFERENCES suppliers(id) ON DELETE RESTRICT, " +
                "purchase_date TEXT NOT NULL, " +
                "expiry_date TEXT, " +
                "cost_cents INTEGER NOT NULL DEFAULT 0, " +
                "received_qty_milli INTEGER NOT NULL DEFAULT 0, " +
                "available_qty_milli INTEGER NOT NULL DEFAULT 0, " +
                "status TEXT NOT NULL DEFAULT 'ACTIVE', " +
                "created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_batches_product ON batches(product_id, expiry_date, created_at)");

        db.execSQL("CREATE TABLE IF NOT EXISTS stock_movements (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE RESTRICT, " +
                "batch_id INTEGER REFERENCES batches(id) ON DELETE RESTRICT, " +
                "qty_delta_milli INTEGER NOT NULL, " +
                "movement_type TEXT NOT NULL, " + // OPENING, PURCHASE, SALE, SALE_RETURN, SUPPLIER_RETURN, DAMAGE, EXPIRY, ADJUSTMENT, STOCK_COUNT
                "source_type TEXT, " +
                "source_id INTEGER, " +
                "unit_cost_cents INTEGER NOT NULL DEFAULT 0, " +
                "reason TEXT, " +
                "user_id INTEGER REFERENCES users(id) ON DELETE RESTRICT, " +
                "created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_stock_mov_product ON stock_movements(product_id, created_at)");

        // 8. Chart of Accounts & Double-Entry Ledger
        db.execSQL("CREATE TABLE IF NOT EXISTS accounts (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "code TEXT NOT NULL UNIQUE, " +
                "name TEXT NOT NULL, " +
                "type TEXT NOT NULL, " + // ASSET, LIABILITY, EQUITY, INCOME, COGS, EXPENSE
                "parent_code TEXT, " +
                "normal_balance TEXT NOT NULL, " + // DEBIT, CREDIT
                "is_system INTEGER NOT NULL DEFAULT 0, " +
                "description TEXT, " +
                "active INTEGER NOT NULL DEFAULT 1)");

        db.execSQL("CREATE TABLE IF NOT EXISTS cash_bank_accounts (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "account_code TEXT NOT NULL REFERENCES accounts(code) ON DELETE RESTRICT, " +
                "type TEXT NOT NULL, " + // CASH, BANK
                "name TEXT NOT NULL, " +
                "bank_name TEXT, " +
                "branch TEXT, " +
                "account_number_masked TEXT, " +
                "currency TEXT NOT NULL DEFAULT 'LKR', " +
                "opening_balance_cents INTEGER NOT NULL DEFAULT 0, " +
                "active INTEGER NOT NULL DEFAULT 1, " +
                "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE IF NOT EXISTS journal_entries (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "voucher_no TEXT NOT NULL UNIQUE, " +
                "entry_date TEXT NOT NULL, " +
                "source_type TEXT NOT NULL, " + // OPENING, SALE, SALE_RETURN, PURCHASE, RECEIPT, PAYMENT, TRANSFER, MANUAL, REVERSAL, ADJUSTMENT
                "source_id INTEGER, " +
                "narration TEXT, " +
                "reference TEXT, " +
                "status TEXT NOT NULL DEFAULT 'POSTED', " + // DRAFT, POSTED, REVERSED
                "is_system INTEGER NOT NULL DEFAULT 0, " +
                "reversed_by_id INTEGER REFERENCES journal_entries(id), " +
                "user_id INTEGER REFERENCES users(id) ON DELETE RESTRICT, " +
                "created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_journal_date ON journal_entries(entry_date, status)");

        db.execSQL("CREATE TABLE IF NOT EXISTS journal_lines (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "journal_id INTEGER NOT NULL REFERENCES journal_entries(id) ON DELETE RESTRICT, " +
                "account_code TEXT NOT NULL REFERENCES accounts(code) ON DELETE RESTRICT, " +
                "debit_cents INTEGER NOT NULL DEFAULT 0, " +
                "credit_cents INTEGER NOT NULL DEFAULT 0, " +
                "memo TEXT)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_jlines_account ON journal_lines(account_code)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_jlines_journal ON journal_lines(journal_id)");

        // 9. Sales & Payments (with business + line snapshots)
        db.execSQL("CREATE TABLE IF NOT EXISTS sales (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "invoice_no TEXT NOT NULL UNIQUE, " +
                "sale_date TEXT NOT NULL, " +
                "customer_id INTEGER REFERENCES customers(id) ON DELETE RESTRICT, " +
                "customer_name_snapshot TEXT, " +
                "cashier_id INTEGER REFERENCES users(id) ON DELETE RESTRICT, " +
                "cashier_name_snapshot TEXT, " +
                "business_snapshot_json TEXT NOT NULL, " +
                "subtotal_cents INTEGER NOT NULL, " +
                "line_discount_cents INTEGER NOT NULL DEFAULT 0, " +
                "bill_discount_cents INTEGER NOT NULL DEFAULT 0, " +
                "tax_cents INTEGER NOT NULL DEFAULT 0, " +
                "rounding_cents INTEGER NOT NULL DEFAULT 0, " +
                "total_cents INTEGER NOT NULL, " +
                "paid_cents INTEGER NOT NULL, " +
                "change_cents INTEGER NOT NULL DEFAULT 0, " +
                "due_cents INTEGER NOT NULL DEFAULT 0, " +
                "cogs_cents INTEGER NOT NULL DEFAULT 0, " +
                "status TEXT NOT NULL DEFAULT 'COMPLETED', " + // COMPLETED, PARTIAL_RETURN, RETURNED, REVERSED
                "notes TEXT, " +
                "journal_id INTEGER REFERENCES journal_entries(id), " +
                "print_status TEXT NOT NULL DEFAULT 'PENDING', " + // PENDING, PRINTED, FAILED
                "print_attempts INTEGER NOT NULL DEFAULT 0, " +
                "last_printed_at INTEGER, " +
                "created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_sales_date ON sales(sale_date, status)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_sales_invoice ON sales(invoice_no)");

        db.execSQL("CREATE TABLE IF NOT EXISTS sale_lines (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "sale_id INTEGER NOT NULL REFERENCES sales(id) ON DELETE RESTRICT, " +
                "product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE RESTRICT, " +
                "batch_id INTEGER REFERENCES batches(id) ON DELETE RESTRICT, " +
                "product_name_snapshot TEXT NOT NULL, " +
                "sku_snapshot TEXT NOT NULL, " +
                "unit_snapshot TEXT NOT NULL, " +
                "qty_milli INTEGER NOT NULL, " +
                "returned_qty_milli INTEGER NOT NULL DEFAULT 0, " +
                "original_price_cents INTEGER NOT NULL, " +
                "unit_price_cents INTEGER NOT NULL, " +
                "unit_cost_cents INTEGER NOT NULL DEFAULT 0, " +
                "discount_cents INTEGER NOT NULL DEFAULT 0, " +
                "line_total_cents INTEGER NOT NULL, " +
                "override_reason TEXT)");

        db.execSQL("CREATE TABLE IF NOT EXISTS sale_payments (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "sale_id INTEGER NOT NULL REFERENCES sales(id) ON DELETE RESTRICT, " +
                "method TEXT NOT NULL, " + // CASH, CARD, BANK_TRANSFER, CREDIT, CUSTOM
                "amount_cents INTEGER NOT NULL, " +
                "cash_bank_account_id INTEGER REFERENCES cash_bank_accounts(id), " +
                "reference TEXT, " +
                "created_at INTEGER NOT NULL)");

        // 10. Held Bills (persistent draft carts, multiple simultaneous)
        db.execSQL("CREATE TABLE IF NOT EXISTS held_bills (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "hold_code TEXT NOT NULL UNIQUE, " +
                "label TEXT, " +
                "customer_id INTEGER REFERENCES customers(id), " +
                "cashier_id INTEGER REFERENCES users(id), " +
                "cashier_name TEXT, " +
                "bill_discount_cents INTEGER NOT NULL DEFAULT 0, " +
                "bill_discount_bps INTEGER NOT NULL DEFAULT 0, " +
                "total_cents INTEGER NOT NULL DEFAULT 0, " +
                "item_count INTEGER NOT NULL DEFAULT 0, " +
                "notes TEXT, " +
                "created_at INTEGER NOT NULL, " +
                "updated_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE IF NOT EXISTS held_bill_lines (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "held_bill_id INTEGER NOT NULL REFERENCES held_bills(id) ON DELETE CASCADE, " +
                "product_id INTEGER NOT NULL REFERENCES products(id), " +
                "product_name TEXT NOT NULL, " +
                "sku TEXT NOT NULL, " +
                "unit TEXT NOT NULL, " +
                "allow_fractional INTEGER NOT NULL DEFAULT 0, " +
                "qty_milli INTEGER NOT NULL, " +
                "original_price_cents INTEGER NOT NULL, " +
                "unit_price_cents INTEGER NOT NULL, " +
                "discount_cents INTEGER NOT NULL DEFAULT 0, " +
                "discount_bps INTEGER NOT NULL DEFAULT 0, " +
                "override_reason TEXT)");

        // 11. Purchases & Returns
        db.execSQL("CREATE TABLE IF NOT EXISTS purchases (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "purchase_no TEXT NOT NULL UNIQUE, " +
                "supplier_id INTEGER NOT NULL REFERENCES suppliers(id) ON DELETE RESTRICT, " +
                "supplier_invoice_no TEXT, " +
                "purchase_date TEXT NOT NULL, " +
                "subtotal_cents INTEGER NOT NULL, " +
                "discount_cents INTEGER NOT NULL DEFAULT 0, " +
                "tax_cents INTEGER NOT NULL DEFAULT 0, " +
                "shipping_cents INTEGER NOT NULL DEFAULT 0, " +
                "total_cents INTEGER NOT NULL, " +
                "paid_cents INTEGER NOT NULL DEFAULT 0, " +
                "due_cents INTEGER NOT NULL DEFAULT 0, " +
                "status TEXT NOT NULL DEFAULT 'POSTED', " +
                "notes TEXT, " +
                "journal_id INTEGER REFERENCES journal_entries(id), " +
                "user_id INTEGER REFERENCES users(id), " +
                "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE IF NOT EXISTS purchase_lines (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "purchase_id INTEGER NOT NULL REFERENCES purchases(id) ON DELETE RESTRICT, " +
                "product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE RESTRICT, " +
                "batch_id INTEGER REFERENCES batches(id) ON DELETE RESTRICT, " +
                "batch_no TEXT, " +
                "expiry_date TEXT, " +
                "qty_milli INTEGER NOT NULL, " +
                "unit_cost_cents INTEGER NOT NULL, " +
                "line_total_cents INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE IF NOT EXISTS returns (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "return_no TEXT NOT NULL UNIQUE, " +
                "return_type TEXT NOT NULL, " + // SALE_RETURN, PURCHASE_RETURN
                "original_id INTEGER NOT NULL, " +
                "original_ref TEXT NOT NULL, " +
                "return_date TEXT NOT NULL, " +
                "refund_method TEXT NOT NULL, " + // CASH, BANK, CREDIT_NOTE
                "total_cents INTEGER NOT NULL, " +
                "reason TEXT, " +
                "journal_id INTEGER REFERENCES journal_entries(id), " +
                "user_id INTEGER REFERENCES users(id), " +
                "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE IF NOT EXISTS return_lines (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "return_id INTEGER NOT NULL REFERENCES returns(id) ON DELETE RESTRICT, " +
                "original_line_id INTEGER NOT NULL, " +
                "product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE RESTRICT, " +
                "qty_milli INTEGER NOT NULL, " +
                "unit_price_cents INTEGER NOT NULL, " +
                "line_total_cents INTEGER NOT NULL, " +
                "disposition TEXT NOT NULL DEFAULT 'RESTOCK')"); // RESTOCK, DAMAGED, QUARANTINE

        // 12. Vouchers (Receipt, Payment, Cash-in, Cash-out, Transfer)
        db.execSQL("CREATE TABLE IF NOT EXISTS vouchers (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "voucher_no TEXT NOT NULL UNIQUE, " +
                "voucher_type TEXT NOT NULL, " + // RECEIPT, PAYMENT, EXPENSE, CASH_IN, CASH_OUT, TRANSFER
                "voucher_date TEXT NOT NULL, " +
                "party_type TEXT, " + // CUSTOMER, SUPPLIER, NONE
                "party_id INTEGER, " +
                "cash_bank_account_id INTEGER REFERENCES cash_bank_accounts(id), " +
                "contra_account_code TEXT REFERENCES accounts(code), " +
                "payment_method TEXT NOT NULL DEFAULT 'CASH', " +
                "amount_cents INTEGER NOT NULL, " +
                "reference TEXT, " +
                "narration TEXT, " +
                "status TEXT NOT NULL DEFAULT 'POSTED', " + // POSTED, REVERSED
                "journal_id INTEGER REFERENCES journal_entries(id), " +
                "user_id INTEGER REFERENCES users(id), " +
                "created_at INTEGER NOT NULL)");

        // 13. Cashier Shifts & Bank Reconciliation
        db.execSQL("CREATE TABLE IF NOT EXISTS cashier_shifts (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "cashier_id INTEGER REFERENCES users(id), " +
                "cash_account_id INTEGER REFERENCES cash_bank_accounts(id), " +
                "opened_at INTEGER NOT NULL, " +
                "closed_at INTEGER, " +
                "opening_float_cents INTEGER NOT NULL DEFAULT 0, " +
                "expected_cash_cents INTEGER NOT NULL DEFAULT 0, " +
                "counted_cash_cents INTEGER NOT NULL DEFAULT 0, " +
                "variance_cents INTEGER NOT NULL DEFAULT 0, " +
                "status TEXT NOT NULL DEFAULT 'OPEN', " + // OPEN, CLOSED
                "notes TEXT)");

        db.execSQL("CREATE TABLE IF NOT EXISTS bank_reconciliations (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "cash_bank_account_id INTEGER NOT NULL REFERENCES cash_bank_accounts(id), " +
                "statement_date TEXT NOT NULL, " +
                "statement_balance_cents INTEGER NOT NULL, " +
                "book_balance_cents INTEGER NOT NULL, " +
                "difference_cents INTEGER NOT NULL, " +
                "notes TEXT, " +
                "created_at INTEGER NOT NULL)");

        // 14. Audit Log, Printer Jobs, Backups
        db.execSQL("CREATE TABLE IF NOT EXISTS audit_logs (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "user_id INTEGER, " +
                "user_name TEXT, " +
                "action TEXT NOT NULL, " +
                "entity TEXT NOT NULL, " +
                "entity_id TEXT, " +
                "before_summary TEXT, " +
                "after_summary TEXT, " +
                "reason TEXT, " +
                "created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_audit_date ON audit_logs(created_at)");

        db.execSQL("CREATE TABLE IF NOT EXISTS printer_jobs (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "sale_id INTEGER REFERENCES sales(id), " +
                "invoice_no TEXT, " +
                "printer_name TEXT, " +
                "status TEXT NOT NULL, " + // PRINTED, FAILED
                "attempt_count INTEGER NOT NULL DEFAULT 1, " +
                "last_error TEXT, " +
                "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE IF NOT EXISTS app_backups (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "file_name TEXT NOT NULL, " +
                "file_uri TEXT, " +
                "db_version INTEGER NOT NULL, " +
                "size_bytes INTEGER NOT NULL DEFAULT 0, " +
                "status TEXT NOT NULL, " +
                "created_at INTEGER NOT NULL)");
    }

    private void seedDefaults(SQLiteDatabase db) {
        long now = System.currentTimeMillis();
        // Default settings
        putSetting(db, "setup_completed", "0", now);
        putSetting(db, "invoice_prefix", "INV-", now);
        putSetting(db, "invoice_seq", "0", now);
        putSetting(db, "purchase_prefix", "PUR-", now);
        putSetting(db, "purchase_seq", "0", now);
        putSetting(db, "voucher_prefix", "VCH-", now);
        putSetting(db, "voucher_seq", "0", now);
        putSetting(db, "hold_prefix", "HOLD-", now);
        putSetting(db, "hold_seq", "0", now);
        putSetting(db, "return_prefix", "RET-", now);
        putSetting(db, "return_seq", "0", now);
        putSetting(db, "allow_negative_stock", "0", now);
        putSetting(db, "stock_costing_method", "FIFO", now); // FIFO / FEFO
        putSetting(db, "auto_print_receipt", "1", now);
        putSetting(db, "printer_type", "BLUETOOTH", now); // BLUETOOTH, USB, LAN, NONE
        putSetting(db, "printer_width_mm", "80", now); // 58 or 80
        putSetting(db, "printer_address", "", now);
        putSetting(db, "printer_name", "Not Configured", now);
        putSetting(db, "printer_port", "9100", now);
        putSetting(db, "printer_copies", "1", now);
        putSetting(db, "printer_cut", "1", now);
        putSetting(db, "printer_drawer", "0", now);
        putSetting(db, "lock_timeout_min", "5", now);
        putSetting(db, "financial_year_start", "04-01", now);
        putSetting(db, "period_locked_until", "", now);
        putSetting(db, "last_backup_date", "Never", now);

        // Default Chart of Accounts (SRS §13.1)
        seedAccount(db, "1010", "Cash in Hand", "ASSET", null, "DEBIT", 1, "Physical cash drawer");
        seedAccount(db, "1020", "Bank Account", "ASSET", null, "DEBIT", 1, "Primary business bank");
        seedAccount(db, "1100", "Accounts Receivable", "ASSET", null, "DEBIT", 1, "Customer credit balances");
        seedAccount(db, "1200", "Inventory", "ASSET", null, "DEBIT", 1, "Merchandise stock on hand");
        seedAccount(db, "1300", "Input Tax Receivable", "ASSET", null, "DEBIT", 1, "VAT/tax on purchases");
        seedAccount(db, "2010", "Accounts Payable", "LIABILITY", null, "CREDIT", 1, "Supplier credit balances");
        seedAccount(db, "2100", "Tax Payable", "LIABILITY", null, "CREDIT", 1, "Output VAT/tax payable");
        seedAccount(db, "3010", "Owner Capital", "EQUITY", null, "CREDIT", 1, "Owner equity & opening balances");
        seedAccount(db, "4010", "Sales Revenue", "INCOME", null, "CREDIT", 1, "Gross retail sales");
        seedAccount(db, "4020", "Sales Returns", "INCOME", null, "DEBIT", 1, "Customer refunds/returns");
        seedAccount(db, "4030", "Discounts Allowed", "INCOME", null, "DEBIT", 1, "Line and bill discounts");
        seedAccount(db, "4090", "Other Income", "INCOME", null, "CREDIT", 0, "Miscellaneous income");
        seedAccount(db, "5010", "Cost of Goods Sold", "COGS", null, "DEBIT", 1, "COGS recorded at sale time");
        seedAccount(db, "5020", "Inventory Adjustment Loss", "COGS", null, "DEBIT", 1, "Shrinkage/damage/expiry");
        seedAccount(db, "6010", "Operating Expenses", "EXPENSE", null, "DEBIT", 1, "General shop expenses");
        seedAccount(db, "6020", "Rent & Utilities", "EXPENSE", null, "DEBIT", 0, "Rent, electricity, water");
        seedAccount(db, "6030", "Transport & Delivery", "EXPENSE", null, "DEBIT", 0, "Shipping and fuel");

        // Default Cash & Bank accounts
        ContentValues cash = new ContentValues();
        cash.put("account_code", "1010");
        cash.put("type", "CASH");
        cash.put("name", "Main Cash Drawer");
        cash.put("currency", "LKR");
        cash.put("opening_balance_cents", 0);
        cash.put("active", 1);
        cash.put("created_at", now);
        db.insert("cash_bank_accounts", null, cash);

        ContentValues bank = new ContentValues();
        bank.put("account_code", "1020");
        bank.put("type", "BANK");
        bank.put("name", "Primary Bank");
        bank.put("bank_name", "Default Bank");
        bank.put("account_number_masked", "****0001");
        bank.put("currency", "LKR");
        bank.put("opening_balance_cents", 0);
        bank.put("active", 1);
        bank.put("created_at", now);
        db.insert("cash_bank_accounts", null, bank);

        // Default Walk-in customer
        ContentValues cust = new ContentValues();
        cust.put("code", "WALK-IN");
        cust.put("name", "Walk-in Customer");
        cust.put("is_default", 1);
        cust.put("active", 1);
        cust.put("created_at", now);
        db.insert("customers", null, cust);

        // Default Category
        ContentValues cat = new ContentValues();
        cat.put("name", "General");
        cat.put("active", 1);
        db.insert("categories", null, cat);

        // Default Brand
        ContentValues brand = new ContentValues();
        brand.put("name", "Generic");
        brand.put("active", 1);
        db.insert("brands", null, brand);
    }

    private void seedAccount(SQLiteDatabase db, String code, String name, String type,
                             String parent, String normal, int isSystem, String desc) {
        ContentValues cv = new ContentValues();
        cv.put("code", code);
        cv.put("name", name);
        cv.put("type", type);
        cv.put("parent_code", parent);
        cv.put("normal_balance", normal);
        cv.put("is_system", isSystem);
        cv.put("description", desc);
        cv.put("active", 1);
        db.insertWithOnConflict("accounts", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
    }

    private void putSetting(SQLiteDatabase db, String key, String value, long now) {
        ContentValues cv = new ContentValues();
        cv.put("key", key);
        cv.put("value", value);
        cv.put("updated_at", now);
        db.insertWithOnConflict("app_settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    // Convenience setting helpers
    public String getSetting(String key, String defaultVal) {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT value FROM app_settings WHERE key = ?", new String[]{key})) {
            if (c.moveToFirst()) return c.getString(0);
        }
        return defaultVal;
    }

    public void setSetting(String key, String value) {
        SQLiteDatabase db = getWritableDatabase();
        putSetting(db, key, value, System.currentTimeMillis());
    }

    public String nextSequence(SQLiteDatabase db, String prefixKey, String seqKey, int digits) {
        String prefix = "";
        int seq = 0;
        try (Cursor c = db.rawQuery("SELECT key, value FROM app_settings WHERE key IN (?, ?)",
                new String[]{prefixKey, seqKey})) {
            while (c.moveToNext()) {
                if (prefixKey.equals(c.getString(0))) prefix = c.getString(1);
                if (seqKey.equals(c.getString(0))) seq = Integer.parseInt(c.getString(1));
            }
        }
        seq++;
        putSetting(db, seqKey, String.valueOf(seq), System.currentTimeMillis());
        return prefix + String.format(java.util.Locale.US, "%0" + digits + "d", seq);
    }

    public void logAudit(SQLiteDatabase db, long userId, String userName, String action,
                         String entity, String entityId, String before, String after, String reason) {
        ContentValues cv = new ContentValues();
        cv.put("user_id", userId);
        cv.put("user_name", userName);
        cv.put("action", action);
        cv.put("entity", entity);
        cv.put("entity_id", entityId);
        cv.put("before_summary", before);
        cv.put("after_summary", after);
        cv.put("reason", reason);
        cv.put("created_at", System.currentTimeMillis());
        db.insert("audit_logs", null, cv);
    }

    public boolean isSetupCompleted() {
        return "1".equals(getSetting("setup_completed", "0"));
    }

    public String getCurrency() {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT currency FROM business_profile WHERE id = 1", null)) {
            if (c.moveToFirst()) return c.getString(0);
        }
        return "LKR";
    }

    public String getTimezone() {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT timezone FROM business_profile WHERE id = 1", null)) {
            if (c.moveToFirst()) return c.getString(0);
        }
        return "Asia/Colombo";
    }

    public Context getAppContext() {
        return appContext;
    }
}
