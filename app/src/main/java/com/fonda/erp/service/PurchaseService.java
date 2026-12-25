package com.fonda.erp.service;

import android.content.ContentValues;
import android.database.sqlite.SQLiteDatabase;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.util.MoneyUtils;
import java.util.ArrayList;
import java.util.List;

public class PurchaseService {
    private final DatabaseHelper dbHelper;
    private final AccountingService accounting;

    public PurchaseService(DatabaseHelper dbHelper) {
        this.dbHelper = dbHelper;
        this.accounting = new AccountingService(dbHelper);
    }

    /** Posts a single-item or multi-item purchase receipt atomically (stock batch + movement + GL journal). */
    public long postQuickPurchase(long supplierId, String supplierInvoiceNo, String purchaseDate,
                                  long productId, String batchNo, String expiryDate,
                                  long qtyMilli, long unitCostCents, long discountCents,
                                  long shippingCents, long paidCents, String paymentMethod,
                                  long userId, String userName) {
        if (qtyMilli <= 0 || unitCostCents < 0) {
            throw new IllegalArgumentException("Invalid quantity or cost.");
        }
        long subtotal = MoneyUtils.multiplyQtyPrice(qtyMilli, unitCostCents);
        long total = Math.max(0L, subtotal - discountCents + shippingCents);
        long effPaid = Math.min(paidCents, total);
        long due = total - effPaid;
        long now = System.currentTimeMillis();

        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            String purNo = dbHelper.nextSequence(db, "purchase_prefix", "purchase_seq", 6);
            ContentValues p = new ContentValues();
            p.put("purchase_no", purNo);
            p.put("supplier_id", supplierId);
            p.put("supplier_invoice_no", supplierInvoiceNo);
            p.put("purchase_date", purchaseDate);
            p.put("subtotal_cents", subtotal);
            p.put("discount_cents", discountCents);
            p.put("tax_cents", 0);
            p.put("shipping_cents", shippingCents);
            p.put("total_cents", total);
            p.put("paid_cents", effPaid);
            p.put("due_cents", due);
            p.put("status", "POSTED");
            p.put("user_id", userId);
            p.put("created_at", now);
            long purId = db.insertOrThrow("purchases", null, p);

            String bNo = (batchNo == null || batchNo.trim().isEmpty()) ? purNo : batchNo.trim();
            long effectiveUnitCost = qtyMilli > 0 ? Math.round((total * 1000.0) / qtyMilli) : unitCostCents;
            ContentValues b = new ContentValues();
            b.put("product_id", productId);
            b.put("batch_no", bNo);
            b.put("supplier_id", supplierId);
            b.put("purchase_date", purchaseDate);
            b.put("expiry_date", (expiryDate == null || expiryDate.trim().isEmpty()) ? null : expiryDate.trim());
            b.put("cost_cents", effectiveUnitCost);
            b.put("received_qty_milli", qtyMilli);
            b.put("available_qty_milli", qtyMilli);
            b.put("status", "ACTIVE");
            b.put("created_at", now);
            long bId = db.insertOrThrow("batches", null, b);

            ContentValues pl = new ContentValues();
            pl.put("purchase_id", purId);
            pl.put("product_id", productId);
            pl.put("batch_id", bId);
            pl.put("batch_no", bNo);
            pl.put("expiry_date", expiryDate);
            pl.put("qty_milli", qtyMilli);
            pl.put("unit_cost_cents", unitCostCents);
            pl.put("line_total_cents", subtotal);
            db.insertOrThrow("purchase_lines", null, pl);

            ContentValues mv = new ContentValues();
            mv.put("product_id", productId);
            mv.put("batch_id", bId);
            mv.put("qty_delta_milli", qtyMilli);
            mv.put("movement_type", "PURCHASE");
            mv.put("source_type", "PURCHASE");
            mv.put("source_id", purId);
            mv.put("unit_cost_cents", effectiveUnitCost);
            mv.put("reason", purNo);
            mv.put("user_id", userId);
            mv.put("created_at", now);
            db.insertOrThrow("stock_movements", null, mv);

            // Update latest product cost
            db.execSQL("UPDATE products SET cost_cents = ?, updated_at = ? WHERE id = ?",
                    new Object[]{effectiveUnitCost, now, productId});

            if (due > 0) {
                db.execSQL("UPDATE suppliers SET balance_cents = balance_cents + ? WHERE id = ?",
                        new Object[]{due, supplierId});
            }

            List<AccountingService.JournalLineInput> jLines = new ArrayList<>();
            jLines.add(new AccountingService.JournalLineInput("1200", total, 0, "Purchase " + purNo));
            if (effPaid > 0) {
                String payAcc = "BANK".equals(paymentMethod) ? "1020" : "1010";
                jLines.add(new AccountingService.JournalLineInput(payAcc, 0, effPaid, "Paid " + purNo));
            }
            if (due > 0) {
                jLines.add(new AccountingService.JournalLineInput("2010", 0, due, "AP " + purNo));
            }
            long jId = accounting.postJournalTx(db, purchaseDate, "PURCHASE", purId,
                    "Purchase " + purNo, supplierInvoiceNo, true, userId, jLines);
            db.execSQL("UPDATE purchases SET journal_id = ? WHERE id = ?", new Object[]{jId, purId});

            dbHelper.logAudit(db, userId, userName, "PURCHASE_POST", "purchases", String.valueOf(purId),
                    null, purNo + " " + MoneyUtils.formatPlain(total), supplierInvoiceNo);
            db.setTransactionSuccessful();
            return purId;
        } finally {
            db.endTransaction();
        }
    }
}
