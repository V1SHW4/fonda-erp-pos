package com.fonda.erp.ui;

import android.content.Intent;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import com.fonda.erp.FondaApp;

public class SplashActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean setupDone = FondaApp.get().getDb().isSetupCompleted();
        Intent next = setupDone
                ? new Intent(this, PinLockActivity.class)
                : new Intent(this, SetupWizardActivity.class);
        startActivity(next);
        finish();
    }
}
