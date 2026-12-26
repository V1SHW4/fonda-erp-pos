package com.fonda.erp.ui;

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
import com.fonda.erp.R;
import com.fonda.erp.printer.ReceiptFormatter;

public class MoreFragment extends Fragment {
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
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
        acLp.bottomMargin = 20;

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

        analyticsCard.setOnClickListener(v -> startActivity(new Intent(requireContext(), BusinessAnalyticsActivity.class)));
        root.addView(analyticsCard, acLp);

        // Other More Options
        addItem(root, "Held Bills", "Resume, manage, or delete suspended carts",
                () -> startActivity(new Intent(requireContext(), HeldBillsActivity.class)));
        addItem(root, "Invoice History & Reprint", "View past sales, preview & reprint receipts",
                () -> startActivity(new Intent(requireContext(), InvoiceHistoryActivity.class)));
        addItem(root, "Reports & PDF Exports", "Sales, Inventory, Trial Balance, P&L, Balance Sheet",
                () -> startActivity(new Intent(requireContext(), ReportsActivity.class)));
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
