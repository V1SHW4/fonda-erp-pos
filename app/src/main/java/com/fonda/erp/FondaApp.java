package com.fonda.erp;

import android.app.Application;
import androidx.appcompat.app.AppCompatDelegate;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.util.SessionManager;

public class FondaApp extends Application {
    private static FondaApp instance;
    private DatabaseHelper dbHelper;
    private SessionManager sessionManager;

    @Override
    public void onCreate() {
        super.onCreate();
        // Force light theme only per SRS §5 (no dark mode toggle)
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
        instance = this;
        dbHelper = DatabaseHelper.getInstance(this);
        sessionManager = new SessionManager(this);
    }

    public static FondaApp get() {
        return instance;
    }

    public DatabaseHelper getDb() {
        return dbHelper;
    }

    public SessionManager getSession() {
        return sessionManager;
    }
}
