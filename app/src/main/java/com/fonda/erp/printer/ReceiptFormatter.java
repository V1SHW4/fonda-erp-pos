package com.fonda.erp.printer;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.model.BusinessProfile;
import com.fonda.erp.util.DateUtils;
import com.fonda.erp.util.MoneyUtils;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Formats thermal receipts for 58 mm (32 cols) or 80 mm (48 cols) printers.
 * Always prints historical business snapshot and mandatory Fonda ERP Solutions footer.
 */
public final class ReceiptFormatter {
    public static final String FONDA_FOOTER_1 = "Developed by Fonda ERP Solutions";
    public static final String FONDA_FOOTER_2 = "Contact: 077 079 6435";

    private ReceiptFormatter() {}

    public static String buildReceiptText(DatabaseHelper dbHelper, long saleId, boolean isReprint, int widthMm) {
        int cols = (widthMm <= 58) ? 32 : 48;
        String sep = repeat("-", cols);
        StringBuilder sb = new StringBuilder();

        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String invoiceNo = "", cashier = "", customer = "", snapshotJson = "{}", cur = "LKR", tz = "Asia/Colombo";
        long createdAt = 0, subtotal = 0, lineDisc = 0, billDisc = 0, tax = 0, total = 0, paid = 0, change = 0, due = 0;

        try (Cursor c = db.rawQuery(
                "SELECT invoice_no, cashier_name_snapshot, customer_name_snapshot, business_snapshot_json, " +
                        "subtotal_cents, line_discount_cents, bill_discount_cents, tax_cents, total_cents, " +
                        "paid_cents, change_cents, due_cents, created_at FROM sales WHERE id = ?",
                new String[]{String.valueOf(saleId)})) {
            if (!c.moveToFirst()) return "Invoice not found.";
            invoiceNo = nvl(c.getString(0));
            cashier = nvl(c.getString(1));
            customer = nvl(c.getString(2));
            snapshotJson = nvl(c.getString(3));
            subtotal = c.getLong(4);
            lineDisc = c.getLong(5);
            billDisc = c.getLong(6);
            tax = c.getLong(7);
            total = c.getLong(8);
            paid = c.getLong(9);
            change = c.getLong(10);
            due = c.getLong(11);
            createdAt = c.getLong(12);
        }

        tz = dbHelper.getTimezone();
        String bizName = "SHOP NAME", address = "", phone = "", website = "", footer = "Thank you. Please visit again.";
        try {
            JSONObject o = new JSONObject(snapshotJson);
            bizName = o.optString("business_name", bizName);
            address = o.optString("address", "");
            phone = o.optString("phone", "");
            website = o.optString("website", "");
            cur = o.optString("currency", "LKR");
            footer = o.optString("receipt_footer", footer);
        } catch (Exception ignored) {}

        sb.append(center(bizName.toUpperCase(), cols)).append("\n");
        if (!address.isEmpty()) sb.append(center(address, cols)).append("\n");
        String contactLine = phone;
        if (!website.isEmpty()) contactLine = contactLine.isEmpty() ? website : (contactLine + " | " + website);
        if (!contactLine.isEmpty()) sb.append(center(contactLine, cols)).append("\n");
        if (isReprint) sb.append(center("*** DUPLICATE / REPRINT ***", cols)).append("\n");
        sb.append(sep).append("\n");
        sb.append("Invoice No: ").append(invoiceNo).append("\n");
        sb.append("Date: ").append(DateUtils.formatReceiptDateTime(createdAt, tz)).append("\n");
        sb.append("Cashier: ").append(cashier).append("\n");
        if (!customer.isEmpty() && !"Walk-in Customer".equals(customer)) {
            sb.append("Customer: ").append(customer).append("\n");
        }
        sb.append(sep).append("\n");
        sb.append(leftRight("ITEM  QTY x PRICE", "TOTAL", cols)).append("\n");
        sb.append(sep).append("\n");

        try (Cursor c = db.rawQuery(
                "SELECT product_name_snapshot, qty_milli, unit_price_cents, discount_cents, line_total_cents " +
                        "FROM sale_lines WHERE sale_id = ?", new String[]{String.valueOf(saleId)})) {
            while (c.moveToNext()) {
                String name = nvl(c.getString(0));
                String qty = MoneyUtils.formatQty(c.getLong(1));
                String price = MoneyUtils.formatPlain(c.getLong(2));
                long disc = c.getLong(3);
                String lineTot = MoneyUtils.formatPlain(c.getLong(4));
                sb.append(truncate(name, cols)).append("\n");
                String detail = "  " + qty + " x " + price + (disc > 0 ? " (-" + MoneyUtils.formatPlain(disc) + ")" : "");
                sb.append(leftRight(detail, lineTot, cols)).append("\n");
            }
        }

        sb.append(sep).append("\n");
        sb.append(leftRight("Subtotal:", cur + " " + MoneyUtils.formatPlain(subtotal), cols)).append("\n");
        long totalDisc = lineDisc + billDisc;
        if (totalDisc > 0) {
            sb.append(leftRight("Discount:", "-" + MoneyUtils.formatPlain(totalDisc), cols)).append("\n");
        }
        if (tax > 0) {
            sb.append(leftRight("Tax:", MoneyUtils.formatPlain(tax), cols)).append("\n");
        }
        sb.append(leftRight("GRAND TOTAL:", cur + " " + MoneyUtils.formatPlain(total), cols)).append("\n");
        sb.append(sep).append("\n");

        try (Cursor c = db.rawQuery("SELECT method, amount_cents FROM sale_payments WHERE sale_id = ?",
                new String[]{String.valueOf(saleId)})) {
            while (c.moveToNext()) {
                sb.append(leftRight("Pay (" + c.getString(0) + "):", MoneyUtils.formatPlain(c.getLong(1)), cols)).append("\n");
            }
        }
        if (paid > 0) sb.append(leftRight("Paid:", MoneyUtils.formatPlain(paid), cols)).append("\n");
        if (change > 0) sb.append(leftRight("Change:", MoneyUtils.formatPlain(change), cols)).append("\n");
        if (due > 0) sb.append(leftRight("Balance Due:", MoneyUtils.formatPlain(due), cols)).append("\n");

        sb.append(sep).append("\n");
        if (!footer.isEmpty()) sb.append(center(footer, cols)).append("\n");
        sb.append("\n");
        // MANDATORY developer attribution per SRS §16.2 (non-removable)
        sb.append(center(FONDA_FOOTER_1, cols)).append("\n");
        sb.append(center(FONDA_FOOTER_2, cols)).append("\n");
        sb.append("\n\n");
        return sb.toString();
    }

    public static String buildPreviewFromProfile(BusinessProfile p, int widthMm) {
        int cols = (widthMm <= 58) ? 32 : 48;
        String sep = repeat("-", cols);
        StringBuilder sb = new StringBuilder();
        sb.append(center(p.businessName.isEmpty() ? "YOUR SHOP NAME" : p.businessName.toUpperCase(), cols)).append("\n");
        if (!p.address.isEmpty()) sb.append(center(p.address, cols)).append("\n");
        String contact = p.phone;
        if (!p.website.isEmpty()) contact = contact.isEmpty() ? p.website : contact + " | " + p.website;
        if (!contact.isEmpty()) sb.append(center(contact, cols)).append("\n");
        sb.append(sep).append("\n");
        sb.append("Invoice No: INV-000001\n");
        sb.append("Date: ").append(DateUtils.formatReceiptDateTime(System.currentTimeMillis(), p.timezone)).append("\n");
        sb.append(sep).append("\n");
        sb.append(leftRight("Sample Item  2 x 100.00", "200.00", cols)).append("\n");
        sb.append(sep).append("\n");
        sb.append(leftRight("GRAND TOTAL:", p.currency + " 200.00", cols)).append("\n");
        sb.append(sep).append("\n");
        sb.append(center(p.receiptFooter.isEmpty() ? "Thank you. Please visit again." : p.receiptFooter, cols)).append("\n\n");
        sb.append(center(FONDA_FOOTER_1, cols)).append("\n");
        sb.append(center(FONDA_FOOTER_2, cols)).append("\n");
        return sb.toString();
    }

    public static byte[] toEscPosBytes(String text, boolean cut, boolean openDrawer) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(new byte[]{0x1B, 0x40}); // ESC @ init
            if (openDrawer) {
                out.write(new byte[]{0x1B, 0x70, 0x00, 0x19, (byte) 0xFA}); // Drawer pulse
            }
            out.write(text.getBytes(StandardCharsets.US_ASCII));
            out.write(new byte[]{0x0A, 0x0A, 0x0A});
            if (cut) {
                out.write(new byte[]{0x1D, 0x56, 0x42, 0x00}); // Partial cut
            }
            return out.toByteArray();
        } catch (Exception e) {
            return text.getBytes(StandardCharsets.UTF_8);
        }
    }

    private static String repeat(String s, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(s);
        return b.toString();
    }

    private static String center(String s, int width) {
        if (s == null) return "";
        if (s.length() >= width) return s.substring(0, width);
        int pad = (width - s.length()) / 2;
        return repeat(" ", pad) + s;
    }

    private static String leftRight(String l, String r, int width) {
        if (l.length() + r.length() + 1 > width) {
            int maxL = Math.max(1, width - r.length() - 1);
            l = l.substring(0, Math.min(l.length(), maxL));
        }
        int spaces = Math.max(1, width - l.length() - r.length());
        return l + repeat(" ", spaces) + r;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String nvl(String s) { return s == null ? "" : s; }
}
