package com.fonda.erp.ui;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.model.BusinessProfile;
import com.fonda.erp.printer.ReceiptFormatter;
import com.fonda.erp.service.PosService;
import com.fonda.erp.util.DateUtils;
import java.util.Calendar;
import java.util.Locale;

public class MoreFragment extends Fragment {
    private String tzId = "Asia/Colombo";
    private String fromDate;
    private String toDate;
    private TextView tvFromDate, tvToDate;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        BusinessProfile profile = new PosService(FondaApp.get().getDb()).loadProfile();
        if (profile != null && profile.timezone != null) {
            tzId = profile.timezone;
        }
        fromDate = DateUtils.startOfMonth(tzId);
        toDate = DateUtils.todayDate(tzId);

        ScrollView sv = new ScrollView(requireContext());
        sv.setBackgroundColor(requireContext().getColor(R.color.surface_muted));

        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 32);

        // Top-most featured section: Business Analytics
        LinearLayout analyticsCard = new LinearLayout(requireContext());
        analyticsCard.setOrientation(LinearLayout.VERTICAL);
        analyticsCard.setBackground(makeRoundedBg(
                requireContext().getColor(R.color.fonda_black), 24,
                requireContext().getColor(R.color.fonda_black)));
        analyticsCard.setPadding(28, 24, 28, 24);
        analyticsCard.setElevation(8f);
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acLp.bottomMargin = 18;

        TextView badge = new TextView(requireContext());
        badge.setText("FEATURED • 7 REPORTS + PDF");
        badge.setTextSize(10f);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setTextColor(requireContext().getColor(R.color.fonda_black));
        badge.setBackground(makeRoundedBg(
                requireContext().getColor(R.color.fonda_yellow), 12,
                requireContext().getColor(R.color.fonda_yellow)));
        badge.setPadding(16, 6, 16, 6);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.bottomMargin = 10;
        analyticsCard.addView(badge, bLp);

        TextView acTitle = new TextView(requireContext());
        acTitle.setText("Business Analytics");
        acTitle.setTextSize(20f);
        acTitle.setTypeface(null, Typeface.BOLD);
        acTitle.setTextColor(Color.WHITE);
        analyticsCard.addView(acTitle);

        TextView acSub = new TextView(requireContext());
        acSub.setText("Sales, PNL, Inventory Movements, Sold Items & Quantities, Total Bills, Transactions & Final Balances");
        acSub.setTextSize(12f);
        acSub.setTextColor(Color.parseColor("#D1D5DB"));
        acSub.setPadding(0, 6, 0, 0);
        analyticsCard.addView(acSub);

        analyticsCard.setOnClickListener(v -> openBusinessAnalytics());
        root.addView(analyticsCard, acLp);

        // Date Range Filter Card for More options
        LinearLayout dateCard = new LinearLayout(requireContext());
        dateCard.setOrientation(LinearLayout.VERTICAL);
        dateCard.setBackground(makeRoundedBg(Color.WHITE, 20, requireContext().getColor(R.color.divider)));
        dateCard.setPadding(22, 18, 22, 18);
        dateCard.setElevation(3f);
        LinearLayout.LayoutParams dcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dcLp.bottomMargin = 20;

        TextView dcLabel = new TextView(requireContext());
        dcLabel.setText("DATE RANGE FOR REPORTS & HISTORY");
        dcLabel.setTextSize(11f);
        dcLabel.setTypeface(null, Typeface.BOLD);
        dcLabel.setTextColor(requireContext().getColor(R.color.text_secondary));
        dateCard.addView(dcLabel);

        LinearLayout dateRow = new LinearLayout(requireContext());
        dateRow.setOrientation(LinearLayout.HORIZONTAL);
        dateRow.setGravity(Gravity.CENTER_VERTICAL);
        dateRow.setPadding(0, 10, 0, 8);

        tvFromDate = makeDatePill(fromDate, v -> pickDate(true));
        tvToDate = makeDatePill(toDate, v -> pickDate(false));
        TextView arrow = new TextView(requireContext());
        arrow.setText("  →  ");
        arrow.setTextColor(requireContext().getColor(R.color.text_secondary));

        dateRow.addView(tvFromDate, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dateRow.addView(arrow);
        dateRow.addView(tvToDate, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dateCard.addView(dateRow);

        LinearLayout presetRow = new LinearLayout(requireContext());
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetRow.addView(makePresetBtn("Today", () -> {
            String t = DateUtils.todayDate(tzId);
            setRange(t, t);
        }));
        presetRow.addView(makePresetBtn("7 Days", () -> setRange(DateUtils.daysAgoDate(6, tzId), DateUtils.todayDate(tzId))));
        presetRow.addView(makePresetBtn("This Month", () -> setRange(DateUtils.startOfMonth(tzId), DateUtils.todayDate(tzId))));
        dateCard.addView(presetRow);

        root.addView(dateCard, dcLp);

        // Other More Options
        addItem(root, "Held Bills", "Resume, manage, or delete suspended carts",
                () -> startActivity(new Intent(requireContext(), HeldBillsActivity.class)));
        addItem(root, "Invoice History & Reprint", "View past sales, preview & reprint receipts (" + fromDate + " – " + toDate + ")",
                () -> {
                    Intent i = new Intent(requireContext(), InvoiceHistoryActivity.class);
                    i.putExtra(BusinessAnalyticsActivity.EXTRA_FROM_DATE, fromDate);
                    i.putExtra(BusinessAnalyticsActivity.EXTRA_TO_DATE, toDate);
                    startActivity(i);
                });
        addItem(root, "Reports & PDF Exports", "Sales, Inventory, Trial Balance, P&L, Balance Sheet",
                () -> {
                    Intent i = new Intent(requireContext(), ReportsActivity.class);
                    i.putExtra(BusinessAnalyticsActivity.EXTRA_FROM_DATE, fromDate);
                    i.putExtra(BusinessAnalyticsActivity.EXTRA_TO_DATE, toDate);
                    startActivity(i);
                });
        addItem(root, "Analytics & Forecasting", "KPIs, trend charts, 7/30/90-day forecasts & reorder alerts",
                () -> startActivity(new Intent(requireContext(), AnalysisActivity.class)));
        addItem(root, "Customers", "Manage customer database, balances & credit limits",
                () -> startActivity(new Intent(requireContext(), CustomersActivity.class)));
        addItem(root, "Sales Returns & Refunds", "Process partial/full returns linked to original invoice",
                () -> startActivity(new Intent(requireContext(), ReturnsActivity.class)));
        addItem(root, "Printer Setup (Xprinter)", "Bluetooth/LAN/USB, 58mm/80mm paper & test print",
                () -> startActivity(new Intent(requireContext(), PrinterSetupActivity.class)));
        addItem(root, "Settings & Backup/Restore", "Business profile, PIN change, policies & ZIP backup",
                () -> startActivity(new Intent(requireContext(), SettingsActivity.class)));
        addItem(root, "Audit Trail Log", "Review sensitive actions, overrides & reversals",
                () -> startActivity(new Intent(requireContext(), AuditLogActivity.class)));

        TextView footer = new TextView(requireContext());
        footer.setText("\n" + ReceiptFormatter.FONDA_FOOTER_1 + "\n" + ReceiptFormatter.FONDA_FOOTER_2);
        footer.setTextSize(12f);
        footer.setTextColor(requireContext().getColor(R.color.text_hint));
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(12, 24, 12, 12);
        root.addView(footer);

        sv.addView(root);
        return sv;
    }

    private void openBusinessAnalytics() {
        Intent i = new Intent(requireContext(), BusinessAnalyticsActivity.class);
        i.putExtra(BusinessAnalyticsActivity.EXTRA_FROM_DATE, fromDate);
        i.putExtra(BusinessAnalyticsActivity.EXTRA_TO_DATE, toDate);
        startActivity(i);
    }

    private void pickDate(boolean isFrom) {
        String current = isFrom ? fromDate : toDate;
        String[] parts = current.split("-");
        int y = parts.length == 3 ? Integer.parseInt(parts[0]) : Calendar.getInstance().get(Calendar.YEAR);
        int m = parts.length == 3 ? Integer.parseInt(parts[1]) - 1 : Calendar.getInstance().get(Calendar.MONTH);
        int d = parts.length == 3 ? Integer.parseInt(parts[2]) : Calendar.getInstance().get(Calendar.DAY_OF_MONTH);

        new DatePickerDialog(requireContext(), (view, year, month, dayOfMonth) -> {
            String picked = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth);
            if (isFrom) {
                fromDate = picked;
                tvFromDate.setText(fromDate);
            } else {
                toDate = picked;
                tvToDate.setText(toDate);
            }
        }, y, m, d).show();
    }

    private void setRange(String from, String to) {
        fromDate = from;
        toDate = to;
        tvFromDate.setText(fromDate);
        tvToDate.setText(toDate);
    }

    private TextView makeDatePill(String text, View.OnClickListener listener) {
        TextView tv = new TextView(requireContext());
        tv.setText(text);
        tv.setTextSize(13f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(requireContext().getColor(R.color.fonda_black));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(14, 12, 14, 12);
        tv.setBackground(makeRoundedBg(
                requireContext().getColor(R.color.surface_muted), 14,
                requireContext().getColor(R.color.border_strong)));
        tv.setOnClickListener(listener);
        return tv;
    }

    private TextView makePresetBtn(String label, Runnable action) {
        TextView tv = new TextView(requireContext());
        tv.setText(label);
        tv.setTextSize(11f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(requireContext().getColor(R.color.fonda_charcoal));
        tv.setPadding(16, 8, 16, 8);
        tv.setBackground(makeRoundedBg(
                requireContext().getColor(R.color.fonda_yellow_soft), 12,
                requireContext().getColor(R.color.fonda_yellow_dark)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = 10;
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> action.run());
        return tv;
    }

    private void addItem(LinearLayout root, String title, String sub, Runnable action) {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(makeRoundedBg(Color.WHITE, 18, requireContext().getColor(R.color.divider)));
        card.setPadding(24, 20, 24, 20);
        card.setElevation(2f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 12;

        TextView t1 = new TextView(requireContext());
        t1.setText(title);
        t1.setTextSize(15.5f);
        t1.setTypeface(null, Typeface.BOLD);
        t1.setTextColor(requireContext().getColor(R.color.fonda_black));
        card.addView(t1);

        TextView t2 = new TextView(requireContext());
        t2.setText(sub);
        t2.setTextSize(12f);
        t2.setTextColor(requireContext().getColor(R.color.text_secondary));
        t2.setPadding(0, 4, 0, 0);
        card.addView(t2);

        card.setOnClickListener(v -> action.run());
        root.addView(card, lp);
    }

    private GradientDrawable makeRoundedBg(int fillColor, int radiusPx, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(radiusPx);
        gd.setStroke(2, strokeColor);
        return gd;
    }
}
