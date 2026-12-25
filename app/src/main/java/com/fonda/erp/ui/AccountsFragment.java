package com.fonda.erp.ui;

import android.app.AlertDialog;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.service.AccountingService;
import com.fonda.erp.util.DateUtils;
import com.fonda.erp.util.MoneyUtils;
import com.fonda.erp.widget.NumericKeypadDialog;
import com.fonda.erp.widget.PinAuthDialog;
import java.util.List;

/** Double-entry Accounting hub: Cash/Bank balances, Trial Balance, Vouchers, Transfers, Reversals. */
public class AccountsFragment extends Fragment {
    private DatabaseHelper dbHelper;
    private AccountingService service;
    private TextView tvBalances, tvTrialBalance;
    private LinearLayout llVouchers;
    private String currency;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        dbHelper = FondaApp.get().getDb();
        service = new AccountingService(dbHelper);
        currency = dbHelper.getCurrency();

        ScrollView sv = new ScrollView(requireContext());
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 20, 24, 24);

        tvBalances = new TextView(requireContext());
        tvBalances.setBackgroundResource(R.drawable.bg_yellow_badge);
        tvBalances.setPadding(20, 18, 20, 18);
        tvBalances.setTypeface(Typeface.MONOSPACE);
        tvBalances.setTextColor(Color.BLACK);
        root.addView(tvBalances);

        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.topMargin = 12;

        Button btnExp = actionBtn("New Expense", requireContext().getColor(R.color.fonda_yellow), requireContext().getColor(R.color.fonda_black));
        btnExp.setOnClickListener(v -> showVoucherDialog("EXPENSE", "6010", "Record Expense"));
        row.addView(btnExp);

        Button btnCashIn = actionBtn("Cash In", requireContext().getColor(R.color.fonda_black), Color.WHITE);
        btnCashIn.setOnClickListener(v -> showVoucherDialog("CASH_IN", "3010", "Cash In / Capital"));
        row.addView(btnCashIn);

        Button btnXfer = actionBtn("Transfer", Color.parseColor("#E5E7EB"), Color.BLACK);
        btnXfer.setOnClickListener(v -> showVoucherDialog("TRANSFER", "1020", "Cash to Bank Transfer"));
        row.addView(btnXfer);
        root.addView(row, rLp);

        TextView tbTitle = new TextView(requireContext());
        tbTitle.setText("Trial Balance (Posted Double-Entry Ledger)");
        tbTitle.setTypeface(null, Typeface.BOLD);
        tbTitle.setPadding(0, 20, 0, 6);
        tbTitle.setTextColor(Color.BLACK);
        root.addView(tbTitle);

        tvTrialBalance = new TextView(requireContext());
        tvTrialBalance.setTypeface(Typeface.MONOSPACE);
        tvTrialBalance.setTextSize(12f);
        tvTrialBalance.setBackgroundResource(R.drawable.bg_card);
        tvTrialBalance.setPadding(18, 16, 18, 16);
        tvTrialBalance.setTextColor(Color.BLACK);
        root.addView(tvTrialBalance);

        TextView vTitle = new TextView(requireContext());
        vTitle.setText("Recent Vouchers (tap to PIN-reverse)");
        vTitle.setTypeface(null, Typeface.BOLD);
        vTitle.setPadding(0, 20, 0, 6);
        vTitle.setTextColor(Color.BLACK);
        root.addView(vTitle);

        llVouchers = new LinearLayout(requireContext());
        llVouchers.setOrientation(LinearLayout.VERTICAL);
        root.addView(llVouchers);

        sv.addView(root);
        refresh();
        return sv;
    }

    private void refresh() {
        long cash = service.getAccountBalance("1010", "DEBIT", null);
        long bank = service.getAccountBalance("1020", "DEBIT", null);
        long ar = service.getAccountBalance("1100", "DEBIT", null);
        long ap = service.getAccountBalance("2010", "CREDIT", null);
        tvBalances.setText(String.format(
                "Cash Drawer:  %s %s\nBank Account: %s %s\nReceivables:  %s %s\nPayables:     %s %s",
                currency, MoneyUtils.formatAmount(cash),
                currency, MoneyUtils.formatAmount(bank),
                currency, MoneyUtils.formatAmount(ar),
                currency, MoneyUtils.formatAmount(ap)));

        List<AccountingService.TrialBalanceRow> tb = service.getTrialBalance(null);
        StringBuilder sb = new StringBuilder();
        long sumDr = 0, sumCr = 0;
        if (tb.isEmpty()) {
            sb.append("No posted journal entries yet.");
        } else {
            for (AccountingService.TrialBalanceRow r : tb) {
                sumDr += r.debitCents;
                sumCr += r.creditCents;
                sb.append(String.format("%-4s %-16s %9s %9s\n",
                        r.code, r.name.length() > 16 ? r.name.substring(0, 16) : r.name,
                        MoneyUtils.formatPlain(r.debitCents),
                        MoneyUtils.formatPlain(r.creditCents)));
            }
            sb.append("------------------------------------------\n");
            sb.append(String.format("%-21s %9s %9s\n", "TOTALS",
                    MoneyUtils.formatPlain(sumDr), MoneyUtils.formatPlain(sumCr)));
            sb.append(sumDr == sumCr ? "STATUS: BALANCED ✓" : "STATUS: UNBALANCED !");
        }
        tvTrialBalance.setText(sb.toString());

        llVouchers.removeAllViews();
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                "SELECT id, voucher_no, voucher_type, voucher_date, amount_cents, narration, status FROM vouchers ORDER BY id DESC LIMIT 20", null)) {
            while (c.moveToNext()) {
                long vid = c.getLong(0);
                String vNo = c.getString(1);
                String status = c.getString(6);
                TextView tv = new TextView(requireContext());
                tv.setText(vNo + " [" + c.getString(2) + "] " + c.getString(3) + "\n" +
                        MoneyUtils.formatCurrency(c.getLong(4), currency) + " • " + c.getString(5) + " • " + status);
                tv.setBackgroundResource(R.drawable.bg_card);
                tv.setPadding(18, 14, 18, 14);
                tv.setTextColor("REVERSED".equals(status) ? Color.GRAY : Color.BLACK);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 8;
                tv.setOnClickListener(v -> {
                    if ("REVERSED".equals(status)) return;
                    PinAuthDialog.request(requireContext(), "Reverse " + vNo, (uid, uname) -> {
                        EditText etReason = new EditText(requireContext());
                        etReason.setHint("Reason for reversal *");
                        new AlertDialog.Builder(requireContext())
                                .setTitle("Reverse Voucher " + vNo)
                                .setView(etReason)
                                .setPositiveButton("Reverse", (d, w) -> {
                                    try {
                                        service.reverseVoucher(vid, etReason.getText().toString().trim(), uid, uname);
                                        Toast.makeText(requireContext(), "Voucher reversed.", Toast.LENGTH_SHORT).show();
                                        refresh();
                                    } catch (Exception e) {
                                        Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_LONG).show();
                                    }
                                })
                                .setNegativeButton("Cancel", null).show();
                    });
                });
                llVouchers.addView(tv, lp);
            }
        }
    }

    private void showVoucherDialog(String vType, String contraCode, String title) {
        NumericKeypadDialog.showDecimal(requireContext(), title + " Amount", "0.00", val -> {
            long amt = MoneyUtils.parseMoney(val);
            if (amt <= 0) return;
            EditText etNote = new EditText(requireContext());
            etNote.setHint("Narration / description");
            new AlertDialog.Builder(requireContext())
                    .setTitle(title + " (" + MoneyUtils.formatCurrency(amt, currency) + ")")
                    .setView(etNote)
                    .setPositiveButton("Post", (d, w) -> {
                        try {
                            service.postVoucher(vType, DateUtils.todayDate(dbHelper.getTimezone()),
                                    1, contraCode, amt, "CASH", "",
                                    etNote.getText().toString().trim(), "NONE", null,
                                    FondaApp.get().getSession().getUserId(),
                                    FondaApp.get().getSession().getUserName());
                            Toast.makeText(requireContext(), "Voucher posted.", Toast.LENGTH_SHORT).show();
                            refresh();
                        } catch (Exception e) {
                            Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    })
                    .setNegativeButton("Cancel", null).show();
        });
    }

    private Button actionBtn(String text, int bg, int fg) {
        Button b = new Button(requireContext());
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12f);
        b.setBackgroundColor(bg);
        b.setTextColor(fg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 112, 1f);
        lp.setMargins(4, 0, 4, 0);
        b.setLayoutParams(lp);
        return b;
    }
}
