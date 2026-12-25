package com.fonda.erp.ui;

import android.app.AlertDialog;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.printer.EscPosPrinterService;
import com.fonda.erp.printer.PrinterManager;
import com.fonda.erp.printer.ReceiptFormatter;
import com.fonda.erp.util.DateUtils;
import com.fonda.erp.util.MoneyUtils;

/** Invoice history, historical snapshot receipt preview, and safe reprint without duplicate sales. */
public class InvoiceHistoryActivity extends AppCompatActivity {
    private DatabaseHelper dbHelper;
    private PrinterManager printer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Invoice History");
        dbHelper = FondaApp.get().getDb();
        printer = new EscPosPrinterService(dbHelper);
        String cur = dbHelper.getCurrency();
        String tz = dbHelper.getTimezone();

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(24, 20, 24, 24);

        try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                "SELECT id, invoice_no, customer_name_snapshot, total_cents, paid_cents, due_cents, " +
                        "status, print_status, print_attempts, created_at FROM sales ORDER BY id DESC LIMIT 100", null)) {
            if (c.getCount() == 0) {
                TextView empty = new TextView(this);
                empty.setText("No completed sales yet.");
                empty.setPadding(12, 32, 12, 12);
                ll.addView(empty);
            }
            while (c.moveToNext()) {
                long saleId = c.getLong(0);
                String inv = c.getString(1);
                String cust = c.getString(2);
                long total = c.getLong(3);
                String status = c.getString(6);
                String pStatus = c.getString(7);
                int attempts = c.getInt(8);
                long ts = c.getLong(9);

                TextView card = new TextView(this);
                card.setText(inv + "  •  " + MoneyUtils.formatCurrency(total, cur) +
                        "\n" + cust + " | " + DateUtils.formatDateTime(ts, tz) +
                        "\nSale: " + status + " | Print: " + pStatus + " (" + attempts + "x)");
                card.setBackgroundResource(R.drawable.bg_card);
                card.setPadding(20, 16, 20, 16);
                card.setTextColor(Color.BLACK);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 10;
                card.setOnClickListener(v -> showOptions(saleId, inv));
                ll.addView(card, lp);
            }
        }
        sv.addView(ll);
        setContentView(sv);
    }

    private void showOptions(long saleId, String inv) {
        String[] opts = {"Preview Receipt (Snapshot)", "Reprint Receipt (Duplicate Label)"};
        new AlertDialog.Builder(this)
                .setTitle(inv)
                .setItems(opts, (d, which) -> {
                    if (which == 0) {
                        int w = Integer.parseInt(dbHelper.getSetting("printer_width_mm", "80"));
                        TextView tv = new TextView(this);
                        tv.setText(ReceiptFormatter.buildReceiptText(dbHelper, saleId, true, w));
                        tv.setTypeface(Typeface.MONOSPACE);
                        tv.setTextSize(10f);
                        tv.setPadding(20, 20, 20, 20);
                        tv.setTextColor(Color.BLACK);
                        ScrollView s = new ScrollView(this);
                        s.addView(tv);
                        new AlertDialog.Builder(this).setTitle(inv).setView(s)
                                .setPositiveButton("Close", null).show();
                    } else {
                        new Thread(() -> {
                            PrinterManager.PrintResult r = printer.printReceiptForSale(saleId, true);
                            runOnUiThread(() -> Toast.makeText(this, r.message, Toast.LENGTH_LONG).show());
                        }).start();
                    }
                }).show();
    }
}
