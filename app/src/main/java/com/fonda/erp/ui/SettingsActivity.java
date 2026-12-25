package com.fonda.erp.ui;

import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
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
import com.fonda.erp.service.PosService;
import com.fonda.erp.util.BackupManager;
import com.fonda.erp.util.PinSecurity;
import com.fonda.erp.widget.NumericKeypadDialog;
import com.fonda.erp.widget.PinAuthDialog;

/** Settings: Business profile edit (PIN-protected), policies, PIN change, consistent ZIP backup & restore. */
public class SettingsActivity extends AppCompatActivity {
    private DatabaseHelper dbHelper;
    private TextView tvLastBackup;

    private final ActivityResultLauncher<String> createBackupLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/zip"), this::doBackup);

    private final ActivityResultLauncher<String[]> restoreBackupLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::doRestore);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Settings & Backup");
        dbHelper = FondaApp.get().getDb();
        BusinessProfile p = new PosService(dbHelper).loadProfile();

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 24, 32, 32);

        root.addView(section("Business Profile (Historical invoices keep snapshot)"));
        EditText etName = field(root, "Shop Name", p.businessName);
        EditText etPhone = field(root, "Phone", p.phone);
        EditText etAddr = field(root, "Address", p.address);
        EditText etWeb = field(root, "Website", p.website);
        EditText etFooter = field(root, "Custom Receipt Footer", p.receiptFooter);
        CheckBox cbTax = new CheckBox(this);
        cbTax.setText("Enable Tax (VAT/SSCL)");
        cbTax.setChecked(p.taxEnabled);
        root.addView(cbTax);
        EditText etTaxRate = field(root, "Tax Rate (%) e.g. 18", String.valueOf(p.taxRateBps / 100.0));

        CheckBox cbNeg = new CheckBox(this);
        cbNeg.setText("Allow negative stock sales");
        cbNeg.setChecked("1".equals(dbHelper.getSetting("allow_negative_stock", "0")));
        root.addView(cbNeg);

        Button btnSave = btn("Save Profile & Policies", getColor(R.color.fonda_yellow), getColor(R.color.fonda_black));
        btnSave.setOnClickListener(v -> PinAuthDialog.request(this, "Update Profile", (uid, uname) -> {
            SQLiteDatabase db = dbHelper.getWritableDatabase();
            ContentValues cv = new ContentValues();
            cv.put("business_name", etName.getText().toString().trim());
            cv.put("phone", etPhone.getText().toString().trim());
            cv.put("address", etAddr.getText().toString().trim());
            cv.put("website", etWeb.getText().toString().trim());
            cv.put("receipt_footer", etFooter.getText().toString().trim());
            cv.put("tax_enabled", cbTax.isChecked() ? 1 : 0);
            try {
                double pct = Double.parseDouble(etTaxRate.getText().toString().trim());
                cv.put("tax_rate_bps", (int) Math.round(pct * 100));
            } catch (Exception ignored) {}
            cv.put("profile_version", p.profileVersion + 1);
            cv.put("updated_at", System.currentTimeMillis());
            db.update("business_profile", cv, "id = 1", null);
            dbHelper.setSetting("allow_negative_stock", cbNeg.isChecked() ? "1" : "0");
            dbHelper.logAudit(db, uid, uname, "PROFILE_UPDATE", "business_profile", "1",
                    p.businessName, etName.getText().toString().trim(), "Settings updated");
            Toast.makeText(this, "Profile updated.", Toast.LENGTH_SHORT).show();
        }));
        root.addView(btnSave);

        root.addView(section("Security"));
        Button btnPin = btn("Change App PIN", getColor(R.color.fonda_black), Color.WHITE);
        btnPin.setOnClickListener(v -> changePinFlow());
        root.addView(btnPin);

        root.addView(section("Offline Backup & Restore (SQLite + Logo ZIP)"));
        tvLastBackup = new TextView(this);
        tvLastBackup.setText("Last backup: " + dbHelper.getSetting("last_backup_date", "Never"));
        tvLastBackup.setPadding(0, 6, 0, 12);
        tvLastBackup.setTextColor(getColor(R.color.text_secondary));
        root.addView(tvLastBackup);

        Button btnBackup = btn("Create Local Backup (.zip)", getColor(R.color.fonda_yellow), getColor(R.color.fonda_black));
        btnBackup.setOnClickListener(v -> createBackupLauncher.launch("fonda_erp_backup.zip"));
        root.addView(btnBackup);

        Button btnRestore = btn("Restore from Backup (Replaces Data)", getColor(R.color.status_danger_bg), getColor(R.color.status_danger));
        btnRestore.setOnClickListener(v -> PinAuthDialog.request(this, "Restore Backup", (uid, uname) ->
                new AlertDialog.Builder(this)
                        .setTitle("Confirm Restore")
                        .setMessage("Restoring will REPLACE all current local SQLite data. Continue?")
                        .setPositiveButton("Select Backup", (d, w) ->
                                restoreBackupLauncher.launch(new String[]{"application/zip", "*/*"}))
                        .setNegativeButton("Cancel", null).show()));
        root.addView(btnRestore);

        sv.addView(root);
        setContentView(sv);
    }

    private void changePinFlow() {
        PinAuthDialog.request(this, "Verify Current PIN", (uid, uname) ->
                NumericKeypadDialog.showPin(this, "Enter New PIN (4–6 digits)", newPin -> {
                    if (newPin.length() < 4 || newPin.length() > 6) {
                        Toast.makeText(this, "PIN must be 4–6 digits.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    NumericKeypadDialog.showPin(this, "Confirm New PIN", confirmPin -> {
                        if (!newPin.equals(confirmPin)) {
                            Toast.makeText(this, "PINs do not match.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        PinSecurity.HashResult hr = PinSecurity.hashPin(newPin);
                        SQLiteDatabase db = dbHelper.getWritableDatabase();
                        ContentValues cv = new ContentValues();
                        cv.put("pin_hash", hr.hashBase64);
                        cv.put("pin_salt", hr.saltBase64);
                        cv.put("pin_iterations", hr.iterations);
                        db.update("users", cv, "id = ?", new String[]{String.valueOf(uid)});
                        // Never log the PIN value!
                        dbHelper.logAudit(db, uid, uname, "PIN_CHANGE", "users", String.valueOf(uid),
                                "redacted", "redacted", "User changed PIN");
                        Toast.makeText(this, "PIN changed successfully.", Toast.LENGTH_SHORT).show();
                    });
                }));
    }

    private void doBackup(Uri uri) {
        if (uri == null) return;
        try {
            BackupManager.createBackupToUri(this, dbHelper, uri);
            tvLastBackup.setText("Last backup: " + dbHelper.getSetting("last_backup_date", "Never"));
            Toast.makeText(this, "Backup saved successfully.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Backup failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void doRestore(Uri uri) {
        if (uri == null) return;
        try {
            BackupManager.restoreBackupFromUri(this, uri);
            Toast.makeText(this, "Restore complete. Restarting app...", Toast.LENGTH_LONG).show();
            Intent i = new Intent(this, SplashActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
            finish();
        } catch (Exception e) {
            Toast.makeText(this, "Restore failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private TextView section(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(getColor(R.color.fonda_black));
        tv.setPadding(0, 20, 0, 6);
        return tv;
    }

    private EditText field(LinearLayout root, String hint, String val) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(val);
        et.setBackgroundResource(R.drawable.bg_input);
        et.setPadding(18, 16, 18, 16);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 8;
        root.addView(et, lp);
        return et;
    }

    private Button btn(String text, int bg, int fg) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTypeface(null, Typeface.BOLD);
        b.setBackgroundColor(bg);
        b.setTextColor(fg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 118);
        lp.topMargin = 10;
        b.setLayoutParams(lp);
        return b;
    }
}
