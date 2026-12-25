package com.fonda.erp.ui;

import android.app.AlertDialog;
import android.content.ContentValues;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.service.PurchaseService;
import com.fonda.erp.util.DateUtils;
import com.fonda.erp.util.MoneyUtils;
import java.util.ArrayList;
import java.util.List;

/** Suppliers CRUD & atomic Purchase Receipt entry with batch & expiry. */
public class PurchasesFragment extends Fragment {
    private DatabaseHelper dbHelper;
    private PurchaseService service;
    private LinearLayout llList;
    private String currency;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        dbHelper = FondaApp.get().getDb();
        service = new PurchaseService(dbHelper);
        currency = dbHelper.getCurrency();

        ScrollView sv = new ScrollView(requireContext());
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 20, 24, 24);

        LinearLayout btns = new LinearLayout(requireContext());
        btns.setOrientation(LinearLayout.HORIZONTAL);
        Button btnSup = new Button(requireContext());
        btnSup.setText("+ Add Supplier");
        btnSup.setAllCaps(false);
        btnSup.setBackgroundColor(requireContext().getColor(R.color.fonda_black));
        btnSup.setTextColor(Color.WHITE);
        btnSup.setOnClickListener(v -> showAddSupplier());
        btns.addView(btnSup, new LinearLayout.LayoutParams(0, 120, 1f));

        Button btnPur = new Button(requireContext());
        btnPur.setText("+ New Purchase");
        btnPur.setAllCaps(false);
        btnPur.setTypeface(null, Typeface.BOLD);
        btnPur.setBackgroundColor(requireContext().getColor(R.color.fonda_yellow));
        btnPur.setTextColor(requireContext().getColor(R.color.fonda_black));
        btnPur.setOnClickListener(v -> showNewPurchase());
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, 120, 1f);
        pLp.leftMargin = 10;
        btns.addView(btnPur, pLp);
        root.addView(btns);

        llList = new LinearLayout(requireContext());
        llList.setOrientation(LinearLayout.VERTICAL);
        llList.setPadding(0, 16, 0, 0);
        root.addView(llList);

        sv.addView(root);
        loadPurchases();
        return sv;
    }

    private void loadPurchases() {
        llList.removeAllViews();
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                "SELECT p.purchase_no, s.name, p.purchase_date, p.total_cents, p.due_cents " +
                        "FROM purchases p JOIN suppliers s ON s.id = p.supplier_id ORDER BY p.id DESC LIMIT 50", null)) {
            if (c.getCount() == 0) {
                TextView empty = new TextView(requireContext());
                empty.setText("No purchases recorded yet. Add a supplier first, then record a purchase.");
                empty.setTextColor(requireContext().getColor(R.color.text_hint));
                empty.setPadding(12, 24, 12, 12);
                llList.addView(empty);
                return;
            }
            while (c.moveToNext()) {
                LinearLayout card = new LinearLayout(requireContext());
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackgroundResource(R.drawable.bg_card);
                card.setPadding(20, 14, 20, 14);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 8;

                TextView t1 = new TextView(requireContext());
                t1.setText(c.getString(0) + " — " + c.getString(1));
                t1.setTypeface(null, Typeface.BOLD);
                t1.setTextColor(Color.BLACK);
                card.addView(t1);

                TextView t2 = new TextView(requireContext());
                t2.setText(c.getString(2) + " | Total: " + MoneyUtils.formatCurrency(c.getLong(3), currency) +
                        " | Due: " + MoneyUtils.formatAmount(c.getLong(4)));
                t2.setTextSize(12f);
                t2.setTextColor(requireContext().getColor(R.color.text_secondary));
                card.addView(t2);
                llList.addView(card, lp);
            }
        }
    }

    private void showAddSupplier() {
        LinearLayout form = new LinearLayout(requireContext());
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(32, 20, 32, 20);
        EditText etName = new EditText(requireContext()); etName.setHint("Supplier Name *");
        EditText etPhone = new EditText(requireContext()); etPhone.setHint("Phone");
        form.addView(etName); form.addView(etPhone);
        new AlertDialog.Builder(requireContext())
                .setTitle("New Supplier")
                .setView(form)
                .setPositiveButton("Save", (d, w) -> {
                    String n = etName.getText().toString().trim();
                    if (n.isEmpty()) return;
                    ContentValues cv = new ContentValues();
                    cv.put("name", n);
                    cv.put("phone", etPhone.getText().toString().trim());
                    cv.put("active", 1);
                    cv.put("created_at", System.currentTimeMillis());
                    dbHelper.getWritableDatabase().insert("suppliers", null, cv);
                    Toast.makeText(requireContext(), "Supplier added.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void showNewPurchase() {
        List<Long> supIds = new ArrayList<>();
        List<String> supNames = new ArrayList<>();
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery("SELECT id, name FROM suppliers WHERE active = 1", null)) {
            while (c.moveToNext()) { supIds.add(c.getLong(0)); supNames.add(c.getString(1)); }
        }
        if (supIds.isEmpty()) {
            Toast.makeText(requireContext(), "Add a supplier first.", Toast.LENGTH_SHORT).show();
            return;
        }
        List<Long> prodIds = new ArrayList<>();
        List<String> prodNames = new ArrayList<>();
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery("SELECT id, name FROM products WHERE active = 1", null)) {
            while (c.moveToNext()) { prodIds.add(c.getLong(0)); prodNames.add(c.getString(1)); }
        }
        if (prodIds.isEmpty()) {
            Toast.makeText(requireContext(), "Add a product first.", Toast.LENGTH_SHORT).show();
            return;
        }

        new AlertDialog.Builder(requireContext())
                .setTitle("Select Supplier")
                .setItems(supNames.toArray(new String[0]), (d, sIdx) ->
                        new AlertDialog.Builder(requireContext())
                                .setTitle("Select Product")
                                .setItems(prodNames.toArray(new String[0]), (d2, pIdx) ->
                                        showPurchaseDetailsDialog(supIds.get(sIdx), prodIds.get(pIdx), prodNames.get(pIdx)))
                                .show())
                .show();
    }

    private void showPurchaseDetailsDialog(long supplierId, long productId, String prodName) {
        LinearLayout form = new LinearLayout(requireContext());
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(32, 20, 32, 20);
        EditText etInv = new EditText(requireContext()); etInv.setHint("Supplier Invoice No");
        EditText etBatch = new EditText(requireContext()); etBatch.setHint("Batch No (Optional)");
        EditText etExp = new EditText(requireContext()); etExp.setHint("Expiry YYYY-MM-DD (Optional)");
        EditText etQty = new EditText(requireContext()); etQty.setHint("Quantity *"); etQty.setText("10");
        EditText etCost = new EditText(requireContext()); etCost.setHint("Unit Cost *");
        EditText etPaid = new EditText(requireContext()); etPaid.setHint("Amount Paid Now (0 for credit)"); etPaid.setText("0");
        form.addView(etInv); form.addView(etBatch); form.addView(etExp);
        form.addView(etQty); form.addView(etCost); form.addView(etPaid);

        new AlertDialog.Builder(requireContext())
                .setTitle("Purchase: " + prodName)
                .setView(form)
                .setPositiveButton("Post Receipt", (d, w) -> {
                    try {
                        service.postQuickPurchase(supplierId, etInv.getText().toString(),
                                DateUtils.todayDate(dbHelper.getTimezone()),
                                productId, etBatch.getText().toString(), etExp.getText().toString(),
                                MoneyUtils.parseQty(etQty.getText().toString()),
                                MoneyUtils.parseMoney(etCost.getText().toString()),
                                0, 0, MoneyUtils.parseMoney(etPaid.getText().toString()), "CASH",
                                FondaApp.get().getSession().getUserId(),
                                FondaApp.get().getSession().getUserName());
                        Toast.makeText(requireContext(), "Purchase posted to stock & ledger.", Toast.LENGTH_SHORT).show();
                        loadPurchases();
                    } catch (Exception e) {
                        Toast.makeText(requireContext(), "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }
}
