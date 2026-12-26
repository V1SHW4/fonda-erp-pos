package com.fonda.erp.ui;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.model.ProductItem;
import com.fonda.erp.service.InventoryService;
import com.fonda.erp.util.MoneyUtils;
import com.fonda.erp.widget.NumericKeypadDialog;
import com.fonda.erp.widget.PinAuthDialog;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;
import java.util.List;

/** Product master, batch/expiry indicators, stock adjustments (PIN-protected). */
public class InventoryFragment extends Fragment {
    private DatabaseHelper dbHelper;
    private InventoryService service;
    private LinearLayout llList;
    private String currency;
    private EditText pendingBarcodeField;

    private final ActivityResultLauncher<ScanOptions> barcodeLauncher =
            registerForActivityResult(new ScanContract(), result -> {
                if (result.getContents() != null && pendingBarcodeField != null) {
                    pendingBarcodeField.setText(result.getContents().trim());
                    Toast.makeText(requireContext(), "Scanned: " + result.getContents().trim(), Toast.LENGTH_SHORT).show();
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        dbHelper = FondaApp.get().getDb();
        service = new InventoryService(dbHelper);
        currency = dbHelper.getCurrency();

        SwipeRefreshLayout swipe = new SwipeRefreshLayout(requireContext());
        ScrollView sv = new ScrollView(requireContext());
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 20, 24, 24);

        Button btnAdd = new Button(requireContext());
        btnAdd.setText("+ Add New Product");
        btnAdd.setAllCaps(false);
        btnAdd.setTypeface(null, Typeface.BOLD);
        btnAdd.setBackgroundColor(requireContext().getColor(R.color.fonda_yellow));
        btnAdd.setTextColor(requireContext().getColor(R.color.fonda_black));
        btnAdd.setOnClickListener(v -> showAddProductDialog());
        root.addView(btnAdd);

        llList = new LinearLayout(requireContext());
        llList.setOrientation(LinearLayout.VERTICAL);
        llList.setPadding(0, 16, 0, 0);
        root.addView(llList);

        sv.addView(root);
        swipe.addView(sv);
        swipe.setOnRefreshListener(() -> { loadList(); swipe.setRefreshing(false); });
        loadList();
        return swipe;
    }

    private void loadList() {
        llList.removeAllViews();
        List<ProductItem> items = service.searchProducts("", null, false);
        if (items.isEmpty()) {
            TextView tv = new TextView(requireContext());
            tv.setText("No products yet. Tap '+ Add New Product' to begin.");
            tv.setPadding(16, 32, 16, 16);
            tv.setTextColor(requireContext().getColor(R.color.text_hint));
            llList.addView(tv);
            return;
        }
        for (ProductItem p : items) {
            LinearLayout card = new LinearLayout(requireContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card);
            card.setPadding(20, 16, 20, 16);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 10;

            TextView t1 = new TextView(requireContext());
            t1.setText(p.name + "  [" + p.sku + "]");
            t1.setTypeface(null, Typeface.BOLD);
            t1.setTextColor(Color.BLACK);
            card.addView(t1);

            TextView t2 = new TextView(requireContext());
            String info = "Stock: " + MoneyUtils.formatQty(p.stockMilli) + " " + p.unit +
                    "  |  Cost: " + MoneyUtils.formatAmount(p.costCents) +
                    "  |  Price: " + MoneyUtils.formatCurrency(p.priceCents, currency);
            if (p.nearestExpiry != null && !p.nearestExpiry.isEmpty()) {
                info += "\nNearest Expiry: " + p.nearestExpiry;
            }
            t2.setText(info);
            t2.setTextSize(12f);
            t2.setTextColor(p.stockMilli <= p.reorderLevelMilli
                    ? requireContext().getColor(R.color.status_danger)
                    : requireContext().getColor(R.color.text_secondary));
            card.addView(t2);

            card.setOnClickListener(v -> showAdjustDialog(p));
            llList.addView(card, lp);
        }
    }

    private void showAddProductDialog() {
        ScrollView sv = new ScrollView(requireContext());
        LinearLayout form = new LinearLayout(requireContext());
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(32, 24, 32, 24);

        EditText etSku = field(form, "SKU / Item Code *");
        EditText etName = field(form, "Product Name *");
        LinearLayout barcodeRow = new LinearLayout(requireContext());
        barcodeRow.setOrientation(LinearLayout.HORIZONTAL);
        EditText etBarcode = new EditText(requireContext());
        etBarcode.setHint("Barcode (Scan or type)");
        barcodeRow.addView(etBarcode, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button btnScanBarcode = new Button(requireContext());
        btnScanBarcode.setText("Scan");
        btnScanBarcode.setAllCaps(false);
        btnScanBarcode.setTypeface(null, Typeface.BOLD);
        btnScanBarcode.setBackgroundColor(requireContext().getColor(R.color.fonda_yellow));
        btnScanBarcode.setTextColor(requireContext().getColor(R.color.fonda_black));
        btnScanBarcode.setOnClickListener(v -> {
            pendingBarcodeField = etBarcode;
            ScanOptions opts = new ScanOptions();
            opts.setPrompt("Scan product barcode");
            opts.setBeepEnabled(true);
            opts.setOrientationLocked(true);
            barcodeLauncher.launch(opts);
        });
        barcodeRow.addView(btnScanBarcode);
        form.addView(barcodeRow);
        EditText etUnit = field(form, "Unit (pcs, kg, l, box)");
        etUnit.setText("pcs");
        EditText etCost = field(form, "Purchase Cost (e.g. 100.00)");
        EditText etPrice = field(form, "Selling Price (e.g. 150.00)");
        EditText etOpenQty = field(form, "Opening Quantity");
        etOpenQty.setText("0");
        EditText etReorder = field(form, "Reorder Level");
        etReorder.setText("5");
        EditText etExpiry = field(form, "Expiry Date YYYY-MM-DD (Optional)");
        CheckBox cbFrac = new CheckBox(requireContext());
        cbFrac.setText("Allow fractional quantity (e.g. 0.5 kg)");
        form.addView(cbFrac);
        sv.addView(form);

        new AlertDialog.Builder(requireContext())
                .setTitle("Add Product")
                .setView(sv)
                .setPositiveButton("Save", (d, w) -> {
                    try {
                        String sku = etSku.getText().toString().trim();
                        String name = etName.getText().toString().trim();
                        if (sku.isEmpty() || name.isEmpty()) {
                            Toast.makeText(requireContext(), "SKU and Name required.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        service.createProduct(sku, name, etBarcode.getText().toString(), 1,
                                etUnit.getText().toString(), cbFrac.isChecked(),
                                MoneyUtils.parseMoney(etCost.getText().toString()),
                                MoneyUtils.parseMoney(etPrice.getText().toString()),
                                MoneyUtils.parseQty(etReorder.getText().toString()),
                                MoneyUtils.parseQty(etOpenQty.getText().toString()),
                                etExpiry.getText().toString(),
                                !etExpiry.getText().toString().trim().isEmpty(),
                                FondaApp.get().getSession().getUserId(),
                                FondaApp.get().getSession().getUserName());
                        Toast.makeText(requireContext(), "Product saved.", Toast.LENGTH_SHORT).show();
                        loadList();
                    } catch (Exception e) {
                        Toast.makeText(requireContext(), "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void showAdjustDialog(ProductItem p) {
        String[] opts = {"Add Stock (+)", "Remove / Damage Stock (-)"};
        new AlertDialog.Builder(requireContext())
                .setTitle("Stock Adjust: " + p.name)
                .setItems(opts, (d, which) -> {
                    boolean add = (which == 0);
                    PinAuthDialog.request(requireContext(), "Stock Adjustment", (uid, uname) ->
                            NumericKeypadDialog.showDecimal(requireContext(),
                                    (add ? "Add Qty (" : "Remove Qty (") + p.unit + ")", "1", val -> {
                                        long q = MoneyUtils.parseQty(val);
                                        if (q <= 0) return;
                                        service.adjustStock(p.id, add ? q : -q, p.costCents,
                                                add ? "ADJUSTMENT" : "DAMAGE",
                                                add ? "Manual stock add" : "Manual stock removal", uid, uname);
                                        Toast.makeText(requireContext(), "Stock adjusted.", Toast.LENGTH_SHORT).show();
                                        loadList();
                                    }));
                }).show();
    }

    private EditText field(LinearLayout parent, String hint) {
        EditText et = new EditText(requireContext());
        et.setHint(hint);
        parent.addView(et);
        return et;
    }
}
