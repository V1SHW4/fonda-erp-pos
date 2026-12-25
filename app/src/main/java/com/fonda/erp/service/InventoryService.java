package com.fonda.erp.service;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.model.ProductItem;
import com.fonda.erp.util.DateUtils;
import com.fonda.erp.util.MoneyUtils;
import java.util.ArrayList;
import java.util.List;

public class InventoryService {
    private final DatabaseHelper dbHelper;
    private final AccountingService accounting;

    public InventoryService(DatabaseHelper dbHelper) {
        this.dbHelper = dbHelper;
        this.accounting = new AccountingService(dbHelper);
    }

    public List<ProductItem> searchProducts(String query, Long categoryId, boolean favoritesOnly) {
        List<ProductItem> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        StringBuilder sql = new StringBuilder(
                "SELECT p.id, p.sku, p.name, p.barcode, p.category_id, COALESCE(c.name, 'General'), " +
                        "p.unit, p.allow_fractional, p.cost_cents, p.price_cents, " +
                        "COALESCE((SELECT SUM(b.available_qty_milli) FROM batches b WHERE b.product_id = p.id AND b.status = 'ACTIVE'), 0) AS stock, " +
                        "p.reorder_level_milli, p.expiry_controlled, p.is_favorite, p.active, " +
                        "(SELECT MIN(b.expiry_date) FROM batches b WHERE b.product_id = p.id AND b.available_qty_milli > 0 AND b.expiry_date IS NOT NULL AND b.expiry_date != '') AS nearest_exp " +
                        "FROM products p LEFT JOIN categories c ON c.id = p.category_id WHERE p.active = 1 ");
        List<String> args = new ArrayList<>();
        if (query != null && !query.trim().isEmpty()) {
            String like = "%" + query.trim() + "%";
            sql.append("AND (p.name LIKE ? OR p.sku LIKE ? OR p.barcode LIKE ? " +
                    "OR EXISTS (SELECT 1 FROM product_barcodes pb WHERE pb.product_id = p.id AND pb.barcode LIKE ?)) ");
            args.add(like); args.add(like); args.add(like); args.add(like);
        }
        if (categoryId != null && categoryId > 0) {
            sql.append("AND p.category_id = ? ");
            args.add(String.valueOf(categoryId));
        }
        if (favoritesOnly) {
            sql.append("AND p.is_favorite = 1 ");
        }
        sql.append("ORDER BY p.is_favorite DESC, p.name ASC LIMIT 200");

        try (Cursor c = db.rawQuery(sql.toString(), args.toArray(new String[0]))) {
            while (c.moveToNext()) {
                ProductItem p = new ProductItem();
                p.id = c.getLong(0);
                p.sku = c.getString(1);
                p.name = c.getString(2);
                p.barcode = c.getString(3);
                p.categoryId = c.getLong(4);
                p.categoryName = c.getString(5);
                p.unit = c.getString(6);
                p.allowFractional = c.getInt(7) == 1;
                p.costCents = c.getLong(8);
                p.priceCents = c.getLong(9);
                p.stockMilli = c.getLong(10);
                p.reorderLevelMilli = c.getLong(11);
                p.expiryControlled = c.getInt(12) == 1;
                p.isFavorite = c.getInt(13) == 1;
                p.active = c.getInt(14) == 1;
                p.nearestExpiry = c.getString(15);
                list.add(p);
            }
        }
        return list;
    }

    public ProductItem findExactByCode(String code) {
        if (code == null || code.trim().isEmpty()) return null;
        String trimmed = code.trim();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT p.id, p.sku, p.name, p.barcode, p.category_id, COALESCE(c.name, 'General'), " +
                "p.unit, p.allow_fractional, p.cost_cents, p.price_cents, " +
                "COALESCE((SELECT SUM(b.available_qty_milli) FROM batches b WHERE b.product_id = p.id AND b.status = 'ACTIVE'), 0), " +
                "p.reorder_level_milli, p.expiry_controlled, p.is_favorite, p.active " +
                "FROM products p LEFT JOIN categories c ON c.id = p.category_id " +
                "WHERE p.active = 1 AND (p.sku = ? OR p.barcode = ? " +
                "OR EXISTS (SELECT 1 FROM product_barcodes pb WHERE pb.product_id = p.id AND pb.barcode = ?)) LIMIT 1";
        try (Cursor c = db.rawQuery(sql, new String[]{trimmed, trimmed, trimmed})) {
            if (c.moveToFirst()) {
                ProductItem p = new ProductItem();
                p.id = c.getLong(0);
                p.sku = c.getString(1);
                p.name = c.getString(2);
                p.barcode = c.getString(3);
                p.categoryId = c.getLong(4);
                p.categoryName = c.getString(5);
                p.unit = c.getString(6);
                p.allowFractional = c.getInt(7) == 1;
                p.costCents = c.getLong(8);
                p.priceCents = c.getLong(9);
                p.stockMilli = c.getLong(10);
                p.reorderLevelMilli = c.getLong(11);
                p.expiryControlled = c.getInt(12) == 1;
                p.isFavorite = c.getInt(13) == 1;
                p.active = c.getInt(14) == 1;
                return p;
            }
        }
        return null;
    }

    /** Creates product with optional opening stock batch + opening inventory journal. */
    public long createProduct(String sku, String name, String barcode, long categoryId,
                              String unit, boolean allowFractional, long costCents,
                              long priceCents, long reorderMilli, long openingQtyMilli,
                              String expiryDate, boolean expiryControlled,
                              long userId, String userName) {
        long now = System.currentTimeMillis();
        String today = DateUtils.todayDate(dbHelper.getTimezone());
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            cv.put("sku", sku.trim().toUpperCase());
            cv.put("name", name.trim());
            cv.put("barcode", (barcode == null || barcode.trim().isEmpty()) ? null : barcode.trim());
            if (categoryId > 0) cv.put("category_id", categoryId);
            cv.put("unit", (unit == null || unit.isEmpty()) ? "pcs" : unit);
            cv.put("allow_fractional", allowFractional ? 1 : 0);
            cv.put("cost_cents", costCents);
            cv.put("price_cents", priceCents);
            cv.put("reorder_level_milli", reorderMilli);
            cv.put("expiry_controlled", expiryControlled ? 1 : 0);
            cv.put("active", 1);
            cv.put("created_at", now);
            cv.put("updated_at", now);
            long prodId = db.insertOrThrow("products", null, cv);

            if (openingQtyMilli > 0) {
                ContentValues b = new ContentValues();
                b.put("product_id", prodId);
                b.put("batch_no", "OPEN-" + sku.trim().toUpperCase());
                b.put("purchase_date", today);
                b.put("expiry_date", (expiryDate == null || expiryDate.trim().isEmpty()) ? null : expiryDate.trim());
                b.put("cost_cents", costCents);
                b.put("received_qty_milli", openingQtyMilli);
                b.put("available_qty_milli", openingQtyMilli);
                b.put("status", "ACTIVE");
                b.put("created_at", now);
                long bId = db.insertOrThrow("batches", null, b);

                ContentValues mv = new ContentValues();
                mv.put("product_id", prodId);
                mv.put("batch_id", bId);
                mv.put("qty_delta_milli", openingQtyMilli);
                mv.put("movement_type", "OPENING");
                mv.put("source_type", "PRODUCT");
                mv.put("source_id", prodId);
                mv.put("unit_cost_cents", costCents);
                mv.put("reason", "Opening stock");
                mv.put("user_id", userId);
                mv.put("created_at", now);
                db.insertOrThrow("stock_movements", null, mv);

                long val = MoneyUtils.multiplyQtyPrice(openingQtyMilli, costCents);
                if (val > 0) {
                    List<AccountingService.JournalLineInput> jLines = new ArrayList<>();
                    jLines.add(new AccountingService.JournalLineInput("1200", val, 0, "Opening stock " + sku));
                    jLines.add(new AccountingService.JournalLineInput("3010", 0, val, "Opening equity " + sku));
                    accounting.postJournalTx(db, today, "OPENING", prodId, "Opening stock " + name, sku, true, userId, jLines);
                }
            }
            dbHelper.logAudit(db, userId, userName, "PRODUCT_CREATE", "products", String.valueOf(prodId),
                    null, sku + " " + name, "Created");
            db.setTransactionSuccessful();
            return prodId;
        } finally {
            db.endTransaction();
        }
    }

    /** Records an authorized stock adjustment (positive or negative) with movement + accounting entry. */
    public void adjustStock(long productId, long qtyDeltaMilli, long unitCostCents,
                            String movementType, String reason, long userId, String userName) {
        if (qtyDeltaMilli == 0) return;
        long now = System.currentTimeMillis();
        String today = DateUtils.todayDate(dbHelper.getTimezone());
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            long batchId;
            if (qtyDeltaMilli > 0) {
                ContentValues b = new ContentValues();
                b.put("product_id", productId);
                b.put("batch_no", "ADJ-" + now);
                b.put("purchase_date", today);
                b.put("cost_cents", unitCostCents);
                b.put("received_qty_milli", qtyDeltaMilli);
                b.put("available_qty_milli", qtyDeltaMilli);
                b.put("status", "ACTIVE");
                b.put("created_at", now);
                batchId = db.insertOrThrow("batches", null, b);
            } else {
                long need = -qtyDeltaMilli;
                batchId = 0;
                try (Cursor c = db.rawQuery("SELECT id, available_qty_milli FROM batches " +
                        "WHERE product_id = ? AND available_qty_milli > 0 ORDER BY created_at ASC",
                        new String[]{String.valueOf(productId)})) {
                    while (c.moveToNext() && need > 0) {
                        long bId = c.getLong(0);
                        long avail = c.getLong(1);
                        long take = Math.min(need, avail);
                        batchId = bId;
                        db.execSQL("UPDATE batches SET available_qty_milli = available_qty_milli - ? WHERE id = ?",
                                new Object[]{take, bId});
                        need -= take;
                    }
                }
            }

            ContentValues mv = new ContentValues();
            mv.put("product_id", productId);
            if (batchId > 0) mv.put("batch_id", batchId);
            mv.put("qty_delta_milli", qtyDeltaMilli);
            mv.put("movement_type", movementType);
            mv.put("source_type", "ADJUSTMENT");
            mv.put("unit_cost_cents", unitCostCents);
            mv.put("reason", reason);
            mv.put("user_id", userId);
            mv.put("created_at", now);
            db.insertOrThrow("stock_movements", null, mv);

            long val = MoneyUtils.multiplyQtyPrice(Math.abs(qtyDeltaMilli), unitCostCents);
            if (val > 0) {
                List<AccountingService.JournalLineInput> jLines = new ArrayList<>();
                if (qtyDeltaMilli > 0) {
                    jLines.add(new AccountingService.JournalLineInput("1200", val, 0, "Stock adj + " + reason));
                    jLines.add(new AccountingService.JournalLineInput("5020", 0, val, "Stock adj gain " + reason));
                } else {
                    jLines.add(new AccountingService.JournalLineInput("5020", val, 0, "Stock adj loss " + reason));
                    jLines.add(new AccountingService.JournalLineInput("1200", 0, val, "Stock adj - " + reason));
                }
                accounting.postJournalTx(db, today, "ADJUSTMENT", productId,
                        movementType + ": " + reason, "ADJ", true, userId, jLines);
            }

            dbHelper.logAudit(db, userId, userName, "STOCK_ADJUST", "products", String.valueOf(productId),
                    movementType, "Delta " + MoneyUtils.formatQty(qtyDeltaMilli), reason);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }
}
