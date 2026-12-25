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
import com.fonda.erp.service.PosService;
import com.fonda.erp.util.DateUtils;
import com.fonda.erp.util.MoneyUtils;

/** Multiple simultaneous persistent Held Bills screen (SRS §8). */
public class HeldBillsActivity extends AppCompatActivity {
    private DatabaseHelper dbHelper;
    private PosService posService;
    private LinearLayout llList;
    private String currency;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Held Bills");
        dbHelper = FondaApp.get().getDb();
        posService = new PosService(dbHelper);
        currency = dbHelper.getCurrency();

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        llList = new LinearLayout(this);
        llList.setOrientation(LinearLayout.VERTICAL);
        llList.setPadding(24, 20, 24, 24);
        sv.addView(llList);
        setContentView(sv);
        load();
    }

    private void load() {
        llList.removeAllViews();
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                "SELECT id, hold_code, label, item_count, bill_discount_cents, total_cents, cashier_name, created_at " +
                        "FROM held_bills ORDER BY id DESC", null)) {
            if (c.getCount() == 0) {
                TextView empty = new TextView(this);
                empty.setText("No held bills right now.");
                empty.setTextColor(getColor(R.color.text_hint));
                empty.setPadding(12, 32, 12, 12);
                llList.addView(empty);
                return;
            }
            while (c.moveToNext()) {
                long id = c.getLong(0);
                String code = c.getString(1);
                String label = c.getString(2);
                int count = c.getInt(3);
                long billDisc = c.getLong(4);
                long total = c.getLong(5);
                String cashier = c.getString(6);
                long created = c.getLong(7);

                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackgroundResource(R.drawable.bg_card);
                card.setPadding(20, 16, 20, 16);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 10;

                TextView t1 = new TextView(this);
                t1.setText(code + " — " + label);
                t1.setTypeface(null, Typeface.BOLD);
                t1.setTextSize(15f);
                t1.setTextColor(Color.BLACK);
                card.addView(t1);

                TextView t2 = new TextView(this);
                t2.setText(count + " items | " + MoneyUtils.formatCurrency(total, currency) +
                        " | " + cashier + "\nHeld: " + DateUtils.formatDateTime(created, dbHelper.getTimezone()));
                t2.setTextSize(12f);
                t2.setTextColor(getColor(R.color.text_secondary));
                card.addView(t2);

                card.setOnClickListener(v -> {
                    String[] opts = {"Resume into Active Cart", "Delete Held Draft"};
                    new AlertDialog.Builder(this)
                            .setTitle(code + " (" + label + ")")
                            .setItems(opts, (d, which) -> {
                                if (which == 0) {
                                    MainActivity.activeCart.clear();
                                    MainActivity.activeCart.addAll(posService.loadHeldBillItems(id));
                                    MainActivity.activeBillDiscountCents = billDisc;
                                    posService.deleteHeldBill(id);
                                    Toast.makeText(this, "Resumed " + code + " into POS cart.", Toast.LENGTH_SHORT).show();
                                    finish();
                                } else {
                                    new AlertDialog.Builder(this)
                                            .setTitle("Delete Held Bill?")
                                            .setPositiveButton("Delete", (d2, w2) -> {
                                                posService.deleteHeldBill(id);
                                                load();
                                            })
                                            .setNegativeButton("Cancel", null).show();
                                }
                            }).show();
                });
                llList.addView(card, lp);
            }
        }
    }
}
