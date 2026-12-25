package com.fonda.erp.ui;

import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.model.BusinessProfile;
import com.fonda.erp.pdf.PdfExporter;
import com.fonda.erp.service.AccountingService;
import com.fonda.erp.service.PosService;
import com.fonda.erp.util.DateUtils;
import com.fonda.erp.util.MoneyUtils;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Reports & paginated PDF Export hub (Sales, Inventory, Trial Balance, P&L, Balance Sheet, Audit). */
public class ReportsActivity extends AppCompatActivity {
    private DatabaseHelper dbHelper;
    private AccountingService accounting;
    private BusinessProfile profile;
    private TextView tvOutput;
    private String lastTitle = "Report";
    private String[] lastHeaders = new String[]{"Col1"};
    private List<String[]> lastRows = new ArrayList<>();
    private String lastTotal = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Reports & PDF Exports");
        dbHelper = FondaApp.get().getDb();
        accounting = new AccountingService(dbHelper);
        profile = new PosService(dbHelper).loadProfile();

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 20, 24, 24);

        addReportBtn(root, "Sales Register (This Month)", this::loadSalesRegister);
        addReportBtn(root, "Inventory Stock & Valuation", this::loadStockReport);
        addReportBtn(root, "Low-Stock & Reorder Suggestions", this::loadLowStock);
        addReportBtn(root, "Trial Balance", this::loadTrialBalance);
        addReportBtn(root, "Profit & Loss Statement", this::loadProfitLoss);
        addReportBtn(root, "Balance Sheet", this::loadBalanceSheet);

        Button btnPdf = new Button(this);
        btnPdf.setText("Export & Share Current Report as PDF");
        btnPdf.setAllCaps(false);
        btnPdf.setTypeface(null, Typeface.BOLD);
        btnPdf.setBackgroundColor(getColor(R.color.fonda_yellow));
        btnPdf.setTextColor(getColor(R.color.fonda_black));
        btnPdf.setOnClickListener(v -> exportPdf());
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 120);
        pLp.topMargin = 14;
        pLp.bottomMargin = 12;
        root.addView(btnPdf, pLp);

        tvOutput = new TextView(this);
        tvOutput.setTypeface(Typeface.MONOSPACE);
        tvOutput.setTextSize(11f);
        tvOutput.setBackgroundResource(R.drawable.bg_card);
        tvOutput.setPadding(20, 18, 20, 18);
        tvOutput.setTextColor(Color.BLACK);
        tvOutput.setText("Select a report above.");
        root.addView(tvOutput);

        sv.addView(root);
        setContentView(sv);
    }

    private void addReportBtn(LinearLayout root, String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setBackgroundColor(getColor(R.color.surface_muted));
        b.setTextColor(getColor(R.color.fonda_black));
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 6;
        root.addView(b, lp);
    }

    private void loadSalesRegister() {
        String start = DateUtils.startOfMonth(profile.timezone);
        lastTitle = "Sales Register (" + start + " to today)";
        lastHeaders = new String[]{"Invoice", "Date", "Customer", "Total", "Paid"};
        lastRows = new ArrayList<>();
        long sum = 0;
        StringBuilder sb = new StringBuilder(lastTitle + "\n\n");
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                "SELECT invoice_no, sale_date, customer_name_snapshot, total_cents, paid_cents " +
                        "FROM sales WHERE sale_date >= ? ORDER BY id DESC", new String[]{start})) {
            while (c.moveToNext()) {
                long t = c.getLong(3); sum += t;
                String[] r = {c.getString(0), c.getString(1), c.getString(2),
                        MoneyUtils.formatPlain(t), MoneyUtils.formatPlain(c.getLong(4))};
                lastRows.add(r);
                sb.append(r[0]).append(" | ").append(r[1]).append(" | ").append(r[3]).append("\n");
            }
        }
        lastTotal = "TOTAL SALES: " + MoneyUtils.formatCurrency(sum, profile.currency);
        sb.append("\n").append(lastTotal);
        tvOutput.setText(sb.toString());
    }

    private void loadStockReport() {
        lastTitle = "Inventory Stock & Valuation";
        lastHeaders = new String[]{"SKU", "Product", "Stock", "Cost", "Value"};
        lastRows = new ArrayList<>();
        long totalVal = 0;
        StringBuilder sb = new StringBuilder(lastTitle + "\n\n");
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                "SELECT p.sku, p.name, " +
                        "COALESCE((SELECT SUM(b.available_qty_milli) FROM batches b WHERE b.product_id = p.id), 0), " +
                        "p.cost_cents FROM products p WHERE p.active = 1 ORDER BY p.name", null)) {
            while (c.moveToNext()) {
                long qty = c.getLong(2);
                long cost = c.getLong(3);
                long val = MoneyUtils.multiplyQtyPrice(Math.max(0, qty), cost);
                totalVal += val;
                String[] r = {c.getString(0), c.getString(1), MoneyUtils.formatQty(qty),
                        MoneyUtils.formatPlain(cost), MoneyUtils.formatPlain(val)};
                lastRows.add(r);
                sb.append(r[0]).append(" ").append(r[1]).append(": ").append(r[2]).append(" = ").append(r[4]).append("\n");
            }
        }
        lastTotal = "TOTAL STOCK VALUE: " + MoneyUtils.formatCurrency(totalVal, profile.currency);
        sb.append("\n").append(lastTotal);
        tvOutput.setText(sb.toString());
    }

    private void loadLowStock() {
        lastTitle = "Low-Stock Report";
        lastHeaders = new String[]{"SKU", "Product", "Stock", "Reorder"};
        lastRows = new ArrayList<>();
        StringBuilder sb = new StringBuilder(lastTitle + "\n\n");
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                "SELECT p.sku, p.name, " +
                        "COALESCE((SELECT SUM(b.available_qty_milli) FROM batches b WHERE b.product_id = p.id), 0) AS stk, " +
                        "p.reorder_level_milli FROM products p WHERE p.active = 1", null)) {
            while (c.moveToNext()) {
                long stk = c.getLong(2);
                long re = c.getLong(3);
                if (stk <= re) {
                    String[] r = {c.getString(0), c.getString(1), MoneyUtils.formatQty(stk), MoneyUtils.formatQty(re)};
                    lastRows.add(r);
                    sb.append(r[0]).append(" ").append(r[1]).append(" (").append(r[2]).append(" / min ").append(r[3]).append(")\n");
                }
            }
        }
        lastTotal = "Low-stock items: " + lastRows.size();
        sb.append("\n").append(lastTotal);
        tvOutput.setText(sb.toString());
    }

    private void loadTrialBalance() {
        lastTitle = "Trial Balance";
        lastHeaders = new String[]{"Code", "Account", "Debit", "Credit"};
        lastRows = new ArrayList<>();
        long dr = 0, cr = 0;
        StringBuilder sb = new StringBuilder(lastTitle + "\n\n");
        for (AccountingService.TrialBalanceRow r : accounting.getTrialBalance(null)) {
            dr += r.debitCents; cr += r.creditCents;
            String[] row = {r.code, r.name, MoneyUtils.formatPlain(r.debitCents), MoneyUtils.formatPlain(r.creditCents)};
            lastRows.add(row);
            sb.append(r.code).append(" ").append(r.name).append(" | Dr ").append(row[2]).append(" | Cr ").append(row[3]).append("\n");
        }
        lastTotal = "Dr: " + MoneyUtils.formatPlain(dr) + " | Cr: " + MoneyUtils.formatPlain(cr) +
                (dr == cr ? " (BALANCED)" : " (UNBALANCED)");
        sb.append("\n").append(lastTotal);
        tvOutput.setText(sb.toString());
    }

    private void loadProfitLoss() {
        long sales = accounting.getAccountBalance("4010", "CREDIT", null);
        long returns = accounting.getAccountBalance("4020", "DEBIT", null);
        long discounts = accounting.getAccountBalance("4030", "DEBIT", null);
        long netSales = sales - returns - discounts;
        long cogs = accounting.getAccountBalance("5010", "DEBIT", null);
        long adjLoss = accounting.getAccountBalance("5020", "DEBIT", null);
        long grossProfit = netSales - cogs - adjLoss;
        long expenses = accounting.getAccountBalance("6010", "DEBIT", null)
                + accounting.getAccountBalance("6020", "DEBIT", null)
                + accounting.getAccountBalance("6030", "DEBIT", null);
        long netProfit = grossProfit - expenses;

        lastTitle = "Profit & Loss Statement";
        lastHeaders = new String[]{"Line Item", "Amount"};
        lastRows = new ArrayList<>();
        lastRows.add(new String[]{"Gross Sales", MoneyUtils.formatPlain(sales)});
        lastRows.add(new String[]{"Less: Returns", "-" + MoneyUtils.formatPlain(returns)});
        lastRows.add(new String[]{"Less: Discounts", "-" + MoneyUtils.formatPlain(discounts)});
        lastRows.add(new String[]{"Net Sales", MoneyUtils.formatPlain(netSales)});
        lastRows.add(new String[]{"Less: COGS", "-" + MoneyUtils.formatPlain(cogs)});
        lastRows.add(new String[]{"Gross Profit (" + MoneyUtils.formatMargin(grossProfit, netSales) + ")", MoneyUtils.formatPlain(grossProfit)});
        lastRows.add(new String[]{"Less: Expenses", "-" + MoneyUtils.formatPlain(expenses)});
        lastTotal = "NET PROFIT: " + MoneyUtils.formatCurrency(netProfit, profile.currency);

        StringBuilder sb = new StringBuilder(lastTitle + "\n\n");
        for (String[] r : lastRows) sb.append(String.format("%-26s %12s\n", r[0], r[1]));
        sb.append("\n").append(lastTotal);
        tvOutput.setText(sb.toString());
    }

    private void loadBalanceSheet() {
        long cash = accounting.getAccountBalance("1010", "DEBIT", null);
        long bank = accounting.getAccountBalance("1020", "DEBIT", null);
        long ar = accounting.getAccountBalance("1100", "DEBIT", null);
        long inv = accounting.getAccountBalance("1200", "DEBIT", null);
        long totalAssets = cash + bank + ar + inv;
        long ap = accounting.getAccountBalance("2010", "CREDIT", null);
        long tax = accounting.getAccountBalance("2100", "CREDIT", null);
        long totalLiab = ap + tax;
        long capital = accounting.getAccountBalance("3010", "CREDIT", null);

        lastTitle = "Balance Sheet";
        lastHeaders = new String[]{"Item", "Amount"};
        lastRows = new ArrayList<>();
        lastRows.add(new String[]{"Cash in Hand", MoneyUtils.formatPlain(cash)});
        lastRows.add(new String[]{"Bank", MoneyUtils.formatPlain(bank)});
        lastRows.add(new String[]{"Accounts Receivable", MoneyUtils.formatPlain(ar)});
        lastRows.add(new String[]{"Inventory", MoneyUtils.formatPlain(inv)});
        lastRows.add(new String[]{"TOTAL ASSETS", MoneyUtils.formatPlain(totalAssets)});
        lastRows.add(new String[]{"Accounts Payable", MoneyUtils.formatPlain(ap)});
        lastRows.add(new String[]{"Tax Payable", MoneyUtils.formatPlain(tax)});
        lastRows.add(new String[]{"Owner Capital", MoneyUtils.formatPlain(capital)});
        lastTotal = "Assets: " + MoneyUtils.formatPlain(totalAssets) + " | Liab: " + MoneyUtils.formatPlain(totalLiab);

        StringBuilder sb = new StringBuilder(lastTitle + "\n\n");
        for (String[] r : lastRows) sb.append(String.format("%-24s %12s\n", r[0], r[1]));
        tvOutput.setText(sb.toString());
    }

    private void exportPdf() {
        if (lastRows.isEmpty()) {
            Toast.makeText(this, "Generate a report first.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            File pdf = PdfExporter.exportTableReport(this, profile, lastTitle, "Local SQLite",
                    lastHeaders, lastRows, lastTotal);
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", pdf);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("application/pdf");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Share PDF Report"));
        } catch (Exception e) {
            Toast.makeText(this, "PDF export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
