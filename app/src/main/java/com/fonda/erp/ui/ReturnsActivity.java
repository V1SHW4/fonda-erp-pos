package com.fonda.erp.ui;

import android.app.AlertDialog;
import android.database.Cursor;
import android.graphics.Color;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.service.PosService;
import com.fonda.erp.util.MoneyUtils;
import com.fonda.erp.widget.NumericKeypadDialog;

/** Sales Returns & Refunds linked to original sale line with stock disposition & ledger reversal. */
public class ReturnsActivity extends AppCompatActivity {
    private DatabaseHelper dbHelper;
    private PosService posService;
    private LinearLayout llList;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Sales Returns & Refunds");
        dbHelper = FondaApp.get().getDb();
        posService = new PosService(dbHelper);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        llList = new LinearLayout(this);
        llList.setOrientation(LinearLayout.VERTICAL);
        llList.setPadding(24, 20, 24, 24);
        sv.addView(llList);
        setContentView(sv);
        loadLines();
    }

    private void loadLines() {
        llList.removeAllViews();
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                "SELECT sl.id, s.invoice_no, sl.product_name_snapshot, sl.qty_milli, sl.returned_qty_milli, sl.unit_price_cents " +
                        "FROM sale_lines sl JOIN sales s ON s.id = sl.sale_id " +
                        "WHERE sl.qty_milli > sl.returned_qty_milli ORDER BY sl.id DESC LIMIT 60", null)) {
            if (c.getCount() == 0) {
                TextView empty = new TextView(this);
                empty.setText("No returnable sale lines found.");
                empty.setPadding(12, 24, 12, 12);
                llList.addView(empty);
                return;
            }
            while (c.moveToNext()) {
                long lineId = c.getLong(0);
                String inv = c.getString(1);
                String prod = c.getString(2);
                long sold = c.getLong(3);
                long ret = c.getLong(4);
                long rem = sold - ret;

                TextView tv = new TextView(this);
                tv.setText(inv + " — " + prod + "\nReturnable: " + MoneyUtils.formatQty(rem) +
                        " @ " + MoneyUtils.formatPlain(c.getLong(5)));
                tv.setBackgroundResource(R.drawable.bg_card);
                tv.setPadding(20, 14, 20, 14);
                tv.setTextColor(Color.BLACK);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 8;
                tv.setOnClickListener(v -> NumericKeypadDialog.showDecimal(this,
                        "Return Qty (max " + MoneyUtils.formatQty(rem) + ")", "1", val -> {
                            long q = MoneyUtils.parseQty(val);
                            if (q <= 0 || q > rem) {
                                Toast.makeText(this, "Invalid return qty.", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            EditText etReason = new EditText(this);
                            etReason.setHint("Return reason");
                            new AlertDialog.Builder(this)
                                    .setTitle("Confirm Return (" + MoneyUtils.formatQty(q) + ")")
                                    .setView(etReason)
                                    .setPositiveButton("Restock & Refund Cash", (d, w) -> {
                                        try {
                                            posService.processSaleReturn(lineId, q, "RESTOCK", "CASH",
                                                    etReason.getText().toString().trim(),
                                                    FondaApp.get().getSession().getUserId(),
                                                    FondaApp.get().getSession().getUserName());
                                            Toast.makeText(this, "Return processed.", Toast.LENGTH_SHORT).show();
                                            loadLines();
                                        } catch (Exception e) {
                                            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                                        }
                                    })
                                    .setNegativeButton("Cancel", null).show();
                        }));
                llList.addView(tv, lp);
            }
        }
    }
}
