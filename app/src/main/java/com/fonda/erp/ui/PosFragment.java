package com.fonda.erp.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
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
import com.fonda.erp.model.CartItem;
import com.fonda.erp.model.ProductItem;
import com.fonda.erp.printer.EscPosPrinterService;
import com.fonda.erp.printer.PrinterManager;
import com.fonda.erp.printer.ReceiptFormatter;
import com.fonda.erp.service.InventoryService;
import com.fonda.erp.service.PosService;
import com.fonda.erp.util.MoneyUtils;
import com.fonda.erp.widget.NumericKeypadDialog;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;
import java.util.ArrayList;
import java.util.List;

/**
 * Primary high-speed offline POS screen (SRS §7 & §8):
 * SKU/barcode search, camera scan, cart with custom keypad editing, price override audit,
 * bill discount, multiple held bills, cash/card/bank/credit/split checkout, auto-print + retry.
 */
public class PosFragment extends Fragment {
    private DatabaseHelper dbHelper;
    private InventoryService inventoryService;
    private PosService posService;
    private PrinterManager printer;

    private EditText etSearch;
    private TextView tvStatus, tvTotals, tvCustomer;
    private LinearLayout llProducts, llCart;
    private SwipeRefreshLayout swipe;
    private String currency = "LKR";

    private final ActivityResultLauncher<ScanOptions> barcodeLauncher =
            registerForActivityResult(new ScanContract(), result -> {
                if (result.getContents() != null) {
                    handleScannedCode(result.getContents());
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        dbHelper = FondaApp.get().getDb();
        inventoryService = new InventoryService(dbHelper);
        posService = new PosService(dbHelper);
        printer = new EscPosPrinterService(dbHelper);
        currency = dbHelper.getCurrency();

        swipe = new SwipeRefreshLayout(requireContext());
        ScrollView scroll = new ScrollView(requireContext());
        scroll.setBackgroundColor(requireContext().getColor(R.color.surface_muted));
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 18, 24, 24);

        // Header status strip (printer status + held bills count + refresh)
        LinearLayout header = new LinearLayout(requireContext());
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(20, 14, 20, 14);
        header.setBackgroundResource(R.drawable.bg_yellow_badge);
        header.setElevation(4f);

        tvStatus = new TextView(requireContext());
        tvStatus.setTextSize(12f);
        tvStatus.setTypeface(null, Typeface.BOLD);
        tvStatus.setTextColor(requireContext().getColor(R.color.fonda_black));
        header.addView(tvStatus, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button btnHeld = smallBtn("Held Bills", requireContext().getColor(R.color.fonda_black), Color.WHITE);
        btnHeld.setOnClickListener(v -> startActivity(new Intent(requireContext(), HeldBillsActivity.class)));
        header.addView(btnHeld);
        root.addView(header);

        // Search + Barcode Scan bar
        LinearLayout searchRow = new LinearLayout(requireContext());
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.topMargin = 14;

        etSearch = new EditText(requireContext());
        etSearch.setHint("Search name / SKU / barcode...");
        etSearch.setSingleLine(true);
        etSearch.setBackgroundResource(R.drawable.bg_input);
        etSearch.setPadding(20, 18, 20, 18);
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                loadProducts(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            ProductItem exact = inventoryService.findExactByCode(etSearch.getText().toString());
            if (exact != null) {
                addToCart(exact);
                etSearch.setText("");
                return true;
            }
            return false;
        });
        searchRow.addView(etSearch, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button btnScan = smallBtn("Scan", requireContext().getColor(R.color.fonda_yellow), requireContext().getColor(R.color.fonda_black));
        btnScan.setOnClickListener(v -> {
            ScanOptions opts = new ScanOptions();
            opts.setPrompt("Scan product barcode or QR");
            opts.setBeepEnabled(true);
            opts.setOrientationLocked(true);
            barcodeLauncher.launch(opts);
        });
        LinearLayout.LayoutParams scanLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        scanLp.leftMargin = 8;
        searchRow.addView(btnScan, scanLp);
        root.addView(searchRow, srLp);

        // Customer selector row
        LinearLayout custRow = new LinearLayout(requireContext());
        custRow.setOrientation(LinearLayout.HORIZONTAL);
        custRow.setGravity(Gravity.CENTER_VERTICAL);
        custRow.setPadding(0, 10, 0, 6);
        tvCustomer = new TextView(requireContext());
        tvCustomer.setTextSize(13f);
        tvCustomer.setTextColor(requireContext().getColor(R.color.text_secondary));
        custRow.addView(tvCustomer, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button btnPickCust = smallBtn("Customer", Color.parseColor("#E5E7EB"), Color.BLACK);
        btnPickCust.setOnClickListener(v -> showCustomerPicker());
        custRow.addView(btnPickCust);
        root.addView(custRow);

        // Products section
        TextView pTitle = sectionLabel("Quick Add Products (tap to add)");
        root.addView(pTitle);
        llProducts = new LinearLayout(requireContext());
        llProducts.setOrientation(LinearLayout.VERTICAL);
        root.addView(llProducts);

        // Cart section
        TextView cTitle = sectionLabel("Active Cart (tap qty/price to edit with custom keypad)");
        root.addView(cTitle);
        llCart = new LinearLayout(requireContext());
        llCart.setOrientation(LinearLayout.VERTICAL);
        root.addView(llCart);

        // Summary box
        tvTotals = new TextView(requireContext());
        tvTotals.setBackgroundResource(R.drawable.bg_card);
        tvTotals.setPadding(24, 20, 24, 20);
        tvTotals.setTextSize(15f);
        tvTotals.setTypeface(Typeface.MONOSPACE);
        tvTotals.setTextColor(Color.BLACK);
        LinearLayout.LayoutParams totLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        totLp.topMargin = 14;
        root.addView(tvTotals, totLp);

        // Action row 1: Hold / Bill Discount / Clear
        LinearLayout actRow1 = new LinearLayout(requireContext());
        actRow1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams a1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        a1Lp.topMargin = 12;

        Button btnHold = weightBtn("Hold Bill", requireContext().getColor(R.color.fonda_black), Color.WHITE);
        btnHold.setOnClickListener(v -> holdCurrentBill());
        actRow1.addView(btnHold);

        Button btnDisc = weightBtn("Bill Disc", Color.parseColor("#E5E7EB"), Color.BLACK);
        btnDisc.setOnClickListener(v ->
                NumericKeypadDialog.showDecimal(requireContext(), "Bill Discount Amount",
                        MoneyUtils.formatPlain(MainActivity.activeBillDiscountCents), val -> {
                            MainActivity.activeBillDiscountCents = MoneyUtils.parseMoney(val);
                            refreshCart();
                        }));
        actRow1.addView(btnDisc);

        Button btnClear = weightBtn("Clear", requireContext().getColor(R.color.status_danger_bg),
                requireContext().getColor(R.color.status_danger));
        btnClear.setOnClickListener(v -> {
            if (MainActivity.activeCart.isEmpty()) return;
            new AlertDialog.Builder(requireContext())
                    .setTitle("Clear Cart?")
                    .setMessage("Remove all items from the active cart?")
                    .setPositiveButton("Clear", (d, w) -> {
                        MainActivity.activeCart.clear();
                        MainActivity.activeBillDiscountCents = 0L;
                        refreshCart();
                    })
                    .setNegativeButton("Cancel", null).show();
        });
        actRow1.addView(btnClear);
        root.addView(actRow1, a1Lp);

        // Checkout button
        Button btnCheckout = new Button(requireContext());
        btnCheckout.setText("Checkout & Complete Sale");
        btnCheckout.setTextSize(17f);
        btnCheckout.setTypeface(null, Typeface.BOLD);
        btnCheckout.setAllCaps(false);
        btnCheckout.setBackgroundColor(requireContext().getColor(R.color.fonda_yellow));
        btnCheckout.setTextColor(requireContext().getColor(R.color.fonda_black));
        btnCheckout.setOnClickListener(v -> showCheckoutDialog());
        LinearLayout.LayoutParams coLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 132);
        coLp.topMargin = 12;
        root.addView(btnCheckout, coLp);

        scroll.addView(root);
        swipe.addView(scroll);
        swipe.setOnRefreshListener(() -> {
            refreshAll();
            swipe.setRefreshing(false);
        });

        refreshAll();
        return swipe;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (dbHelper != null) refreshAll();
    }

    private void refreshAll() {
        int heldCount = 0;
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery("SELECT COUNT(*) FROM held_bills", null)) {
            if (c.moveToFirst()) heldCount = c.getInt(0);
        }
        tvStatus.setText("Printer: " + printer.getStatusLabel() + "  |  Held: " + heldCount);
        tvCustomer.setText("Customer: " + MainActivity.activeCustomerName);
        loadProducts(etSearch != null ? etSearch.getText().toString() : "");
        refreshCart();
    }

    private void handleScannedCode(String code) {
        ProductItem exact = inventoryService.findExactByCode(code);
        if (exact != null) {
            addToCart(exact);
            Toast.makeText(requireContext(), "Added: " + exact.name, Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(requireContext(), "No product found for code: " + code, Toast.LENGTH_LONG).show();
        }
    }

    private void loadProducts(String query) {
        llProducts.removeAllViews();
        List<ProductItem> items = inventoryService.searchProducts(query, null, false);
        if (items.isEmpty()) {
            TextView empty = new TextView(requireContext());
            empty.setText("No products yet. Add products in the Inventory tab.");
            empty.setTextColor(requireContext().getColor(R.color.text_hint));
            empty.setPadding(12, 16, 12, 16);
            llProducts.addView(empty);
            return;
        }
        int limit = Math.min(items.size(), 15);
        for (int i = 0; i < limit; i++) {
            ProductItem p = items.get(i);
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(18, 14, 18, 14);
            row.setBackgroundResource(R.drawable.bg_card);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 6;

            LinearLayout info = new LinearLayout(requireContext());
            info.setOrientation(LinearLayout.VERTICAL);
            TextView t1 = new TextView(requireContext());
            t1.setText(p.name + " [" + p.sku + "]");
            t1.setTextSize(14f);
            t1.setTypeface(null, Typeface.BOLD);
            t1.setTextColor(Color.BLACK);
            info.addView(t1);

            TextView t2 = new TextView(requireContext());
            String stockTxt = "Stock: " + MoneyUtils.formatQty(p.stockMilli) + " " + p.unit;
            if (p.stockMilli <= p.reorderLevelMilli) stockTxt += " (LOW)";
            t2.setText(stockTxt);
            t2.setTextSize(12f);
            t2.setTextColor(p.stockMilli <= p.reorderLevelMilli
                    ? requireContext().getColor(R.color.status_danger)
                    : requireContext().getColor(R.color.text_secondary));
            info.addView(t2);
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView price = new TextView(requireContext());
            price.setText(MoneyUtils.formatCurrency(p.priceCents, currency));
            price.setTypeface(null, Typeface.BOLD);
            price.setTextColor(requireContext().getColor(R.color.fonda_black));
            row.addView(price);

            row.setOnClickListener(v -> addToCart(p));
            llProducts.addView(row, lp);
        }
    }

    private void addToCart(ProductItem p) {
        for (CartItem ci : MainActivity.activeCart) {
            if (ci.productId == p.id) {
                ci.qtyMilli += MoneyUtils.QTY_SCALE;
                refreshCart();
                return;
            }
        }
        CartItem ci = new CartItem();
        ci.productId = p.id;
        ci.sku = p.sku;
        ci.name = p.name;
        ci.unit = p.unit;
        ci.allowFractional = p.allowFractional;
        ci.qtyMilli = MoneyUtils.QTY_SCALE;
        ci.originalPriceCents = p.priceCents;
        ci.unitPriceCents = p.priceCents;
        MainActivity.activeCart.add(ci);
        refreshCart();
    }

    private void refreshCart() {
        llCart.removeAllViews();
        long subtotal = 0L, lineDisc = 0L;
        if (MainActivity.activeCart.isEmpty()) {
            TextView empty = new TextView(requireContext());
            empty.setText("Cart is empty.");
            empty.setTextColor(requireContext().getColor(R.color.text_hint));
            empty.setPadding(12, 16, 12, 16);
            llCart.addView(empty);
        } else {
            for (int i = 0; i < MainActivity.activeCart.size(); i++) {
                CartItem ci = MainActivity.activeCart.get(i);
                subtotal += ci.getGrossCents();
                lineDisc += ci.getEffectiveDiscountCents();

                LinearLayout row = new LinearLayout(requireContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(16, 12, 16, 12);
                row.setBackgroundResource(R.drawable.bg_input);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 6;

                TextView t = new TextView(requireContext());
                t.setText((i + 1) + ". " + ci.name + "\n   " +
                        MoneyUtils.formatQty(ci.qtyMilli) + " " + ci.unit + " × " +
                        MoneyUtils.formatPlain(ci.unitPriceCents) +
                        (ci.getEffectiveDiscountCents() > 0 ? " (-" + MoneyUtils.formatPlain(ci.getEffectiveDiscountCents()) + ")" : ""));
                t.setTextSize(13f);
                t.setTextColor(Color.BLACK);
                row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView tot = new TextView(requireContext());
                tot.setText(MoneyUtils.formatPlain(ci.getLineTotalCents()));
                tot.setTypeface(null, Typeface.BOLD);
                tot.setTextColor(Color.BLACK);
                tot.setPadding(12, 0, 12, 0);
                row.addView(tot);

                final int idx = i;
                Button btnDel = smallBtn("X", requireContext().getColor(R.color.status_danger_bg),
                        requireContext().getColor(R.color.status_danger));
                btnDel.setOnClickListener(v -> {
                    MainActivity.activeCart.remove(idx);
                    refreshCart();
                });
                row.addView(btnDel);

                row.setOnClickListener(v -> showEditLineDialog(ci));
                llCart.addView(row, lp);
            }
        }
        long total = Math.max(0L, subtotal - lineDisc - MainActivity.activeBillDiscountCents);
        tvTotals.setText(String.format(
                "Subtotal:      %s %s\nLine Disc:    -%s\nBill Disc:    -%s\nGRAND TOTAL:   %s %s",
                currency, MoneyUtils.formatAmount(subtotal),
                MoneyUtils.formatAmount(lineDisc),
                MoneyUtils.formatAmount(MainActivity.activeBillDiscountCents),
                currency, MoneyUtils.formatAmount(total)));
    }

    private void showEditLineDialog(CartItem ci) {
        String[] options = {"Edit Quantity (Keypad)", "Edit Line Discount (Keypad)", "Override Unit Price (Keypad)"};
        new AlertDialog.Builder(requireContext())
                .setTitle(ci.name)
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        new NumericKeypadDialog(requireContext(), "Quantity (" + ci.unit + ")",
                                MoneyUtils.formatQty(ci.qtyMilli), ci.allowFractional, false, 10, val -> {
                            long q = MoneyUtils.parseQty(val);
                            if (q > 0) { ci.qtyMilli = q; refreshCart(); }
                        }).show();
                    } else if (which == 1) {
                        NumericKeypadDialog.showDecimal(requireContext(), "Line Discount Amount",
                                MoneyUtils.formatPlain(ci.discountCents), val -> {
                                    ci.discountBps = 0;
                                    ci.discountCents = MoneyUtils.parseMoney(val);
                                    refreshCart();
                                });
                    } else {
                        NumericKeypadDialog.showDecimal(requireContext(), "Override Price",
                                MoneyUtils.formatPlain(ci.unitPriceCents), val -> {
                                    ci.unitPriceCents = MoneyUtils.parseMoney(val);
                                    ci.overrideReason = "Manual override via POS";
                                    refreshCart();
                                });
                    }
                }).show();
    }

    private void holdCurrentBill() {
        if (MainActivity.activeCart.isEmpty()) {
            Toast.makeText(requireContext(), "Cart is empty.", Toast.LENGTH_SHORT).show();
            return;
        }
        EditText etLabel = new EditText(requireContext());
        etLabel.setHint("Label / Customer note (optional)");
        new AlertDialog.Builder(requireContext())
                .setTitle("Hold Current Bill")
                .setView(etLabel)
                .setPositiveButton("Hold & New Sale", (d, w) -> {
                    try {
                        posService.holdBill(etLabel.getText().toString(),
                                new ArrayList<>(MainActivity.activeCart),
                                MainActivity.activeBillDiscountCents,
                                MainActivity.activeCustomerId,
                                FondaApp.get().getSession().getUserId(),
                                FondaApp.get().getSession().getUserName(), "");
                        MainActivity.activeCart.clear();
                        MainActivity.activeBillDiscountCents = 0L;
                        MainActivity.activeCustomerId = null;
                        MainActivity.activeCustomerName = "Walk-in Customer";
                        Toast.makeText(requireContext(), "Bill held in SQLite.", Toast.LENGTH_SHORT).show();
                        refreshAll();
                    } catch (Exception e) {
                        Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void showCustomerPicker() {
        List<Long> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                "SELECT id, name, balance_cents FROM customers WHERE active = 1 ORDER BY is_default DESC, name ASC", null)) {
            while (c.moveToNext()) {
                ids.add(c.getLong(0));
                long bal = c.getLong(2);
                names.add(c.getString(1) + (bal > 0 ? " (Due: " + MoneyUtils.formatAmount(bal) + ")" : ""));
            }
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Select Customer")
                .setItems(names.toArray(new String[0]), (d, which) -> {
                    MainActivity.activeCustomerId = ids.get(which);
                    MainActivity.activeCustomerName = names.get(which);
                    tvCustomer.setText("Customer: " + MainActivity.activeCustomerName);
                }).show();
    }

    private void showCheckoutDialog() {
        if (MainActivity.activeCart.isEmpty()) {
            Toast.makeText(requireContext(), "Cart is empty.", Toast.LENGTH_SHORT).show();
            return;
        }
        long grand = 0L;
        for (CartItem ci : MainActivity.activeCart) grand += ci.getLineTotalCents();
        grand = Math.max(0L, grand - MainActivity.activeBillDiscountCents);
        final long finalGrand = grand;

        String[] methods = {"Cash", "Card", "Bank Transfer", "Credit (Customer Due)"};
        new AlertDialog.Builder(requireContext())
                .setTitle("Checkout — " + MoneyUtils.formatCurrency(finalGrand, currency))
                .setItems(methods, (d, which) -> {
                    String method = which == 0 ? "CASH" : which == 1 ? "CARD" : which == 2 ? "BANK_TRANSFER" : "CREDIT";
                    if ("CASH".equals(method)) {
                        NumericKeypadDialog.showDecimal(requireContext(),
                                "Cash Tendered (Due: " + MoneyUtils.formatPlain(finalGrand) + ")",
                                MoneyUtils.formatPlain(finalGrand), val -> {
                                    long tendered = MoneyUtils.parseMoney(val);
                                    if (tendered < finalGrand) {
                                        Toast.makeText(requireContext(), "Insufficient cash tendered.", Toast.LENGTH_SHORT).show();
                                        return;
                                    }
                                    finalizeSale(method, tendered);
                                });
                    } else {
                        finalizeSale(method, finalGrand);
                    }
                }).show();
    }

    private void finalizeSale(String method, long tenderedCents) {
        try {
            List<PosService.PaymentLine> payments = new ArrayList<>();
            payments.add(new PosService.PaymentLine(method, tenderedCents, null, ""));
            PosService.SaleResult res = posService.completeSale(
                    new ArrayList<>(MainActivity.activeCart),
                    MainActivity.activeBillDiscountCents,
                    MainActivity.activeCustomerId,
                    MainActivity.activeCustomerName,
                    payments,
                    FondaApp.get().getSession().getUserId(),
                    FondaApp.get().getSession().getUserName(),
                    "", false);

            // Clear active cart immediately after commit succeeds
            MainActivity.activeCart.clear();
            MainActivity.activeBillDiscountCents = 0L;
            MainActivity.activeCustomerId = null;
            MainActivity.activeCustomerName = "Walk-in Customer";
            refreshAll();

            // Auto-print if enabled (failure never reverses committed sale)
            boolean autoPrint = "1".equals(dbHelper.getSetting("auto_print_receipt", "1"));
            String printMsg = "";
            if (autoPrint && printer.isConfigured()) {
                new Thread(() -> {
                    PrinterManager.PrintResult pr = printer.printReceiptForSale(res.saleId, false);
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> showSaleSuccessDialog(res, pr));
                    }
                }).start();
            } else {
                showSaleSuccessDialog(res, new PrinterManager.PrintResult(false,
                        autoPrint ? "Printer not configured. You can preview or retry later." : "Auto-print disabled."));
            }
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Sale failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showSaleSuccessDialog(PosService.SaleResult res, PrinterManager.PrintResult pr) {
        String msg = "Invoice: " + res.invoiceNo + "\n" +
                "Total: " + MoneyUtils.formatCurrency(res.totalCents, currency) + "\n" +
                "Paid: " + MoneyUtils.formatCurrency(res.paidCents, currency) + "\n" +
                "Change: " + MoneyUtils.formatCurrency(res.changeCents, currency) + "\n\n" +
                "Print: " + (pr.success ? "OK" : "FAILED — " + pr.message);
        new AlertDialog.Builder(requireContext())
                .setTitle("Sale Completed")
                .setMessage(msg)
                .setPositiveButton("New Sale", null)
                .setNeutralButton("Receipt Preview", (d, w) -> showReceiptPreview(res.saleId))
                .setNegativeButton(pr.success ? "Reprint" : "Retry Print", (d, w) ->
                        new Thread(() -> {
                            PrinterManager.PrintResult r2 = printer.printReceiptForSale(res.saleId, pr.success);
                            if (getActivity() != null) {
                                getActivity().runOnUiThread(() ->
                                        Toast.makeText(requireContext(), r2.message, Toast.LENGTH_LONG).show());
                            }
                        }).start())
                .show();
    }

    private void showReceiptPreview(long saleId) {
        int widthMm = Integer.parseInt(dbHelper.getSetting("printer_width_mm", "80"));
        String text = ReceiptFormatter.buildReceiptText(dbHelper, saleId, false, widthMm);
        TextView tv = new TextView(requireContext());
        tv.setText(text);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(10f);
        tv.setPadding(24, 24, 24, 24);
        tv.setTextColor(Color.BLACK);
        ScrollView sv = new ScrollView(requireContext());
        sv.addView(tv);
        new AlertDialog.Builder(requireContext())
                .setTitle("Receipt Preview (" + widthMm + "mm)")
                .setView(sv)
                .setPositiveButton("Close", null).show();
    }

    private TextView sectionLabel(String text) {
        TextView tv = new TextView(requireContext());
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(requireContext().getColor(R.color.text_secondary));
        tv.setPadding(0, 14, 0, 6);
        return tv;
    }

    private Button smallBtn(String text, int bg, int fg) {
        Button b = new Button(requireContext());
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12f);
        b.setBackgroundColor(bg);
        b.setTextColor(fg);
        b.setPadding(20, 0, 20, 0);
        return b;
    }

    private Button weightBtn(String text, int bg, int fg) {
        Button b = smallBtn(text, bg, fg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 110, 1f);
        lp.setMargins(4, 0, 4, 0);
        b.setLayoutParams(lp);
        return b;
    }
}
