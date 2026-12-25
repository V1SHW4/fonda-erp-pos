package com.fonda.erp.widget;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.widget.Toast;
import com.fonda.erp.FondaApp;
import com.fonda.erp.util.PinSecurity;

/**
 * Reusable PIN re-authentication prompt for sensitive actions (SRS §3 & §6.1).
 */
public final class PinAuthDialog {
    public interface OnAuthorized {
        void onSuccess(long userId, String userName);
    }

    private PinAuthDialog() {}

    public static void request(Context ctx, String actionTitle, OnAuthorized callback) {
        NumericKeypadDialog.showPin(ctx, "PIN Required: " + actionTitle, enteredPin -> {
            if (enteredPin.length() < 4) {
                Toast.makeText(ctx, "Enter a valid PIN.", Toast.LENGTH_SHORT).show();
                return;
            }
            SQLiteDatabase db = FondaApp.get().getDb().getReadableDatabase();
            try (Cursor c = db.rawQuery(
                    "SELECT id, display_name, role, pin_hash, pin_salt, pin_iterations FROM users WHERE active = 1",
                    null)) {
                while (c.moveToNext()) {
                    if (PinSecurity.verifyPin(enteredPin, c.getString(3), c.getString(4), c.getInt(5))) {
                        String role = c.getString(2);
                        if ("OWNER".equals(role) || "MANAGER".equals(role)) {
                            callback.onSuccess(c.getLong(0), c.getString(1));
                            return;
                        }
                    }
                }
            }
            Toast.makeText(ctx, "Invalid or unauthorized PIN.", Toast.LENGTH_SHORT).show();
        });
    }
}
