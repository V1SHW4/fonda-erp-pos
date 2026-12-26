package com.fonda.erp.ui;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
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
import com.fonda.erp.service.PosService;
import com.fonda.erp.util.DateUtils;
import com.fonda.erp.util.MoneyUtils;
import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Business Analytics hub inside More -> Business Analytics.
 * Provides 7 dedicated sections:
 * 1. Sales
 * 2. PNL (Profit & Loss)
 * 3. Inventory Movements (stock ins and outs with sales)
 * 4. Sold Items & Quantities
 * 5. Total Bills
 * 6. Transactions
 * 7. Final Balances
 * Each section maintains its own independent date range and supports PDF export.
 */
public class BusinessAnalyticsActivity extends AppCompatActivity {

    private static final String[] SECTIONS = {
            "Sales",
            "PNL",
            "Inventory Movements",
            "Sold Items & Quantities",
            "Total Bills",
            "Transactions",
            "Final Balances"
    };

    private DatabaseHelper dbHelper;
    private BusinessProfile profile;
    private String currency = "LKR";
    private String tzId = "Asia/Colombo";

    // Separate date range per report section
    private final String[] sectionFromDates = new String[SECTIONS.length];
    private final String[] sectionToDates = new String[SECTIONS.length];
    private int activeSection = 0;

    private TextView tvFromDate, tvToDate, tvSectionTitle, tvSummaryPrimary, tvSummarySecondary;
    private LinearLayout llTabs, llTableContainer, llDateRangeBox;

    private String lastTitle = "";
    private String[] lastHeaders = new String[0];
    private final List<String[]> lastRows = new ArrayList<>();
    private String lastTotal = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("Business Analytics");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        dbHelper = FondaApp.get().getDb();
        profile = new PosService(dbHelper).loadProfile();
        currency = (profile != null && profile.currency != null) ? profile.currency : "LKR";
        tzId = (profile != null && profile.timezone != null) ? profile.timezone : "Asia/Colombo";

        String defaultFrom = DateUtils.startOfMonth(tzId);
        String defaultTo = DateUtils.todayDate(tzId);
        for (int i = 0; i < SECTIONS.length; i++) {
            sectionFromDates[i] = defaultFrom;
            sectionToDates[i] = defaultTo;
        }

        buildUi();
        selectSection(0);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.surface_muted));

        // Horizontal Section Tabs at top
        HorizontalScrollView tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.setBackgroundColor(Color.WHITE);
        tabScroll.setPadding(16, 14, 16, 14);
        tabScroll.setElevation(4f);

        llTabs = new LinearLayout(this);
        llTabs.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < SECTIONS.length; i++) {
            final int idx = i;
            TextView tab = new TextView(this);
            tab.setText(SECTIONS[i]);
            tab.setTextSize(13f);
            tab.setTypeface(null, Typeface.BOLD);
            tab.setPadding(24, 14, 24, 14);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = 10;
            tab.setOnClickListener(v -> selectSection(idx));
            llTabs.addView(tab, lp);
        }
        tabScroll.addView(llTabs);
        root.addView(tabScroll);

        // Main Content ScrollView
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(20, 20, 20, 32);

        // Per-Report Date Range + Summary + PDF Export Card
        LinearLayout summaryCard = new LinearLayout(this);
        summaryCard.setOrientation(LinearLayout.VERTICAL);
        summaryCard.setBackground(makeRoundedBg(Color.WHITE, 20, getColor(R.color.divider)));
        summaryCard.setPadding(24, 20, 24, 20);
        LinearLayout.LayoutParams sumLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sumLp.bottomMargin = 16;

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        tvSectionTitle = new TextView(this);
        tvSectionTitle.setTextSize(18f);
        tvSectionTitle.setTypeface(null, Typeface.BOLD);
        tvSectionTitle.setTextColor(getColor(R.color.fonda_black));
        titleRow.addView(tvSectionTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button btnPdf = new Button(this);
        btnPdf.setText("Export PDF");
        btnPdf.setTextSize(12f);
        btnPdf.setTypeface(null, Typeface.BOLD);
        btnPdf.setTextColor(getColor(R.color.fonda_black));
        btnPdf.setBackground(makeRoundedBg(getColor(R.color.fonda_yellow), 16, getColor(R.color.fonda_yellow_dark)));
        btnPdf.setPadding(24, 8, 24, 8);
        btnPdf.setAllCaps(false);
        btnPdf.setOnClickListener(v -> exportCurrentPdf());
        titleRow.addView(btnPdf);
        summaryCard.addView(titleRow);

        // Report-specific Date Range Box
        llDateRangeBox = new LinearLayout(this);
        llDateRangeBox.setOrientation(LinearLayout.VERTICAL);
        llDateRangeBox.setPadding(0, 14, 0, 6);

        TextView tvDateLabel = new TextView(this);
        tvDateLabel.setText("REPORT DATE RANGE");
        tvDateLabel.setTextSize(10.5f);
        tvDateLabel.setTypeface(null, Typeface.BOLD);
        tvDateLabel.setTextColor(getColor(R.color.text_secondary));
        llDateRangeBox.addView(tvDateLabel);

        LinearLayout dateRow = new LinearLayout(this);
        dateRow.setOrientation(LinearLayout.HORIZONTAL);
        dateRow.setGravity(Gravity.CENTER_VERTICAL);
        dateRow.setPadding(0, 8, 0, 8);

        tvFromDate = makeDatePill(sectionFromDates[0], v -> pickDate(true));
        tvToDate = makeDatePill(sectionToDates[0], v -> pickDate(false));

        TextView tvArrow = new TextView(this);
        tvArrow.setText("  →  ");
        tvArrow.setTextSize(14f);
        tvArrow.setTextColor(getColor(R.color.text_secondary));

        dateRow.addView(tvFromDate, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dateRow.addView(tvArrow);
        dateRow.addView(tvToDate, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        llDateRangeBox.addView(dateRow);

        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetRow.setPadding(0, 2, 0, 4);
        presetRow.addView(makePresetBtn("Today", () -> {
            String today = DateUtils.todayDate(tzId);
            setRange(today, today);
        }));
        presetRow.addView(makePresetBtn("7 Days", () -> setRange(DateUtils.daysAgoDate(6, tzId), DateUtils.todayDate(tzId))));
        presetRow.addView(makePresetBtn("This Month", () -> setRange(DateUtils.startOfMonth(tzId), DateUtils.todayDate(tzId))));
        llDateRangeBox.addView(presetRow);

        summaryCard.addView(llDateRangeBox);

        tvSummaryPrimary = new TextView(this);
        tvSummaryPrimary.setTextSize(22f);
        tvSummaryPrimary.setTypeface(null, Typeface.BOLD);
        tvSummaryPrimary.setTextColor(getColor(R.color.fonda_black));
        tvSummaryPrimary.setPadding(0, 12, 0, 4);
        summaryCard.addView(tvSummaryPrimary);

        tvSummarySecondary = new TextView(this);
        tvSummarySecondary.setTextSize(13f);
        tvSummarySecondary.setTextColor(getColor(R.color.text_secondary));
        summaryCard.addView(tvSummarySecondary);

        content.addView(summaryCard, sumLp);

        // Data Table Card
        llTableContainer = new LinearLayout(this);
        llTableContainer.setOrientation(LinearLayout.VERTICAL);
        llTableContainer.setBackground(makeRoundedBg(Color.WHITE, 20, getColor(R.color.divider)));
        llTableContainer.setPadding(20, 16, 20, 16);
        content.addView(llTableContainer);

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private TextView makeDatePill(String text, View.OnClickListener listener) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(getColor(R.color.fonda_black));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(14, 12, 14, 12);
        tv.setBackground(makeRoundedBg(getColor(R.color.surface_muted), 14, getColor(R.color.border_strong)));
        tv.setOnClickListener(listener);
        return tv;
    }

    private TextView makePresetBtn(String label, Runnable action) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(11.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(getColor(R.color.fonda_charcoal));
        tv.setPadding(16, 7, 16, 7);
        tv.setBackground(makeRoundedBg(getColor(R.color.fonda_yellow_soft), 12, getColor(R.color.fonda_yellow_dark)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = 10;
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> action.run());
        return tv;
    }

    private void pickDate(boolean isFrom) {
        String current = isFrom ? sectionFromDates[activeSection] : sectionToDates[activeSection];
        String[] parts = current.split("-");
        int y = parts.length == 3 ? Integer.parseInt(parts[0]) : Calendar.getInstance().get(Calendar.YEAR);
        int m = parts.length == 3 ? Integer.parseInt(parts[1]) - 1 : Calendar.getInstance().get(Calendar.MONTH);
        int d = parts.length == 3 ? Integer.parseInt(parts[2]) : Calendar.getInstance().get(Calendar.DAY_OF_MONTH);

        new DatePickerDialog(this, (view, year, month, dayOfMonth) -> {
            String picked = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth);
            if (isFrom) {
                sectionFromDates[activeSection] = picked;
                tvFromDate.setText(picked);
            } else {
                sectionToDates[activeSection] = picked;
                tvToDate.setText(picked);
            }
            loadActiveSection();
        }, y, m, d).show();
    }

    private void setRange(String from, String to) {
        sectionFromDates[activeSection] = from;
        sectionToDates[activeSection] = to;
        tvFromDate.setText(from);
        tvToDate.setText(to);
        loadActiveSection();
    }

    private void selectSection(int index) {
        activeSection = index;
        tvFromDate.setText(sectionFromDates[activeSection]);
        tvToDate.setText(sectionToDates[activeSection]);
        for (int i = 0; i < llTabs.getChildCount(); i++) {
            TextView tab = (TextView) llTabs.getChildAt(i);
            if (i == activeSection) {
                tab.setBackground(makeRoundedBg(getColor(R.color.fonda_black), 16, getColor(R.color.fonda_black)));
                tab.setTextColor(getColor(R.color.fonda_yellow));
            } else {
                tab.setBackground(makeRoundedBg(getColor(R.color.surface_muted), 16, getColor(R.color.divider)));
                tab.setTextColor(getColor(R.color.text_secondary));
            }
        }
        loadActiveSection();
    }

    private void loadActiveSection() {
        lastRows.clear();
        llTableContainer.removeAllViews();
        String fromDate = sectionFromDates[activeSection];
        String toDate = sectionToDates[activeSection];
        long startMs = DateUtils.startOfDayMs(fromDate, tzId);
        long endMs = DateUtils.endOfDayMs(toDate, tzId);
        SQLiteDatabase db = dbHelper.getReadableDatabase();

        tvSectionTitle.setText(SECTIONS[activeSection]);

        try {
            switch (activeSection) {
                case 0:
                    loadSales(db, fromDate, toDate, startMs, endMs);
                    break;
                case 1:
                    loadPnl(db, fromDate, toDate, startMs, endMs);
                    break;
                case 2:
                    loadInventoryMovements(db, fromDate, toDate, startMs, endMs);
                    break;
                case 3:
                    loadSoldItems(db, fromDate, toDate, startMs, endMs);
                    break;
                case 4:
                    loadTotalBills(db, fromDate, toDate, startMs, endMs);
                    break;
                case 5:
                    loadTransactions(db, fromDate, toDate, startMs, endMs);
                    break;
                case 6:
                    loadFinalBalances(db, toDate, endMs);
                    break;
            }
        } catch (Exception e) {
            tvSummaryPrimary.setText("Error loading data");
            tvSummarySecondary.setText(e.getMessage());
        }
        renderTable();
    }

    private void loadSales(SQLiteDatabase db, String fromDate, String toDate, long startMs, long endMs) {
        lastTitle = "Sales Report (" + fromDate + " to " + toDate + ")";
        lastHeaders = new String[]{"Invoice", "Date", "Status", "Subtotal", "Discount", "Total"};
        long totalNet = 0;
        long totalDisc = 0;
        int count = 0;

        try (Cursor c = db.rawQuery(
                "SELECT invoice_no, created_at, status, subtotal_cents, (line_discount_cents + bill_discount_cents) AS disc, total_cents " +
                        "FROM sales WHERE created_at BETWEEN ? AND ? ORDER BY created_at DESC",
                new String[]{String.valueOf(startMs), String.valueOf(endMs)})) {
            while (c.moveToNext()) {
                String inv = c.getString(0);
                String dt = DateUtils.formatDateTime(c.getLong(1), tzId);
                String st = c.getString(2);
                long sub = c.getLong(3);
                long disc = c.getLong(4);
                long tot = c.getLong(5);
                if ("COMPLETED".equalsIgnoreCase(st)) {
                    totalNet += tot;
                    totalDisc += disc;
                    count++;
                }
                lastRows.add(new String[]{
                        inv, dt, st,
                        MoneyUtils.formatPlain(sub),
                        MoneyUtils.formatPlain(disc),
                        MoneyUtils.formatPlain(tot)
                });
            }
        }
        lastTotal = "Completed Sales (" + count + "): " + MoneyUtils.formatCurrency(totalNet, currency)
                + " | Discounts: " + MoneyUtils.formatCurrency(totalDisc, currency);
        tvSummaryPrimary.setText(MoneyUtils.formatCurrency(totalNet, currency));
        tvSummarySecondary.setText(count + " completed sales • Discounts: " + MoneyUtils.formatCurrency(totalDisc, currency));
    }

    private void loadPnl(SQLiteDatabase db, String fromDate, String toDate, long startMs, long endMs) {
        lastTitle = "Profit & Loss (" + fromDate + " to " + toDate + ")";
        lastHeaders = new String[]{"Category", "Account / Metric", "Amount (" + currency + ")"};

        long revenue = 0;
        long cogs = 0;
        long expenses = 0;

        try (Cursor c = db.rawQuery(
                "SELECT a.type, a.name, COALESCE(SUM(jl.credit_cents - jl.debit_cents), 0) AS net_cr, " +
                        "COALESCE(SUM(jl.debit_cents - jl.credit_cents), 0) AS net_dr " +
                        "FROM journal_lines jl " +
                        "JOIN journal_entries je ON jl.journal_id = je.id " +
                        "JOIN accounts a ON jl.account_code = a.code " +
                        "WHERE je.status = 'POSTED' AND je.created_at BETWEEN ? AND ? " +
                        "AND a.type IN ('REVENUE','INCOME','COGS','EXPENSE') " +
                        "GROUP BY a.code, a.type, a.name ORDER BY a.type, a.name",
                new String[]{String.valueOf(startMs), String.valueOf(endMs)})) {
            while (c.moveToNext()) {
                String type = c.getString(0);
                String name = c.getString(1);
                long netCr = c.getLong(2);
                long netDr = c.getLong(3);
                long amt = ("REVENUE".equals(type) || "INCOME".equals(type)) ? netCr : netDr;
                if ("REVENUE".equals(type) || "INCOME".equals(type)) revenue += amt;
                else if ("COGS".equals(type)) cogs += amt;
                else expenses += amt;
                lastRows.add(new String[]{type, name, MoneyUtils.formatPlain(amt)});
            }
        }

        if (lastRows.isEmpty()) {
            try (Cursor c = db.rawQuery(
                    "SELECT COALESCE(SUM(total_cents), 0), COALESCE(SUM(cogs_cents), 0) FROM sales WHERE status='COMPLETED' AND created_at BETWEEN ? AND ?",
                    new String[]{String.valueOf(startMs), String.valueOf(endMs)})) {
                if (c.moveToFirst()) {
                    revenue = c.getLong(0);
                    cogs = c.getLong(1);
                }
            }
            lastRows.add(new String[]{"INCOME", "POS Sales Revenue", MoneyUtils.formatPlain(revenue)});
            if (cogs > 0) {
                lastRows.add(new String[]{"COGS", "Cost of Goods Sold", MoneyUtils.formatPlain(cogs)});
            }
        }

        long grossProfit = revenue - cogs;
        long netProfit = grossProfit - expenses;
        lastTotal = "Revenue: " + MoneyUtils.formatCurrency(revenue, currency)
                + " | Gross Profit: " + MoneyUtils.formatCurrency(grossProfit, currency)
                + " | Net Profit: " + MoneyUtils.formatCurrency(netProfit, currency);

        tvSummaryPrimary.setText(MoneyUtils.formatCurrency(netProfit, currency));
        tvSummarySecondary.setText("Revenue: " + MoneyUtils.formatCurrency(revenue, currency)
                + " • COGS: " + MoneyUtils.formatCurrency(cogs, currency)
                + " • Expenses: " + MoneyUtils.formatCurrency(expenses, currency));
    }

    private void loadInventoryMovements(SQLiteDatabase db, String fromDate, String toDate, long startMs, long endMs) {
        lastTitle = "Inventory Movements (" + fromDate + " to " + toDate + ")";
        lastHeaders = new String[]{"Date", "Product", "Type", "Qty Delta", "Unit Cost", "Reason"};
        long totalIn = 0;
        long totalOut = 0;

        try (Cursor c = db.rawQuery(
                "SELECT sm.created_at, p.name, sm.movement_type, sm.qty_delta_milli, sm.unit_cost_cents, COALESCE(sm.reason,'') " +
                        "FROM stock_movements sm JOIN products p ON sm.product_id = p.id " +
                        "WHERE sm.created_at BETWEEN ? AND ? ORDER BY sm.created_at DESC",
                new String[]{String.valueOf(startMs), String.valueOf(endMs)})) {
            while (c.moveToNext()) {
                String dt = DateUtils.formatDateTime(c.getLong(0), tzId);
                String prod = c.getString(1);
                String type = c.getString(2);
                long delta = c.getLong(3);
                long cost = c.getLong(4);
                String reason = c.getString(5);
                if (delta >= 0) totalIn += delta;
                else totalOut += Math.abs(delta);
                lastRows.add(new String[]{
                        dt, prod, type,
                        (delta >= 0 ? "+" : "") + MoneyUtils.formatQty(delta),
                        MoneyUtils.formatPlain(cost),
                        reason
                });
            }
        }
        lastTotal = "Stock In: +" + MoneyUtils.formatQty(totalIn) + " | Stock Out: -" + MoneyUtils.formatQty(totalOut);
        tvSummaryPrimary.setText("+" + MoneyUtils.formatQty(totalIn) + " / -" + MoneyUtils.formatQty(totalOut));
        tvSummarySecondary.setText(lastRows.size() + " stock movements (ins, outs & sales)");
    }

    private void loadSoldItems(SQLiteDatabase db, String fromDate, String toDate, long startMs, long endMs) {
        lastTitle = "Sold Items & Quantities (" + fromDate + " to " + toDate + ")";
        lastHeaders = new String[]{"SKU", "Item Name", "Unit", "Qty Sold", "Total (" + currency + ")"};
        long totalQty = 0;
        long totalSales = 0;

        try (Cursor c = db.rawQuery(
                "SELECT sl.sku_snapshot, sl.product_name_snapshot, sl.unit_snapshot, COALESCE(SUM(sl.qty_milli),0) AS q, COALESCE(SUM(sl.line_total_cents),0) AS t " +
                        "FROM sale_lines sl " +
                        "JOIN sales s ON sl.sale_id = s.id " +
                        "WHERE s.status='COMPLETED' AND s.created_at BETWEEN ? AND ? " +
                        "GROUP BY sl.product_id, sl.product_name_snapshot, sl.sku_snapshot, sl.unit_snapshot ORDER BY q DESC",
                new String[]{String.valueOf(startMs), String.valueOf(endMs)})) {
            while (c.moveToNext()) {
                String sku = c.getString(0) != null ? c.getString(0) : "-";
                String name = c.getString(1);
                String unit = c.getString(2) != null ? c.getString(2) : "pcs";
                long qty = c.getLong(3);
                long tot = c.getLong(4);
                totalQty += qty;
                totalSales += tot;
                lastRows.add(new String[]{
                        sku, name, unit, MoneyUtils.formatQty(qty), MoneyUtils.formatPlain(tot)
                });
            }
        }
        lastTotal = "Total Qty: " + MoneyUtils.formatQty(totalQty) + " | Total Revenue: " + MoneyUtils.formatCurrency(totalSales, currency);
        tvSummaryPrimary.setText(MoneyUtils.formatQty(totalQty) + " units sold");
        tvSummarySecondary.setText(lastRows.size() + " distinct items • Revenue: " + MoneyUtils.formatCurrency(totalSales, currency));
    }

    private void loadTotalBills(SQLiteDatabase db, String fromDate, String toDate, long startMs, long endMs) {
        lastTitle = "Total Bills (" + fromDate + " to " + toDate + ")";
        lastHeaders = new String[]{"Invoice #", "Date", "Payment", "Status", "Total (" + currency + ")"};
        int totalBills = 0;
        int completedBills = 0;
        long completedSum = 0;

        try (Cursor c = db.rawQuery(
                "SELECT invoice_no, created_at, due_cents, status, total_cents " +
                        "FROM sales WHERE created_at BETWEEN ? AND ? ORDER BY created_at DESC",
                new String[]{String.valueOf(startMs), String.valueOf(endMs)})) {
            while (c.moveToNext()) {
                totalBills++;
                String inv = c.getString(0);
                String dt = DateUtils.formatDateTime(c.getLong(1), tzId);
                long due = c.getLong(2);
                String pay = due > 0 ? "DUE" : "PAID";
                String st = c.getString(3);
                long tot = c.getLong(4);
                if ("COMPLETED".equalsIgnoreCase(st)) {
                    completedBills++;
                    completedSum += tot;
                }
                lastRows.add(new String[]{inv, dt, pay, st, MoneyUtils.formatPlain(tot)});
            }
        }
        long avg = completedBills > 0 ? completedSum / completedBills : 0;
        lastTotal = "Total Bills: " + totalBills + " (Completed: " + completedBills + ") | Avg Bill: " + MoneyUtils.formatCurrency(avg, currency);
        tvSummaryPrimary.setText(totalBills + " Bills");
        tvSummarySecondary.setText(completedBills + " completed • Avg: " + MoneyUtils.formatCurrency(avg, currency));
    }

    private void loadTransactions(SQLiteDatabase db, String fromDate, String toDate, long startMs, long endMs) {
        lastTitle = "Transactions (" + fromDate + " to " + toDate + ")";
        lastHeaders = new String[]{"Date", "Invoice / Ref", "Method", "Amount (" + currency + ")"};
        long totalAmt = 0;

        try (Cursor c = db.rawQuery(
                "SELECT sp.created_at, s.invoice_no, sp.method, sp.amount_cents " +
                        "FROM sale_payments sp JOIN sales s ON sp.sale_id = s.id " +
                        "WHERE sp.created_at BETWEEN ? AND ? ORDER BY sp.created_at DESC",
                new String[]{String.valueOf(startMs), String.valueOf(endMs)})) {
            while (c.moveToNext()) {
                String dt = DateUtils.formatDateTime(c.getLong(0), tzId);
                String inv = c.getString(1);
                String method = c.getString(2);
                long amt = c.getLong(3);
                totalAmt += amt;
                lastRows.add(new String[]{dt, inv, method, MoneyUtils.formatPlain(amt)});
            }
        }
        lastTotal = "Total Transactions (" + lastRows.size() + "): " + MoneyUtils.formatCurrency(totalAmt, currency);
        tvSummaryPrimary.setText(MoneyUtils.formatCurrency(totalAmt, currency));
        tvSummarySecondary.setText(lastRows.size() + " payment transactions in range");
    }

    private void loadFinalBalances(SQLiteDatabase db, String toDate, long endMs) {
        lastTitle = "Final Balances (Up to " + toDate + ")";
        lastHeaders = new String[]{"Account / Entity", "Type", "Balance (" + currency + ")"};
        long totalAssets = 0;
        long totalLiabilities = 0;

        try (Cursor c = db.rawQuery(
                "SELECT a.name, a.type, " +
                        "COALESCE(SUM(CASE WHEN je.status='POSTED' AND je.created_at <= ? THEN jl.debit_cents - jl.credit_cents ELSE 0 END), 0) AS dr_bal " +
                        "FROM accounts a " +
                        "LEFT JOIN journal_lines jl ON a.code = jl.account_code " +
                        "LEFT JOIN journal_entries je ON jl.journal_id = je.id " +
                        "GROUP BY a.code, a.name, a.type ORDER BY a.type, a.name",
                new String[]{String.valueOf(endMs)})) {
            while (c.moveToNext()) {
                String name = c.getString(0);
                String type = c.getString(1);
                long drBal = c.getLong(2);
                long displayBal = ("LIABILITY".equals(type) || "EQUITY".equals(type) || "INCOME".equals(type) || "REVENUE".equals(type)) ? -drBal : drBal;
                if ("ASSET".equals(type)) totalAssets += displayBal;
                if ("LIABILITY".equals(type)) totalLiabilities += displayBal;
                lastRows.add(new String[]{name, type, MoneyUtils.formatPlain(displayBal)});
            }
        }

        long net = totalAssets - totalLiabilities;
        lastTotal = "Assets: " + MoneyUtils.formatCurrency(totalAssets, currency)
                + " | Liabilities: " + MoneyUtils.formatCurrency(totalLiabilities, currency)
                + " | Net: " + MoneyUtils.formatCurrency(net, currency);
        tvSummaryPrimary.setText(MoneyUtils.formatCurrency(net, currency));
        tvSummarySecondary.setText("Assets: " + MoneyUtils.formatCurrency(totalAssets, currency)
                + " • Liabilities: " + MoneyUtils.formatCurrency(totalLiabilities, currency));
    }

    private void renderTable() {
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setBackgroundColor(getColor(R.color.fonda_black));
        headerRow.setPadding(12, 12, 12, 12);
        for (String h : lastHeaders) {
            TextView tv = new TextView(this);
            tv.setText(h);
            tv.setTextSize(11f);
            tv.setTypeface(null, Typeface.BOLD);
            tv.setTextColor(Color.WHITE);
            headerRow.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        llTableContainer.addView(headerRow);

        if (lastRows.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No records found for this date range.");
            empty.setTextSize(13f);
            empty.setTextColor(getColor(R.color.text_hint));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(16, 32, 16, 32);
            llTableContainer.addView(empty);
            return;
        }

        int limit = Math.min(lastRows.size(), 100);
        for (int i = 0; i < limit; i++) {
            String[] row = lastRows.get(i);
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setBackgroundColor(i % 2 == 0 ? Color.WHITE : getColor(R.color.surface_muted));
            r.setPadding(12, 10, 12, 10);
            for (String cell : row) {
                TextView tv = new TextView(this);
                tv.setText(cell);
                tv.setTextSize(11f);
                tv.setTextColor(getColor(R.color.fonda_black));
                r.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            llTableContainer.addView(r);
        }
        if (lastRows.size() > limit) {
            TextView more = new TextView(this);
            more.setText("Showing " + limit + " of " + lastRows.size() + " rows (all rows included in PDF export).");
            more.setTextSize(11f);
            more.setTextColor(getColor(R.color.text_secondary));
            more.setPadding(12, 12, 12, 4);
            llTableContainer.addView(more);
        }
    }

    private void exportCurrentPdf() {
        String fromDate = sectionFromDates[activeSection];
        String toDate = sectionToDates[activeSection];
        try {
            File pdf = PdfExporter.exportTableReport(
                    this, profile, lastTitle,
                    "Range: " + fromDate + " to " + toDate,
                    lastHeaders, lastRows, lastTotal);
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", pdf);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("application/pdf");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Share " + SECTIONS[activeSection] + " PDF"));
        } catch (Exception e) {
            Toast.makeText(this, "PDF export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private GradientDrawable makeRoundedBg(int fillColor, int radiusPx, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(radiusPx);
        gd.setStroke(2, strokeColor);
        return gd;
    }
}
