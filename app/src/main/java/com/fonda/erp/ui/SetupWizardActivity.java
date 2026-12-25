package com.fonda.erp.ui;

import android.content.ContentValues;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.model.BusinessProfile;
import com.fonda.erp.printer.ReceiptFormatter;
import com.fonda.erp.service.AccountingService;
import com.fonda.erp.util.DateUtils;
import com.fonda.erp.util.MoneyUtils;
import com.fonda.erp.util.PinSecurity;
import com.fonda.erp.widget.NumericKeypadDialog;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * One-time First-Launch Setup Wizard (SRS §4.1):
 * Shop profile, optional logo, currency, timezone, receipt preview, PIN setup (custom keypad),
 * and optional opening cash/bank balances posted as opening balance journal entries.
 */
public class SetupWizardActivity extends AppCompatActivity {
    private EditText etName, etPhone, etAddress, etWebsite, etCurrency, etTimezone;
    private TextView tvPin, tvPinConfirm, tvOpenCash, tvOpenBank, tvPreview;
    private ImageView ivLogo;
    private String logoPath = "";
    private String pinValue = "";
    private String pinConfirmValue = "";
    private String openCashStr = "0.00";
    private String openBankStr = "0.00";

    private final ActivityResultLauncher<String> pickLogo =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::handleLogoUri);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Setup Wizard");

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.WHITE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 36, 40, 48);

        // Branded welcome header
        ivLogo = new ImageView(this);
        ivLogo.setImageResource(R.drawable.fonda_logo);
        LinearLayout.LayoutParams lpLogo = new LinearLayout.LayoutParams(120, 120);
        lpLogo.gravity = Gravity.CENTER_HORIZONTAL;
        lpLogo.bottomMargin = 16;
        root.addView(ivLogo, lpLogo);

        TextView welcome = new TextView(this);
        welcome.setText(R.string.welcome_title);
        welcome.setTextSize(22f);
        welcome.setTypeface(null, Typeface.BOLD);
        welcome.setTextColor(getColor(R.color.fonda_black));
        welcome.setGravity(Gravity.CENTER);
        root.addView(welcome);

        TextView sub = new TextView(this);
        sub.setText(R.string.welcome_subtitle);
        sub.setTextSize(13f);
        sub.setTextColor(getColor(R.color.text_secondary));
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, 8, 0, 20);
        root.addView(sub);

        Button btnLogo = new Button(this);
        btnLogo.setText("Pick Shop Logo (Optional)");
        btnLogo.setAllCaps(false);
        btnLogo.setBackgroundColor(getColor(R.color.surface_muted));
        btnLogo.setTextColor(getColor(R.color.fonda_black));
        btnLogo.setOnClickListener(v -> pickLogo.launch("image/*"));
        root.addView(btnLogo);

        etName = addField(root, "Business / Shop Name *", "");
        etPhone = addField(root, "Contact Number *", "");
        etAddress = addField(root, "Address (Optional)", "");
        etWebsite = addField(root, "Website URL (Optional)", "");
        etCurrency = addField(root, "Currency Code", "LKR");
        etTimezone = addField(root, "Timezone", "Asia/Colombo");

        // PIN fields using mandatory custom numeric keypad
        addLabel(root, "Create App PIN (4–6 digits) *");
        tvPin = addKeypadField(root, "Tap to set PIN", () ->
                NumericKeypadDialog.showPin(this, "Create PIN (4–6 digits)", val -> {
                    pinValue = val;
                    tvPin.setText(mask(val));
                }));

        addLabel(root, "Confirm App PIN *");
        tvPinConfirm = addKeypadField(root, "Tap to confirm PIN", () ->
                NumericKeypadDialog.showPin(this, "Confirm PIN", val -> {
                    pinConfirmValue = val;
                    tvPinConfirm.setText(mask(val));
                }));

        addLabel(root, "Opening Cash Drawer Balance (Optional)");
        tvOpenCash = addKeypadField(root, "0.00", () ->
                NumericKeypadDialog.showDecimal(this, "Opening Cash Balance", openCashStr, val -> {
                    openCashStr = val.isEmpty() ? "0.00" : val;
                    tvOpenCash.setText(openCashStr);
                }));

        addLabel(root, "Opening Bank Balance (Optional)");
        tvOpenBank = addKeypadField(root, "0.00", () ->
                NumericKeypadDialog.showDecimal(this, "Opening Bank Balance", openBankStr, val -> {
                    openBankStr = val.isEmpty() ? "0.00" : val;
                    tvOpenBank.setText(openBankStr);
                }));

        Button btnPreview = new Button(this);
        btnPreview.setText("Preview Receipt Header");
        btnPreview.setAllCaps(false);
        btnPreview.setBackgroundColor(getColor(R.color.fonda_black));
        btnPreview.setTextColor(Color.WHITE);
        btnPreview.setOnClickListener(v -> updatePreview());
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pvLp.topMargin = 16;
        root.addView(btnPreview, pvLp);

        tvPreview = new TextView(this);
        tvPreview.setTypeface(Typeface.MONOSPACE);
        tvPreview.setTextSize(11f);
        tvPreview.setBackgroundResource(R.drawable.bg_input);
        tvPreview.setPadding(20, 20, 20, 20);
        tvPreview.setTextColor(Color.BLACK);
        LinearLayout.LayoutParams preLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        preLp.topMargin = 10;
        root.addView(tvPreview, preLp);

        Button btnFinish = new Button(this);
        btnFinish.setText("Complete Setup & Start POS");
        btnFinish.setTextSize(16f);
        btnFinish.setTypeface(null, Typeface.BOLD);
        btnFinish.setAllCaps(false);
        btnFinish.setBackgroundColor(getColor(R.color.fonda_yellow));
        btnFinish.setTextColor(getColor(R.color.fonda_black));
        btnFinish.setOnClickListener(v -> saveSetup());
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 132);
        fLp.topMargin = 24;
        root.addView(btnFinish, fLp);

        scroll.addView(root);
        setContentView(scroll);
        updatePreview();
    }

    private void handleLogoUri(Uri uri) {
        if (uri == null) return;
        try {
            File dir = new File(getFilesDir(), "brand");
            if (!dir.exists()) dir.mkdirs();
            File dest = new File(dir, "shop_logo.png");
            try (InputStream is = getContentResolver().openInputStream(uri);
                 FileOutputStream fos = new FileOutputStream(dest)) {
                if (is == null) return;
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
            }
            logoPath = dest.getAbsolutePath();
            ivLogo.setImageURI(Uri.fromFile(dest));
            Toast.makeText(this, "Logo saved locally.", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to save logo: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void updatePreview() {
        BusinessProfile p = new BusinessProfile();
        p.businessName = etName.getText().toString().trim();
        p.phone = etPhone.getText().toString().trim();
        p.address = etAddress.getText().toString().trim();
        p.website = etWebsite.getText().toString().trim();
        p.currency = etCurrency.getText().toString().trim().isEmpty() ? "LKR" : etCurrency.getText().toString().trim();
        p.timezone = etTimezone.getText().toString().trim().isEmpty() ? "Asia/Colombo" : etTimezone.getText().toString().trim();
        tvPreview.setText(ReceiptFormatter.buildPreviewFromProfile(p, 58));
    }

    private void saveSetup() {
        String name = etName.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();
        String address = etAddress.getText().toString().trim();
        String website = etWebsite.getText().toString().trim();
        String currency = etCurrency.getText().toString().trim().isEmpty() ? "LKR" : etCurrency.getText().toString().trim().toUpperCase();
        String timezone = etTimezone.getText().toString().trim().isEmpty() ? "Asia/Colombo" : etTimezone.getText().toString().trim();

        if (name.isEmpty()) { Toast.makeText(this, "Business name is required.", Toast.LENGTH_SHORT).show(); return; }
        if (phone.isEmpty()) { Toast.makeText(this, "Contact number is required.", Toast.LENGTH_SHORT).show(); return; }
        if (pinValue.length() < 4 || pinValue.length() > 6) {
            Toast.makeText(this, "PIN must be 4–6 digits.", Toast.LENGTH_SHORT).show(); return;
        }
        if (!pinValue.equals(pinConfirmValue)) {
            Toast.makeText(this, "PINs do not match.", Toast.LENGTH_SHORT).show(); return;
        }

        long openCash = MoneyUtils.parseMoney(openCashStr);
        long openBank = MoneyUtils.parseMoney(openBankStr);
        long now = System.currentTimeMillis();
        String today = DateUtils.todayDate(timezone);
        PinSecurity.HashResult hr = PinSecurity.hashPin(pinValue);

        DatabaseHelper helper = FondaApp.get().getDb();
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues bp = new ContentValues();
            bp.put("id", 1);
            bp.put("business_name", name);
            bp.put("logo_path", logoPath);
            bp.put("phone", phone);
            bp.put("address", address);
            bp.put("website", website);
            bp.put("currency", currency);
            bp.put("timezone", timezone);
            bp.put("receipt_footer", "Thank you. Please visit again.");
            bp.put("profile_version", 1);
            bp.put("updated_at", now);
            db.insertWithOnConflict("business_profile", null, bp, SQLiteDatabase.CONFLICT_REPLACE);

            ContentValues u = new ContentValues();
            u.put("username", "owner");
            u.put("display_name", "Owner");
            u.put("role", "OWNER");
            u.put("pin_hash", hr.hashBase64);
            u.put("pin_salt", hr.saltBase64);
            u.put("pin_iterations", hr.iterations);
            u.put("discount_limit_bps", 10000);
            u.put("active", 1);
            u.put("created_at", now);
            long ownerId = db.insertOrThrow("users", null, u);

            // Update currency on default cash/bank accounts
            db.execSQL("UPDATE cash_bank_accounts SET currency = ?", new Object[]{currency});

            AccountingService acc = new AccountingService(helper);
            if (openCash > 0) {
                db.execSQL("UPDATE cash_bank_accounts SET opening_balance_cents = ? WHERE account_code = '1010'",
                        new Object[]{openCash});
                List<AccountingService.JournalLineInput> lines = new ArrayList<>();
                lines.add(new AccountingService.JournalLineInput("1010", openCash, 0, "Opening Cash"));
                lines.add(new AccountingService.JournalLineInput("3010", 0, openCash, "Owner Capital Opening Cash"));
                acc.postJournalTx(db, today, "OPENING", null, "Opening Cash Balance", "OPEN-CASH", true, ownerId, lines);
            }
            if (openBank > 0) {
                db.execSQL("UPDATE cash_bank_accounts SET opening_balance_cents = ? WHERE account_code = '1020'",
                        new Object[]{openBank});
                List<AccountingService.JournalLineInput> lines = new ArrayList<>();
                lines.add(new AccountingService.JournalLineInput("1020", openBank, 0, "Opening Bank"));
                lines.add(new AccountingService.JournalLineInput("3010", 0, openBank, "Owner Capital Opening Bank"));
                acc.postJournalTx(db, today, "OPENING", null, "Opening Bank Balance", "OPEN-BANK", true, ownerId, lines);
            }

            ContentValues set = new ContentValues();
            set.put("key", "setup_completed");
            set.put("value", "1");
            set.put("updated_at", now);
            db.insertWithOnConflict("app_settings", null, set, SQLiteDatabase.CONFLICT_REPLACE);

            helper.logAudit(db, ownerId, "Owner", "SETUP_COMPLETE", "business_profile", "1", null, name, "Initial setup");
            db.setTransactionSuccessful();

            FondaApp.get().getSession().unlock(ownerId, "Owner", "OWNER");
            startActivity(new Intent(this, MainActivity.class));
            finish();
        } catch (Exception e) {
            Toast.makeText(this, "Setup failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        } finally {
            db.endTransaction();
        }
    }

    private void addLabel(LinearLayout root, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(getColor(R.color.fonda_black));
        tv.setPadding(0, 14, 0, 4);
        root.addView(tv);
    }

    private EditText addField(LinearLayout root, String label, String def) {
        addLabel(root, label);
        EditText et = new EditText(this);
        et.setText(def);
        et.setBackgroundResource(R.drawable.bg_input);
        et.setPadding(24, 20, 24, 20);
        et.setTextColor(Color.BLACK);
        root.addView(et);
        return et;
    }

    private TextView addKeypadField(LinearLayout root, String placeholder, Runnable onTap) {
        TextView tv = new TextView(this);
        tv.setText(placeholder);
        tv.setTextSize(16f);
        tv.setTextColor(Color.BLACK);
        tv.setBackgroundResource(R.drawable.bg_input);
        tv.setPadding(24, 22, 24, 22);
        tv.setOnClickListener(v -> onTap.run());
        root.addView(tv);
        return tv;
    }

    private String mask(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) sb.append("● ");
        return sb.length() == 0 ? "Tap to set PIN" : sb.toString().trim();
    }
}
