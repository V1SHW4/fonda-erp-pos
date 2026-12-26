package com.fonda.erp.util;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.data.DatabaseHelper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Offline monthly subscription lock.
 * Starting on the 7th of each month, prompts for that month's 8-character Auth PIN
 * until unlocked for the current YYYY-MM period.
 */
public final class MonthlyLicenseGate {
    private static final String KEY_UNLOCKED_YM = "monthly_unlocked_ym";
    private static AlertDialog activeDialog = null;

    // SHA-256 hashes for Jan (index 0) .. Dec (index 11)
    private static final String[] MONTH_PIN_HASHES = {
            "234109c8a585fbadb7df8cb759488e023d49f9e04c9ef3030f4b56ede3e8d8d2", // 01 Jan
            "3a7fab82b1d08bdbc19b1473d88c6f3b1e7ae3864cc9c349f40a47695f7facaf", // 02 Feb
            "57c921f4d89805571b1319131e9db712d3d1fdf432d7f0cb490cdc42a564b1bf", // 03 Mar
            "9cd35bf692056d739dbb3f40a9965ee78fe486aeb857e8b174037ec4683926a9", // 04 Apr
            "d6a19ebf0e98d343fe66f19c19460e8da184fae9d3eb68f3a9eb40ce0186d4bd", // 05 May
            "c332976aa3c57ca6642585ca2a9ed438fa47ffe9c48df86a3c238c5de60014ff", // 06 Jun
            "f50a87a446457455160e907af1c3613d54cc299aaf78e91019adc7242cf707ea", // 07 Jul
            "bfa573e82962b38a7369753feb9deb4ff07d7d8ae5c30bccb089e4edcc0ba813", // 08 Aug
            "fa44072785acf4dc9879a4337843d3140ac0ca216e92d9b30ad5704552f3647a", // 09 Sep
            "8abb456c48f2edc6581345878ae7637a2965caa9c4d811cd883ea5d744f10433", // 10 Oct
            "92ab31bb90a39ee7d2ddc7464f1fd31485b62e1db3c98e4a819ea2973574eb59", // 11 Nov
            "2cde80ac932acd231f8049ccbf3ea64e859054a9609c9bc8bcaa08574054577c"  // 12 Dec
    };

    private static final String[] MONTH_NAMES = {
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
    };

    private MonthlyLicenseGate() {}

    public static void enforceIfLocked(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        DatabaseHelper db = FondaApp.get().getDb();
        String tz = db.getTimezone();
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone(tz == null || tz.isEmpty() ? "Asia/Colombo" : tz));
        int day = cal.get(Calendar.DAY_OF_MONTH);
        int year = cal.get(Calendar.YEAR);
        int monthIdx = cal.get(Calendar.MONTH); // 0..11

        if (day < 7) return;

        String currentYm = String.format(Locale.US, "%04d-%02d", year, monthIdx + 1);
        String unlockedYm = db.getSetting(KEY_UNLOCKED_YM, "");
        if (currentYm.equals(unlockedYm)) return;

        if (activeDialog != null && activeDialog.isShowing()) return;

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 32, 40, 24);
        root.setBackgroundColor(Color.WHITE);

        TextView msg = new TextView(activity);
        msg.setText("Monthly subscription verification is required for " + MONTH_NAMES[monthIdx] + " " + year +
                ".\nEnter your 8-character Auth PIN to continue.");
        msg.setTextSize(14f);
        msg.setTextColor(Color.BLACK);
        msg.setPadding(0, 0, 0, 16);
        root.addView(msg);

        EditText etPin = new EditText(activity);
        etPin.setHint("8-character Auth PIN");
        etPin.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        etPin.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8), new InputFilter.AllCaps()});
        etPin.setBackgroundResource(R.drawable.bg_input);
        etPin.setPadding(24, 20, 24, 20);
        etPin.setTextColor(Color.BLACK);
        root.addView(etPin);

        Button btnUnlock = new Button(activity);
        btnUnlock.setText("Unlock " + MONTH_NAMES[monthIdx]);
        btnUnlock.setAllCaps(false);
        btnUnlock.setTypeface(null, Typeface.BOLD);
        btnUnlock.setBackgroundColor(activity.getColor(R.color.fonda_yellow));
        btnUnlock.setTextColor(activity.getColor(R.color.fonda_black));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 120);
        lp.topMargin = 20;
        root.addView(btnUnlock, lp);

        TextView footer = new TextView(activity);
        footer.setText("Contact Fonda ERP Solutions: 077 079 6435");
        footer.setTextSize(12f);
        footer.setTextColor(Color.GRAY);
        footer.setPadding(0, 16, 0, 0);
        root.addView(footer);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Monthly Auth PIN Required")
                .setView(root)
                .setCancelable(false)
                .create();

        btnUnlock.setOnClickListener(v -> {
            String entered = etPin.getText().toString().trim().toUpperCase(Locale.US);
            if (verifyMonthPin(monthIdx, entered)) {
                db.setSetting(KEY_UNLOCKED_YM, currentYm);
                dialog.dismiss();
                activeDialog = null;
                Toast.makeText(activity, MONTH_NAMES[monthIdx] + " unlocked.", Toast.LENGTH_SHORT).show();
            } else {
                etPin.setError("Invalid Auth PIN for " + MONTH_NAMES[monthIdx]);
                Toast.makeText(activity, "Invalid Auth PIN.", Toast.LENGTH_SHORT).show();
            }
        });

        activeDialog = dialog;
        dialog.show();
    }

    private static boolean verifyMonthPin(int monthIdx, String pin) {
        if (pin == null || pin.length() != 8 || monthIdx < 0 || monthIdx > 11) return false;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(pin.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format(Locale.US, "%02x", b));
            return MONTH_PIN_HASHES[monthIdx].equals(hex.toString());
        } catch (Exception e) {
            return false;
        }
    }
}
