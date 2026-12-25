package com.fonda.erp.ui;

import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.service.AccountingService;
import com.fonda.erp.util.DateUtils;
import com.fonda.erp.util.MoneyUtils;
import com.fonda.erp.widget.SimpleBarChartView;
import java.util.ArrayList;
import java.util.List;

/** Analytics KPIs, 7-day trend bar chart, and transparent moving-average forecast (SRS §15). */
public class AnalysisActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Analytics & Forecasting");
        DatabaseHelper dbHelper = FondaApp.get().getDb();
        AccountingService acc = new AccountingService(dbHelper);
        String cur = dbHelper.getCurrency();
        String tz = dbHelper.getTimezone();
        String today = DateUtils.todayDate(tz);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 20, 24, 24);

        long todaySales = 0, todayBills = 0, todayCogs = 0;
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                "SELECT COALESCE(SUM(total_cents),0), COUNT(*), COALESCE(SUM(cogs_cents),0) " +
                        "FROM sales WHERE sale_date = ?", new String[]{today})) {
            if (c.moveToFirst()) { todaySales = c.getLong(0); todayBills = c.getLong(1); todayCogs = c.getLong(2); }
        }
        long avgBill = todayBills > 0 ? todaySales / todayBills : 0;
        long todayGross = todaySales - todayCogs;
        long invVal = acc.getAccountBalance("1200", "DEBIT", null);

        TextView kpi = new TextView(this);
        kpi.setBackgroundResource(R.drawable.bg_yellow_badge);
        kpi.setPadding(22, 18, 22, 18);
        kpi.setTypeface(Typeface.MONOSPACE);
        kpi.setTextColor(Color.BLACK);
        kpi.setText(String.format(
                "TODAY (%s)\n" +
                        "Net Sales:      %s %s\n" +
                        "Bills Count:    %d\n" +
                        "Avg Bill:       %s %s\n" +
                        "Gross Profit:   %s %s (%s)\n" +
                        "Inventory Val:  %s %s",
                today,
                cur, MoneyUtils.formatAmount(todaySales),
                todayBills,
                cur, MoneyUtils.formatAmount(avgBill),
                cur, MoneyUtils.formatAmount(todayGross), MoneyUtils.formatMargin(todayGross, todaySales),
                cur, MoneyUtils.formatAmount(invVal)));
        root.addView(kpi);

        TextView chartTitle = new TextView(this);
        chartTitle.setText("Last 7 Days Sales Trend");
        chartTitle.setTypeface(null, Typeface.BOLD);
        chartTitle.setPadding(0, 20, 0, 8);
        chartTitle.setTextColor(Color.BLACK);
        root.addView(chartTitle);

        List<SimpleBarChartView.Bar> bars = new ArrayList<>();
        int daysWithData = 0;
        long sum7 = 0;
        for (int i = 6; i >= 0; i--) {
            String d = DateUtils.daysAgoDate(i, tz);
            long tot = 0;
            try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                    "SELECT COALESCE(SUM(total_cents),0) FROM sales WHERE sale_date = ?", new String[]{d})) {
                if (c.moveToFirst()) tot = c.getLong(0);
            }
            if (tot > 0) daysWithData++;
            sum7 += tot;
            bars.add(new SimpleBarChartView.Bar(d, tot));
        }
        SimpleBarChartView chart = new SimpleBarChartView(this);
        chart.setData(bars);
        chart.setBackgroundResource(R.drawable.bg_card);
        root.addView(chart, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 400));

        TextView fc = new TextView(this);
        fc.setBackgroundResource(R.drawable.bg_card);
        fc.setPadding(20, 18, 20, 18);
        fc.setTextColor(Color.BLACK);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = 16;
        if (daysWithData < 7) {
            fc.setText("Sales Forecast (Moving Average)\n\n" +
                    "Not enough historical data (" + daysWithData + "/7 active days).\n" +
                    "Minimum 7 days of sales are required before generating 7/30/90-day forecasts.");
        } else {
            long dailyAvg = sum7 / 7;
            fc.setText("Sales Forecast (7-Day Moving Average — Estimate only)\n\n" +
                    "Next 7 days:  " + MoneyUtils.formatCurrency(dailyAvg * 7, cur) + "\n" +
                    "Next 30 days: " + MoneyUtils.formatCurrency(dailyAvg * 30, cur) + "\n" +
                    "Next 90 days: " + MoneyUtils.formatCurrency(dailyAvg * 90, cur) + "\n" +
                    "Method: Simple 7-day moving average. Actual results may vary.");
        }
        root.addView(fc, fLp);

        sv.addView(root);
        setContentView(sv);
    }
}
