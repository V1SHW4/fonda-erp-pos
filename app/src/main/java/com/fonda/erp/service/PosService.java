package com.fonda.erp.service;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.model.BusinessProfile;
import com.fonda.erp.model.CartItem;
import com.fonda.erp.util.DateUtils;
import com.fonda.erp.util.MoneyUtils;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/**
 * Atomic POS checkout, FIFO/FEFO batch allocation, COGS calculation,
 * business snapshot preservation, and multiple persistent held bills.
 */
public class PosService {
    public static class PaymentLine {
        public final String method; // CASH, CARD, BANK_TRANSFER, CREDIT
        public final long amountCents;
        public final Long cashBankAccountId;
        public final String reference;

        public PaymentLine(String method, long amountCents, Long cashBankAccountId, String reference) {
            this.method = method;
            this.amountCents = amountCents;
            this.cashBankAccountId = cashBankAccountId;
            this.reference = reference;
        }
    }

    public static class SaleResult {
        public long saleId;
        public String invoiceNo;
        public long totalCents;
        public long paidCents;
        public long changeCents;
        public long dueCents;
    }

    private final DatabaseHelper dbHelper;
    private final AccountingService accounting;

    public PosService(DatabaseHelper dbHelper) {
        this.dbHelper = dbHelper;
        this.accounting = new AccountingService(dbHelper);
    }

    public BusinessProfile loadProfile() {
        BusinessProfile p = new BusinessProfile();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT business_name, logo_path, phone, address, website, " +
                "currency, timezone, tax_enabled, tax_reg_no, tax_rate_bps, tax_inclusive, " +
                "receipt_footer, profile_version FROM business_profile WHERE id = 1", null)) {
            if (c.moveToFirst()) {
                p.businessName = nvl(c.getString(0));
                p.logoPath = nvl(c.getString(1));
                p.phone = nvl(c.getString(2));
                p.address = nvl(c.getString(3));
                p.website = nvl(c.getString(4));
                p.currency = nvl(c.getString(5));
                p.timezone = nvl(c.getString(6));
                p.taxEnabled = c.getInt(7) == 1;
                p.taxRegNo = nvl(c.getString(8));
                p.taxRateBps = c.getInt(9);
                p.taxInclusive = c.getInt(10) == 1;
                p.receiptFooter = nvl(c.getString(11));
                p.profileVersion = c.getInt(12);
            }
        }
        return p;
    }

    public String buildProfileSnapshotJson(BusinessProfile p) {
        try {
            JSONObject o = new JSONObject();
            o.put("business_name", p.businessName);
            o.put("logo_path", p.logoPath);
            o.put("phone", p.phone);
            o.put("address", p.address);
            o.put("website", p.website);
            o.put("currency", p.currency);
            o.put("tax_reg_no", p.taxRegNo);
            o.put("receipt_footer", p.receiptFooter);
            o.put("profile_version", p.profileVersion);
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    /** Completes a sale in ONE atomic SQLite transaction (sale + lines + payments + stock + GL journal). */
    public SaleResult completeSale(List<CartItem> items, long billDiscountCents, Long customerId,
                                   String customerName, List<PaymentLine> payments,
                                   long cashierId, String cashierName, String notes,
                                   boolean allowExpiredOverride) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Cart is empty.");
        }
        BusinessProfile profile = loadProfile();
        String saleDate = DateUtils.todayDate(profile.timezone);
        long now = System.currentTimeMillis();

        long subtotal = 0L;
        long lineDisc = 0L;
        for (CartItem ci : items) {
            subtotal += ci.getGrossCents();
            lineDisc += ci.getEffectiveDiscountCents();
        }
        long afterLine = Math.max(0L, subtotal - lineDisc);
        long effBillDisc = Math.min(billDiscountCents, afterLine);
        long taxableBase = Math.max(0L, afterLine - effBillDisc);

        long taxCents = 0L;
        if (profile.taxEnabled && profile.taxRateBps > 0) {
            if (profile.taxInclusive) {
                taxCents = Math.round((taxableBase * (double) profile.taxRateBps) / (10000.0 + profile.taxRateBps));
            } else {
                taxCents = MoneyUtils.applyPercentBps(taxableBase, profile.taxRateBps);
            }
        }
        long grandTotal = profile.taxInclusive ? taxableBase : (taxableBase + taxCents);

        long totalPaid = 0L;
        long creditAmount = 0L;
        for (PaymentLine pl : payments) {
            if (pl.amountCents <= 0) continue;
            if ("CREDIT".equals(pl.method)) {
                creditAmount += pl.amountCents;
            } else {
                totalPaid += pl.amountCents;
            }
        }
        if (totalPaid + creditAmount < grandTotal) {
            throw new IllegalArgumentException("Payment amount is less than grand total.");
        }
        long changeCents = Math.max(0L, (totalPaid + creditAmount) - grandTotal);
        long dueCents = Math.min(creditAmount, Math.max(0L, grandTotal - totalPaid));

        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            boolean allowNegative = "1".equals(getSettingTx(db, "allow_negative_stock"));
            String costingMethod = nvl(getSettingTx(db, "stock_costing_method"));
            if (costingMethod.isEmpty()) costingMethod = "FIFO";
            String invoiceNo = dbHelper.nextSequence(db, "invoice_prefix", "invoice_seq", 6);

            // Insert sale header
            ContentValues s = new ContentValues();
            s.put("invoice_no", invoiceNo);
            s.put("sale_date", saleDate);
            if (customerId != null && customerId > 0) s.put("customer_id", customerId);
            s.put("customer_name_snapshot", customerName == null || customerName.isEmpty() ? "Walk-in Customer" : customerName);
            s.put("cashier_id", cashierId);
            s.put("cashier_name_snapshot", cashierName);
            s.put("business_snapshot_json", buildProfileSnapshotJson(profile));
            s.put("subtotal_cents", subtotal);
            s.put("line_discount_cents", lineDisc);
            s.put("bill_discount_cents", effBillDisc);
            s.put("tax_cents", taxCents);
            s.put("rounding_cents", 0);
            s.put("total_cents", grandTotal);
            s.put("paid_cents", Math.min(totalPaid, grandTotal));
            s.put("change_cents", changeCents);
            s.put("due_cents", dueCents);
            s.put("cogs_cents", 0);
            s.put("status", "COMPLETED");
            s.put("notes", notes);
            s.put("print_status", "PENDING");
            s.put("created_at", now);
            long saleId = db.insertOrThrow("sales", null, s);

            long totalCogs = 0L;

            for (CartItem ci : items) {
                long remaining = ci.qtyMilli;
                long productCost = 0L;
                boolean expiryCtrl = false;
                try (Cursor pc = db.rawQuery("SELECT cost_cents, expiry_controlled FROM products WHERE id = ?",
                        new String[]{String.valueOf(ci.productId)})) {
                    if (pc.moveToFirst()) {
                        productCost = pc.getLong(0);
                        expiryCtrl = pc.getInt(1) == 1;
                    }
                }

                // Allocate from batches (FEFO for expiry-controlled, FIFO otherwise)
                String orderBy = (expiryCtrl || "FEFO".equals(costingMethod))
                        ? "CASE WHEN expiry_date IS NULL OR expiry_date = '' THEN 1 ELSE 0 END, expiry_date ASC, created_at ASC"
                        : "created_at ASC";
                long lineCogs = 0L;
                Long firstBatchId = null;

                try (Cursor bc = db.rawQuery(
                        "SELECT id, available_qty_milli, cost_cents, expiry_date FROM batches " +
                                "WHERE product_id = ? AND available_qty_milli > 0 AND status = 'ACTIVE' ORDER BY " + orderBy,
                        new String[]{String.valueOf(ci.productId)})) {
                    while (bc.moveToNext() && remaining > 0) {
                        long bId = bc.getLong(0);
                        long bAvail = bc.getLong(1);
                        long bCost = bc.getLong(2);
                        String exp = bc.getString(3);

                        if (exp != null && !exp.isEmpty() && exp.compareTo(saleDate) < 0 && !allowExpiredOverride) {
                            continue; // Skip expired batch unless overridden
                        }

                        long take = Math.min(remaining, bAvail);
                        if (firstBatchId == null) firstBatchId = bId;

                        db.execSQL("UPDATE batches SET available_qty_milli = available_qty_milli - ? WHERE id = ?",
                                new Object[]{take, bId});

                        ContentValues mv = new ContentValues();
                        mv.put("product_id", ci.productId);
                        mv.put("batch_id", bId);
                        mv.put("qty_delta_milli", -take);
                        mv.put("movement_type", "SALE");
                        mv.put("source_type", "SALE");
                        mv.put("source_id", saleId);
                        mv.put("unit_cost_cents", bCost);
                        mv.put("reason", invoiceNo);
                        mv.put("user_id", cashierId);
                        mv.put("created_at", now);
                        db.insertOrThrow("stock_movements", null, mv);

                        lineCogs += MoneyUtils.multiplyQtyPrice(take, bCost);
                        remaining -= take;
                    }
                }

                if (remaining > 0) {
                    if (!allowNegative) {
                        throw new IllegalStateException("Insufficient stock for " + ci.name +
                                " (short by " + MoneyUtils.formatQty(remaining) + " " + ci.unit + ").");
                    }
                    // Negative stock allowed: record unbatched movement
                    ContentValues mv = new ContentValues();
                    mv.put("product_id", ci.productId);
                    mv.put("qty_delta_milli", -remaining);
                    mv.put("movement_type", "SALE");
                    mv.put("source_type", "SALE");
                    mv.put("source_id", saleId);
                    mv.put("unit_cost_cents", productCost);
                    mv.put("reason", invoiceNo + " (negative stock)");
                    mv.put("user_id", cashierId);
                    mv.put("created_at", now);
                    db.insertOrThrow("stock_movements", null, mv);
                    lineCogs += MoneyUtils.multiplyQtyPrice(remaining, productCost);
                }

                totalCogs += lineCogs;
                long avgUnitCost = ci.qtyMilli > 0 ? Math.round((lineCogs * 1000.0) / ci.qtyMilli) : productCost;

                ContentValues sl = new ContentValues();
                sl.put("sale_id", saleId);
                sl.put("product_id", ci.productId);
                if (firstBatchId != null) sl.put("batch_id", firstBatchId);
                sl.put("product_name_snapshot", ci.name);
                sl.put("sku_snapshot", ci.sku);
                sl.put("unit_snapshot", ci.unit);
                sl.put("qty_milli", ci.qtyMilli);
                sl.put("original_price_cents", ci.originalPriceCents);
                sl.put("unit_price_cents", ci.unitPriceCents);
                sl.put("unit_cost_cents", avgUnitCost);
                sl.put("discount_cents", ci.getEffectiveDiscountCents());
                sl.put("line_total_cents", ci.getLineTotalCents());
                sl.put("override_reason", ci.overrideReason);
                db.insertOrThrow("sale_lines", null, sl);

                if (ci.overrideReason != null && !ci.overrideReason.isEmpty()) {
                    dbHelper.logAudit(db, cashierId, cashierName, "PRICE_OVERRIDE", "sale_lines",
                            invoiceNo, MoneyUtils.formatPlain(ci.originalPriceCents),
                            MoneyUtils.formatPlain(ci.unitPriceCents), ci.overrideReason);
                }
            }

            // Record payment allocations (cap cash net of change)
            long remainingToAllocate = grandTotal;
            List<AccountingService.JournalLineInput> jLines = new ArrayList<>();
            for (PaymentLine pl : payments) {
                if (pl.amountCents <= 0 || remainingToAllocate <= 0) continue;
                long alloc = Math.min(pl.amountCents, remainingToAllocate);
                remainingToAllocate -= alloc;

                ContentValues sp = new ContentValues();
                sp.put("sale_id", saleId);
                sp.put("method", pl.method);
                sp.put("amount_cents", pl.amountCents);
                if (pl.cashBankAccountId != null) sp.put("cash_bank_account_id", pl.cashBankAccountId);
                sp.put("reference", pl.reference);
                sp.put("created_at", now);
                db.insertOrThrow("sale_payments", null, sp);

                String drAccount = "1010"; // Cash default
                if ("CREDIT".equals(pl.method)) {
                    drAccount = "1100"; // Accounts Receivable
                } else if ("CARD".equals(pl.method) || "BANK_TRANSFER".equals(pl.method)) {
                    drAccount = "1020"; // Bank
                }
                if (pl.cashBankAccountId != null && !"CREDIT".equals(pl.method)) {
                    try (Cursor c = db.rawQuery("SELECT account_code FROM cash_bank_accounts WHERE id = ?",
                            new String[]{String.valueOf(pl.cashBankAccountId)})) {
                        if (c.moveToFirst()) drAccount = c.getString(0);
                    }
                }
                jLines.add(new AccountingService.JournalLineInput(drAccount, alloc, 0, invoiceNo + " " + pl.method));
            }

            if (dueCents > 0 && customerId != null && customerId > 0) {
                db.execSQL("UPDATE customers SET balance_cents = balance_cents + ? WHERE id = ?",
                        new Object[]{dueCents, customerId});
            }

            // Sales Revenue & Discounts & Tax
            long grossRevenue = profile.taxInclusive ? (subtotal - taxCents) : subtotal;
            long totalDiscount = lineDisc + effBillDisc;
            if (totalDiscount > 0) {
                jLines.add(new AccountingService.JournalLineInput("4030", totalDiscount, 0, "Discounts " + invoiceNo));
            }
            jLines.add(new AccountingService.JournalLineInput("4010", 0, grossRevenue + (profile.taxInclusive ? taxCents : 0),
                    "Sales " + invoiceNo));
            if (taxCents > 0 && !profile.taxInclusive) {
                jLines.add(new AccountingService.JournalLineInput("2100", 0, taxCents, "Output Tax " + invoiceNo));
            } else if (taxCents > 0) {
                // Adjust inclusive tax out of 4010
                jLines.remove(jLines.size() - 1);
                jLines.add(new AccountingService.JournalLineInput("4010", 0, subtotal - taxCents, "Sales net of tax " + invoiceNo));
                jLines.add(new AccountingService.JournalLineInput("2100", 0, taxCents, "Output Tax " + invoiceNo));
            }

            // Perpetual inventory COGS journal lines
            if (totalCogs > 0) {
                jLines.add(new AccountingService.JournalLineInput("5010", totalCogs, 0, "COGS " + invoiceNo));
                jLines.add(new AccountingService.JournalLineInput("1200", 0, totalCogs, "Inventory out " + invoiceNo));
            }

            long journalId = accounting.postJournalTx(db, saleDate, "SALE", saleId,
                    "Sale " + invoiceNo, invoiceNo, true, cashierId, jLines);

            ContentValues upd = new ContentValues();
            upd.put("cogs_cents", totalCogs);
            upd.put("journal_id", journalId);
            db.update("sales", upd, "id = ?", new String[]{String.valueOf(saleId)});

            db.setTransactionSuccessful();

            SaleResult res = new SaleResult();
            res.saleId = saleId;
            res.invoiceNo = invoiceNo;
            res.totalCents = grandTotal;
            res.paidCents = totalPaid;
            res.changeCents = changeCents;
            res.dueCents = dueCents;
            return res;
        } finally {
            db.endTransaction();
        }
    }

    /** Saves current cart as a persistent Held Bill draft in SQLite (no stock/accounting impact). */
    public long holdBill(String label, List<CartItem> items, long billDiscountCents, Long customerId,
                         long cashierId, String cashierName, String notes) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Cannot hold an empty cart.");
        }
        long now = System.currentTimeMillis();
        long subtotal = 0L;
        for (CartItem ci : items) subtotal += ci.getLineTotalCents();
        long total = Math.max(0L, subtotal - billDiscountCents);

        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            String holdCode = dbHelper.nextSequence(db, "hold_prefix", "hold_seq", 5);
            ContentValues hb = new ContentValues();
            hb.put("hold_code", holdCode);
            hb.put("label", (label == null || label.trim().isEmpty()) ? holdCode : label.trim());
            if (customerId != null && customerId > 0) hb.put("customer_id", customerId);
            hb.put("cashier_id", cashierId);
            hb.put("cashier_name", cashierName);
            hb.put("bill_discount_cents", billDiscountCents);
            hb.put("total_cents", total);
            hb.put("item_count", items.size());
            hb.put("notes", notes);
            hb.put("created_at", now);
            hb.put("updated_at", now);
            long heldId = db.insertOrThrow("held_bills", null, hb);

            for (CartItem ci : items) {
                ContentValues hbl = new ContentValues();
                hbl.put("held_bill_id", heldId);
                hbl.put("product_id", ci.productId);
                hbl.put("product_name", ci.name);
                hbl.put("sku", ci.sku);
                hbl.put("unit", ci.unit);
                hbl.put("allow_fractional", ci.allowFractional ? 1 : 0);
                hbl.put("qty_milli", ci.qtyMilli);
                hbl.put("original_price_cents", ci.originalPriceCents);
                hbl.put("unit_price_cents", ci.unitPriceCents);
                hbl.put("discount_cents", ci.discountCents);
                hbl.put("discount_bps", ci.discountBps);
                hbl.put("override_reason", ci.overrideReason);
                db.insertOrThrow("held_bill_lines", null, hbl);
            }
            db.setTransactionSuccessful();
            return heldId;
        } finally {
            db.endTransaction();
        }
    }

    public List<CartItem> loadHeldBillItems(long heldBillId) {
        List<CartItem> items = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT product_id, product_name, sku, unit, allow_fractional, " +
                "qty_milli, original_price_cents, unit_price_cents, discount_cents, discount_bps, override_reason " +
                "FROM held_bill_lines WHERE held_bill_id = ?", new String[]{String.valueOf(heldBillId)})) {
            while (c.moveToNext()) {
                CartItem ci = new CartItem();
                ci.productId = c.getLong(0);
                ci.name = c.getString(1);
                ci.sku = c.getString(2);
                ci.unit = c.getString(3);
                ci.allowFractional = c.getInt(4) == 1;
                ci.qtyMilli = c.getLong(5);
                ci.originalPriceCents = c.getLong(6);
                ci.unitPriceCents = c.getLong(7);
                ci.discountCents = c.getLong(8);
                ci.discountBps = c.getInt(9);
                ci.overrideReason = c.getString(10);
                items.add(ci);
            }
        }
        return items;
    }

    public void deleteHeldBill(long heldBillId) {
        dbHelper.getWritableDatabase().delete("held_bills", "id = ?", new String[]{String.valueOf(heldBillId)});
    }

    /** Processes a partial or full sales return linked to original invoice atomically. */
    public long processSaleReturn(long saleLineId, long returnQtyMilli, String disposition,
                                  String refundMethod, String reason, long userId, String userName) {
        if (returnQtyMilli <= 0) throw new IllegalArgumentException("Return qty must be positive.");
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            long saleId, productId, soldQty, alreadyRet, unitPrice, unitCost, lineTotal;
            String invoiceNo;
            try (Cursor c = db.rawQuery(
                    "SELECT sl.sale_id, sl.product_id, sl.qty_milli, sl.returned_qty_milli, " +
                            "sl.unit_price_cents, sl.unit_cost_cents, sl.line_total_cents, s.invoice_no " +
                            "FROM sale_lines sl JOIN sales s ON s.id = sl.sale_id WHERE sl.id = ?",
                    new String[]{String.valueOf(saleLineId)})) {
                if (!c.moveToFirst()) throw new IllegalArgumentException("Sale line not found.");
                saleId = c.getLong(0);
                productId = c.getLong(1);
                soldQty = c.getLong(2);
                alreadyRet = c.getLong(3);
                unitPrice = c.getLong(4);
                unitCost = c.getLong(5);
                lineTotal = c.getLong(6);
                invoiceNo = c.getString(7);
            }
            if (returnQtyMilli > (soldQty - alreadyRet)) {
                throw new IllegalArgumentException("Return qty exceeds unreturned qty (" +
                        MoneyUtils.formatQty(soldQty - alreadyRet) + ").");
            }

            long refundCents = Math.round((lineTotal * (double) returnQtyMilli) / soldQty);
            long costCents = MoneyUtils.multiplyQtyPrice(returnQtyMilli, unitCost);
            String retDate = DateUtils.todayDate(dbHelper.getTimezone());
            String retNo = dbHelper.nextSequence(db, "return_prefix", "return_seq", 6);
            long now = System.currentTimeMillis();

            ContentValues r = new ContentValues();
            r.put("return_no", retNo);
            r.put("return_type", "SALE_RETURN");
            r.put("original_id", saleId);
            r.put("original_ref", invoiceNo);
            r.put("return_date", retDate);
            r.put("refund_method", refundMethod);
            r.put("total_cents", refundCents);
            r.put("reason", reason);
            r.put("user_id", userId);
            r.put("created_at", now);
            long retId = db.insertOrThrow("returns", null, r);

            ContentValues rl = new ContentValues();
            rl.put("return_id", retId);
            rl.put("original_line_id", saleLineId);
            rl.put("product_id", productId);
            rl.put("qty_milli", returnQtyMilli);
            rl.put("unit_price_cents", unitPrice);
            rl.put("line_total_cents", refundCents);
            rl.put("disposition", disposition);
            db.insertOrThrow("return_lines", null, rl);

            db.execSQL("UPDATE sale_lines SET returned_qty_milli = returned_qty_milli + ? WHERE id = ?",
                    new Object[]{returnQtyMilli, saleLineId});

            // Restock if condition is RESTOCK
            if ("RESTOCK".equals(disposition)) {
                ContentValues b = new ContentValues();
                b.put("product_id", productId);
                b.put("batch_no", "RET-" + retNo);
                b.put("purchase_date", retDate);
                b.put("cost_cents", unitCost);
                b.put("received_qty_milli", returnQtyMilli);
                b.put("available_qty_milli", returnQtyMilli);
                b.put("status", "ACTIVE");
                b.put("created_at", now);
                long bId = db.insertOrThrow("batches", null, b);

                ContentValues mv = new ContentValues();
                mv.put("product_id", productId);
                mv.put("batch_id", bId);
                mv.put("qty_delta_milli", returnQtyMilli);
                mv.put("movement_type", "SALE_RETURN");
                mv.put("source_type", "RETURN");
                mv.put("source_id", retId);
                mv.put("unit_cost_cents", unitCost);
                mv.put("reason", reason);
                mv.put("user_id", userId);
                mv.put("created_at", now);
                db.insertOrThrow("stock_movements", null, mv);
            }

            // Reversal journal
            String crAcc = "BANK".equals(refundMethod) ? "1020"
                    : ("CREDIT_NOTE".equals(refundMethod) ? "1100" : "1010");
            List<AccountingService.JournalLineInput> jLines = new ArrayList<>();
            jLines.add(new AccountingService.JournalLineInput("4020", refundCents, 0, "Return " + retNo));
            jLines.add(new AccountingService.JournalLineInput(crAcc, 0, refundCents, "Refund " + retNo));
            if ("RESTOCK".equals(disposition) && costCents > 0) {
                jLines.add(new AccountingService.JournalLineInput("1200", costCents, 0, "Restock " + retNo));
                jLines.add(new AccountingService.JournalLineInput("5010", 0, costCents, "COGS reversal " + retNo));
            }
            long jId = accounting.postJournalTx(db, retDate, "SALE_RETURN", retId,
                    "Sale Return " + retNo + " (" + invoiceNo + ")", retNo, true, userId, jLines);
            db.execSQL("UPDATE returns SET journal_id = ? WHERE id = ?", new Object[]{jId, retId});
            db.execSQL("UPDATE sales SET status = 'PARTIAL_RETURN' WHERE id = ?", new Object[]{saleId});

            dbHelper.logAudit(db, userId, userName, "SALE_RETURN", "returns", String.valueOf(retId),
                    invoiceNo, retNo + " " + MoneyUtils.formatPlain(refundCents), reason);
            db.setTransactionSuccessful();
            return retId;
        } finally {
            db.endTransaction();
        }
    }

    private String getSettingTx(SQLiteDatabase db, String key) {
        try (Cursor c = db.rawQuery("SELECT value FROM app_settings WHERE key = ?", new String[]{key})) {
            if (c.moveToFirst()) return c.getString(0);
        }
        return null;
    }

    private String nvl(String s) { return s == null ? "" : s; }
}
