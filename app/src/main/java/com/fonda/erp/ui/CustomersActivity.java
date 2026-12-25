package com.fonda.erp.ui;

import android.app.AlertDialog;
import android.content.ContentValues;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.util.MoneyUtils;

public class CustomersActivity extends AppCompatActivity {
    private DatabaseHelper dbHelper;
    private LinearLayout llList;
    private String cur;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Customers");
        dbHelper = FondaApp.get().getDb();
        cur = dbHelper.getCurrency();

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 20, 24, 24);

        Button btnAdd = new Button(this);
        btnAdd.setText("+ Add Customer");
        btnAdd.setAllCaps(false);
        btnAdd.setTypeface(null, Typeface.BOLD);
        btnAdd.setBackgroundColor(getColor(R.color.fonda_yellow));
        btnAdd.setTextColor(getColor(R.color.fonda_black));
        btnAdd.setOnClickListener(v -> showAdd());
        root.addView(btnAdd);

        llList = new LinearLayout(this);
        llList.setOrientation(LinearLayout.VERTICAL);
        llList.setPadding(0, 14, 0, 0);
        root.addView(llList);

        sv.addView(root);
        setContentView(sv);
        load();
    }

    private void load() {
        llList.removeAllViews();
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                "SELECT name, phone, credit_limit_cents, balance_cents FROM customers WHERE active = 1 ORDER BY is_default DESC, name ASC", null)) {
            while (c.moveToNext()) {
                TextView tv = new TextView(this);
                tv.setText(c.getString(0) + (c.getString(1) != null ? " | " + c.getString(1) : "") +
                        "\nDue: " + MoneyUtils.formatCurrency(c.getLong(3), cur) +
                        " | Credit Limit: " + MoneyUtils.formatAmount(c.getLong(2)));
                tv.setBackgroundResource(R.drawable.bg_card);
                tv.setPadding(20, 14, 20, 14);
                tv.setTextColor(Color.BLACK);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 8;
                llList.addView(tv, lp);
            }
        }
    }

    private void showAdd() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(32, 20, 32, 20);
        EditText etName = new EditText(this); etName.setHint("Customer Name *");
        EditText etPhone = new EditText(this); etPhone.setHint("Phone");
        EditText etLimit = new EditText(this); etLimit.setHint("Credit Limit (e.g. 50000)"); etLimit.setText("0");
        form.addView(etName); form.addView(etPhone); form.addView(etLimit);
        new AlertDialog.Builder(this)
                .setTitle("New Customer")
                .setView(form)
                .setPositiveButton("Save", (d, w) -> {
                    String n = etName.getText().toString().trim();
                    if (n.isEmpty()) return;
                    ContentValues cv = new ContentValues();
                    cv.put("name", n);
                    cv.put("phone", etPhone.getText().toString().trim());
                    cv.put("credit_limit_cents", MoneyUtils.parseMoney(etLimit.getText().toString()));
                    cv.put("active", 1);
                    cv.put("created_at", System.currentTimeMillis());
                    dbHelper.getWritableDatabase().insert("customers", null, cv);
                    Toast.makeText(this, "Customer added.", Toast.LENGTH_SHORT).show();
                    load();
                })
                .setNegativeButton("Cancel", null).show();
    }
}
