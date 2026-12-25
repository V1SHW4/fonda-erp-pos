package com.fonda.erp.service;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.util.DateUtils;
import java.util.ArrayList;
import java.util.List;

/**
 * Genuine double-entry accounting engine. Rejects unbalanced journals.
 * Posted journals are immutable; corrections use reversal entries.
 */
public class AccountingService {
    public static class JournalLineInput {
        public final String accountCode;
        public final long debitCents;
        public final long creditCents;
        public final String memo;

        public JournalLineInput(String accountCode, long debitCents, long creditCents, String memo) {
            this.accountCode = accountCode;
            this.debitCents = debitCents;
            this.creditCents = creditCents;
            this.memo = memo;
        }
    }

    public static class TrialBalanceRow {
        public String code;
        public String name;
        public String type;
        public long debitCents;
        public long creditCents;
    }

    private final DatabaseHelper dbHelper;

    public AccountingService(DatabaseHelper dbHelper) {
        this.dbHelper = dbHelper;
    }

    /** Posts a balanced journal inside an existing DB transaction. Throws if unbalanced. */
    public long postJournalTx(SQLiteDatabase db, String entryDate, String sourceType, Long sourceId,
                              String narration, String reference, boolean isSystem,
                              long userId, List<JournalLineInput> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("Journal must contain at least two lines.");
        }
        long totalDebit = 0L;
        long totalCredit = 0L;
        List<JournalLineInput> nonZero = new ArrayList<>();
        for (JournalLineInput l : lines) {
            if (l.debitCents < 0 || l.creditCents < 0) {
                throw new IllegalArgumentException("Debit/credit cannot be negative.");
            }
            if (l.debitCents == 0 && l.creditCents == 0) continue;
            totalDebit += l.debitCents;
            totalCredit += l.creditCents;
            nonZero.add(l);
        }
        if (nonZero.isEmpty()) {
            throw new IllegalArgumentException("Journal has no non-zero entries.");
        }
        if (totalDebit != totalCredit) {
            throw new IllegalArgumentException("Unbalanced journal rejected! Debits ("
                    + totalDebit + ") != Credits (" + totalCredit + ")");
        }

        // Check period lock
        String lockedUntil = getSettingInTx(db, "period_locked_until");
        if (lockedUntil != null && !lockedUntil.isEmpty() && entryDate.compareTo(lockedUntil) <= 0) {
            throw new IllegalStateException("Accounting period is locked until " + lockedUntil);
        }

        String voucherNo = dbHelper.nextSequence(db, "voucher_prefix", "voucher_seq", 6);
        ContentValues je = new ContentValues();
        je.put("voucher_no", voucherNo);
        je.put("entry_date", entryDate);
        je.put("source_type", sourceType);
        if (sourceId != null) je.put("source_id", sourceId);
        je.put("narration", narration);
        je.put("reference", reference);
        je.put("status", "POSTED");
        je.put("is_system", isSystem ? 1 : 0);
        je.put("user_id", userId);
        je.put("created_at", System.currentTimeMillis());

        long journalId = db.insertOrThrow("journal_entries", null, je);
        for (JournalLineInput l : nonZero) {
            ContentValues jl = new ContentValues();
            jl.put("journal_id", journalId);
            jl.put("account_code", l.accountCode);
            jl.put("debit_cents", l.debitCents);
            jl.put("credit_cents", l.creditCents);
            jl.put("memo", l.memo);
            db.insertOrThrow("journal_lines", null, jl);
        }
        return journalId;
    }

    /** Posts a manual journal entry in its own atomic transaction. */
    public long postManualJournal(String entryDate, String narration, String reference,
                                  long userId, String userName, List<JournalLineInput> lines) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            long id = postJournalTx(db, entryDate, "MANUAL", null, narration, reference, false, userId, lines);
            dbHelper.logAudit(db, userId, userName, "JOURNAL_POST", "journal_entries", String.valueOf(id),
                    null, narration, "Manual journal posted");
            db.setTransactionSuccessful();
            return id;
        } finally {
            db.endTransaction();
        }
    }

    /** Reverses a posted journal immutably (never hard-deletes). */
    public long reverseJournal(long journalId, String reason, long userId, String userName) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            String voucherNo;
            String status;
            try (Cursor c = db.rawQuery("SELECT voucher_no, status FROM journal_entries WHERE id = ?",
                    new String[]{String.valueOf(journalId)})) {
                if (!c.moveToFirst()) throw new IllegalArgumentException("Journal not found.");
                voucherNo = c.getString(0);
                status = c.getString(1);
            }
            if ("REVERSED".equals(status)) {
                throw new IllegalStateException("Journal is already reversed.");
            }
            List<JournalLineInput> revLines = new ArrayList<>();
            try (Cursor c = db.rawQuery("SELECT account_code, debit_cents, credit_cents, memo FROM journal_lines WHERE journal_id = ?",
                    new String[]{String.valueOf(journalId)})) {
                while (c.moveToNext()) {
                    // Swap debit and credit to reverse
                    revLines.add(new JournalLineInput(c.getString(0), c.getLong(2), c.getLong(1),
                            "Reversal of " + voucherNo));
                }
            }
            long revId = postJournalTx(db, DateUtils.todayDate(dbHelper.getTimezone()),
                    "REVERSAL", journalId, "Reversal of " + voucherNo + ": " + reason,
                    voucherNo, false, userId, revLines);

            ContentValues upd = new ContentValues();
            upd.put("status", "REVERSED");
            upd.put("reversed_by_id", revId);
            db.update("journal_entries", upd, "id = ?", new String[]{String.valueOf(journalId)});

            dbHelper.logAudit(db, userId, userName, "JOURNAL_REVERSE", "journal_entries",
                    String.valueOf(journalId), voucherNo, "Reversed by ID " + revId, reason);
            db.setTransactionSuccessful();
            return revId;
        } finally {
            db.endTransaction();
        }
    }

    /** Posts a Receipt, Payment, Expense, Cash-in, Cash-out, or Transfer voucher atomically. */
    public long postVoucher(String voucherType, String date, long cashBankAccountId,
                            String contraAccountCode, long amountCents, String paymentMethod,
                            String reference, String narration, String partyType, Long partyId,
                            long userId, String userName) {
        if (amountCents <= 0) throw new IllegalArgumentException("Amount must be greater than zero.");
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            String cbCode;
            try (Cursor c = db.rawQuery("SELECT account_code FROM cash_bank_accounts WHERE id = ?",
                    new String[]{String.valueOf(cashBankAccountId)})) {
                if (!c.moveToFirst()) throw new IllegalArgumentException("Cash/bank account not found.");
                cbCode = c.getString(0);
            }
            List<JournalLineInput> lines = new ArrayList<>();
            boolean isInflow = "RECEIPT".equals(voucherType) || "CASH_IN".equals(voucherType);
            if (isInflow) {
                lines.add(new JournalLineInput(cbCode, amountCents, 0, narration));
                lines.add(new JournalLineInput(contraAccountCode, 0, amountCents, narration));
            } else {
                // PAYMENT, EXPENSE, CASH_OUT, TRANSFER (out of cbCode into contraAccountCode)
                lines.add(new JournalLineInput(contraAccountCode, amountCents, 0, narration));
                lines.add(new JournalLineInput(cbCode, 0, amountCents, narration));
            }
            long journalId = postJournalTx(db, date, voucherType, null, narration, reference, true, userId, lines);
            String vNo = dbHelper.nextSequence(db, "voucher_prefix", "voucher_seq", 6);
            ContentValues v = new ContentValues();
            v.put("voucher_no", vNo);
            v.put("voucher_type", voucherType);
            v.put("voucher_date", date);
            v.put("party_type", partyType);
            if (partyId != null) v.put("party_id", partyId);
            v.put("cash_bank_account_id", cashBankAccountId);
            v.put("contra_account_code", contraAccountCode);
            v.put("payment_method", paymentMethod);
            v.put("amount_cents", amountCents);
            v.put("reference", reference);
            v.put("narration", narration);
            v.put("status", "POSTED");
            v.put("journal_id", journalId);
            v.put("user_id", userId);
            v.put("created_at", System.currentTimeMillis());
            long vId = db.insertOrThrow("vouchers", null, v);

            // Update party balance if applicable
            if ("CUSTOMER".equals(partyType) && partyId != null && "RECEIPT".equals(voucherType)) {
                db.execSQL("UPDATE customers SET balance_cents = balance_cents - ? WHERE id = ?",
                        new Object[]{amountCents, partyId});
            } else if ("SUPPLIER".equals(partyType) && partyId != null && "PAYMENT".equals(voucherType)) {
                db.execSQL("UPDATE suppliers SET balance_cents = balance_cents - ? WHERE id = ?",
                        new Object[]{amountCents, partyId});
            }

            dbHelper.logAudit(db, userId, userName, "VOUCHER_" + voucherType, "vouchers",
                    String.valueOf(vId), null, vNo + " " + amountCents, narration);
            db.setTransactionSuccessful();
            return vId;
        } finally {
            db.endTransaction();
        }
    }

    /** Reverses a posted voucher with PIN-authorized audit trail. */
    public void reverseVoucher(long voucherId, String reason, long userId, String userName) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            long journalId;
            String vNo, status, vType, partyType;
            long partyId, amount;
            try (Cursor c = db.rawQuery(
                    "SELECT journal_id, voucher_no, status, voucher_type, party_type, party_id, amount_cents FROM vouchers WHERE id = ?",
                    new String[]{String.valueOf(voucherId)})) {
                if (!c.moveToFirst()) throw new IllegalArgumentException("Voucher not found.");
                journalId = c.getLong(0);
                vNo = c.getString(1);
                status = c.getString(2);
                vType = c.getString(3);
                partyType = c.isNull(4) ? "" : c.getString(4);
                partyId = c.isNull(5) ? 0L : c.getLong(5);
                amount = c.getLong(6);
            }
            if ("REVERSED".equals(status)) throw new IllegalStateException("Voucher already reversed.");

            // Reverse linked journal
            List<JournalLineInput> revLines = new ArrayList<>();
            try (Cursor c = db.rawQuery(
                    "SELECT account_code, debit_cents, credit_cents FROM journal_lines WHERE journal_id = ?",
                    new String[]{String.valueOf(journalId)})) {
                while (c.moveToNext()) {
                    revLines.add(new JournalLineInput(c.getString(0), c.getLong(2), c.getLong(1),
                            "Reversal of " + vNo));
                }
            }
            postJournalTx(db, DateUtils.todayDate(dbHelper.getTimezone()), "REVERSAL", voucherId,
                    "Void/Reverse " + vNo + ": " + reason, vNo, true, userId, revLines);

            ContentValues upd = new ContentValues();
            upd.put("status", "REVERSED");
            db.update("vouchers", upd, "id = ?", new String[]{String.valueOf(voucherId)});

            if ("CUSTOMER".equals(partyType) && partyId > 0 && "RECEIPT".equals(vType)) {
                db.execSQL("UPDATE customers SET balance_cents = balance_cents + ? WHERE id = ?",
                        new Object[]{amount, partyId});
            } else if ("SUPPLIER".equals(partyType) && partyId > 0 && "PAYMENT".equals(vType)) {
                db.execSQL("UPDATE suppliers SET balance_cents = balance_cents + ? WHERE id = ?",
                        new Object[]{amount, partyId});
            }

            dbHelper.logAudit(db, userId, userName, "VOUCHER_REVERSE", "vouchers",
                    String.valueOf(voucherId), vNo, "REVERSED", reason);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public List<TrialBalanceRow> getTrialBalance(String upToDate) {
        List<TrialBalanceRow> rows = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT a.code, a.name, a.type, " +
                "COALESCE(SUM(jl.debit_cents), 0) AS dr, " +
                "COALESCE(SUM(jl.credit_cents), 0) AS cr " +
                "FROM accounts a " +
                "LEFT JOIN journal_lines jl ON jl.account_code = a.code " +
                "LEFT JOIN journal_entries je ON je.id = jl.journal_id " +
                (upToDate != null && !upToDate.isEmpty() ? "AND je.entry_date <= ? " : "") +
                "WHERE a.active = 1 " +
                "GROUP BY a.code, a.name, a.type " +
                "HAVING dr > 0 OR cr > 0 " +
                "ORDER BY a.code";
        String[] args = (upToDate != null && !upToDate.isEmpty()) ? new String[]{upToDate} : null;
        try (Cursor c = db.rawQuery(sql, args)) {
            while (c.moveToNext()) {
                TrialBalanceRow r = new TrialBalanceRow();
                r.code = c.getString(0);
                r.name = c.getString(1);
                r.type = c.getString(2);
                r.debitCents = c.getLong(3);
                r.creditCents = c.getLong(4);
                rows.add(r);
            }
        }
        return rows;
    }

    public long getAccountBalance(String accountCode, String normalBalance, String upToDate) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT COALESCE(SUM(jl.debit_cents), 0), COALESCE(SUM(jl.credit_cents), 0) " +
                "FROM journal_lines jl JOIN journal_entries je ON je.id = jl.journal_id " +
                "WHERE jl.account_code = ?" +
                (upToDate != null && !upToDate.isEmpty() ? " AND je.entry_date <= ?" : "");
        String[] args = (upToDate != null && !upToDate.isEmpty())
                ? new String[]{accountCode, upToDate} : new String[]{accountCode};
        try (Cursor c = db.rawQuery(sql, args)) {
            if (c.moveToFirst()) {
                long dr = c.getLong(0);
                long cr = c.getLong(1);
                return "CREDIT".equals(normalBalance) ? (cr - dr) : (dr - cr);
            }
        }
        return 0L;
    }

    private String getSettingInTx(SQLiteDatabase db, String key) {
        try (Cursor c = db.rawQuery("SELECT value FROM app_settings WHERE key = ?", new String[]{key})) {
            if (c.moveToFirst()) return c.getString(0);
        }
        return null;
    }
}
