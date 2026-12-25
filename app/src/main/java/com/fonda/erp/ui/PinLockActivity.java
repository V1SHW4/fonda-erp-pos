package com.fonda.erp.ui;

import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.util.PinSecurity;

/**
 * Full-screen PIN lock using the mandatory built-in numeric keypad (no Android soft keyboard).
 * Supports retry throttling with progressive backoff delays.
 */
public class PinLockActivity extends AppCompatActivity {
    private final StringBuilder pinBuffer = new StringBuilder();
    private TextView tvPinDots, tvError, tvShop;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(Color.WHITE);
        root.setPadding(48, 64, 48, 36);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.fonda_logo);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(160, 160);
        logoLp.bottomMargin = 20;
        root.addView(logo, logoLp);

        tvShop = new TextView(this);
        tvShop.setText(loadShopName());
        tvShop.setTextSize(22f);
        tvShop.setTypeface(null, Typeface.BOLD);
        tvShop.setTextColor(getColor(R.color.fonda_black));
        root.addView(tvShop);

        TextView tvSub = new TextView(this);
        tvSub.setText("Enter PIN to unlock POS");
        tvSub.setTextSize(14f);
        tvSub.setTextColor(getColor(R.color.text_secondary));
        tvSub.setPadding(0, 6, 0, 28);
        root.addView(tvSub);

        tvPinDots = new TextView(this);
        tvPinDots.setText("○ ○ ○ ○");
        tvPinDots.setTextSize(32f);
        tvPinDots.setTextColor(getColor(R.color.fonda_black));
        tvPinDots.setGravity(Gravity.CENTER);
        tvPinDots.setPadding(24, 20, 24, 20);
        tvPinDots.setBackgroundResource(R.drawable.bg_input);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dotLp.bottomMargin = 12;
        root.addView(tvPinDots, dotLp);

        tvError = new TextView(this);
        tvError.setText("");
        tvError.setTextSize(13f);
        tvError.setTextColor(getColor(R.color.status_danger));
        tvError.setGravity(Gravity.CENTER);
        tvError.setMinHeight(48);
        root.addView(tvError);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        grid.setRowCount(4);
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "C", "0", "⌫"};
        for (String k : keys) {
            Button b = new Button(this);
            b.setText(k);
            b.setTextSize(24f);
            b.setTypeface(null, Typeface.BOLD);
            b.setAllCaps(false);
            b.setTextColor(getColor(R.color.fonda_black));
            b.setBackgroundResource(R.drawable.bg_input);
            b.setOnClickListener(v -> onKey(k));
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.height = 150;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            glp.setMargins(10, 10, 10, 10);
            grid.addView(b, glp);
        }
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gLp.topMargin = 12;
        root.addView(grid, gLp);

        Button btnUnlock = new Button(this);
        btnUnlock.setText("Unlock");
        btnUnlock.setTextSize(18f);
        btnUnlock.setTypeface(null, Typeface.BOLD);
        btnUnlock.setAllCaps(false);
        btnUnlock.setBackgroundColor(getColor(R.color.fonda_yellow));
        btnUnlock.setTextColor(getColor(R.color.fonda_black));
        btnUnlock.setOnClickListener(v -> attemptUnlock());
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 136);
        uLp.topMargin = 20;
        root.addView(btnUnlock, uLp);

        TextView footer = new TextView(this);
        footer.setText("Fonda ERP Solutions • 077 079 6435");
        footer.setTextSize(12f);
        footer.setTextColor(getColor(R.color.text_hint));
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, 24, 0, 0);
        root.addView(footer);

        setContentView(root);
    }

    private void onKey(String k) {
        if ("C".equals(k)) {
            pinBuffer.setLength(0);
        } else if ("⌫".equals(k)) {
            if (pinBuffer.length() > 0) pinBuffer.deleteCharAt(pinBuffer.length() - 1);
        } else if (pinBuffer.length() < 6) {
            pinBuffer.append(k);
        }
        updateDots();
    }

    private void updateDots() {
        int len = pinBuffer.length();
        if (len == 0) {
            tvPinDots.setText("○ ○ ○ ○");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) sb.append("● ");
        tvPinDots.setText(sb.toString().trim());
    }

    private void attemptUnlock() {
        long waitMs = FondaApp.get().getSession().getRemainingLockoutMs();
        if (waitMs > 0) {
            long sec = (waitMs / 1000) + 1;
            tvError.setText("Too many attempts. Wait " + sec + "s.");
            return;
        }
        String pin = pinBuffer.toString();
        if (pin.length() < 4) {
            tvError.setText("PIN must be 4–6 digits.");
            return;
        }
        SQLiteDatabase db = FondaApp.get().getDb().getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT id, display_name, role, pin_hash, pin_salt, pin_iterations FROM users WHERE active = 1",
                null)) {
            while (c.moveToNext()) {
                if (PinSecurity.verifyPin(pin, c.getString(3), c.getString(4), c.getInt(5))) {
                    FondaApp.get().getSession().unlock(c.getLong(0), c.getString(1), c.getString(2));
                    startActivity(new Intent(this, MainActivity.class));
                    finish();
                    return;
                }
            }
        }
        int attempts = FondaApp.get().getSession().recordFailedPin();
        long delay = PinSecurity.getLockoutDelayMs(attempts);
        pinBuffer.setLength(0);
        updateDots();
        if (delay > 0) {
            tvError.setText("Incorrect PIN (" + attempts + "). Wait " + (delay / 1000) + "s.");
        } else {
            tvError.setText("Incorrect PIN. Try again.");
        }
        Toast.makeText(this, "Invalid PIN", Toast.LENGTH_SHORT).show();
    }

    private String loadShopName() {
        SQLiteDatabase db = FondaApp.get().getDb().getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT business_name FROM business_profile WHERE id = 1", null)) {
            if (c.moveToFirst()) return c.getString(0);
        }
        return "Fonda ERP Solutions";
    }
}
