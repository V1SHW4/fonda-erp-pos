package com.fonda.erp.util;

import android.content.Context;
import android.content.SharedPreferences;

public class SessionManager {
    private static final String PREFS = "fonda_session_prefs";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_USER_NAME = "user_name";
    private static final String KEY_USER_ROLE = "user_role";
    private static final String KEY_LAST_ACTIVE = "last_active_ms";
    private static final String KEY_FAILED_ATTEMPTS = "failed_attempts";
    private static final String KEY_LOCKOUT_UNTIL = "lockout_until_ms";

    private final SharedPreferences prefs;
    private boolean unlocked = false;

    public SessionManager(Context ctx) {
        this.prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean isUnlocked() {
        return unlocked;
    }

    public void unlock(long userId, String userName, String role) {
        unlocked = true;
        prefs.edit()
                .putLong(KEY_USER_ID, userId)
                .putString(KEY_USER_NAME, userName)
                .putString(KEY_USER_ROLE, role)
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
                .putLong(KEY_LAST_ACTIVE, System.currentTimeMillis())
                .apply();
    }

    public void lock() {
        unlocked = false;
    }

    public void touch() {
        prefs.edit().putLong(KEY_LAST_ACTIVE, System.currentTimeMillis()).apply();
    }

    public boolean isTimedOut(int timeoutMinutes) {
        if (timeoutMinutes <= 0) return false;
        long last = prefs.getLong(KEY_LAST_ACTIVE, 0L);
        if (last == 0L) return true;
        return (System.currentTimeMillis() - last) > (timeoutMinutes * 60_000L);
    }

    public long getUserId() { return prefs.getLong(KEY_USER_ID, 1L); }
    public String getUserName() { return prefs.getString(KEY_USER_NAME, "Owner"); }
    public String getUserRole() { return prefs.getString(KEY_USER_ROLE, "OWNER"); }

    public int recordFailedPin() {
        int attempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1;
        long delay = PinSecurity.getLockoutDelayMs(attempts);
        prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, attempts)
                .putLong(KEY_LOCKOUT_UNTIL, delay > 0 ? System.currentTimeMillis() + delay : 0L)
                .apply();
        return attempts;
    }

    public long getRemainingLockoutMs() {
        long until = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L);
        long rem = until - System.currentTimeMillis();
        return Math.max(0L, rem);
    }

    public int getFailedAttempts() {
        return prefs.getInt(KEY_FAILED_ATTEMPTS, 0);
    }

    public boolean hasPermission(String permission) {
        String role = getUserRole();
        if ("OWNER".equals(role)) return true;
        switch (role) {
            case "MANAGER":
                return !"PERIOD_REOPEN".equals(permission) && !"BACKUP_RESTORE".equals(permission);
            case "CASHIER":
                return "POS_SALE".equals(permission) || "HELD_BILL".equals(permission) || "REPRINT".equals(permission);
            case "ACCOUNTANT":
                return permission.startsWith("ACC_") || permission.startsWith("REPORT_");
            default:
                return permission.startsWith("VIEW_") || permission.startsWith("REPORT_");
        }
    }
}
