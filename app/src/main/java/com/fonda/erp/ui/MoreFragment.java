package com.fonda.erp.ui;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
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
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);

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
        footer.setPadding(12, 24, 12, 12);
        root.addView(footer);

        sv.addView(root);
        return sv;
    }

    private void addItem(LinearLayout root, String title, String sub, Runnable action) {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(24, 20, 24, 20);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 10;

        TextView t1 = new TextView(requireContext());
        t1.setText(title);
        t1.setTextSize(16f);
        t1.setTypeface(null, Typeface.BOLD);
        t1.setTextColor(requireContext().getColor(R.color.fonda_black));
        card.addView(t1);

        TextView t2 = new TextView(requireContext());
        t2.setText(sub);
        t2.setTextSize(12f);
        t2.setTextColor(requireContext().getColor(R.color.text_secondary));
        card.addView(t2);

        card.setOnClickListener(v -> action.run());
        root.addView(card, lp);
    }
}
