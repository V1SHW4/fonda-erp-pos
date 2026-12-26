package com.fonda.erp.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.model.CartItem;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import java.util.ArrayList;
import java.util.List;

/**
 * Main host activity with BottomNavigationView (POS, Inventory, Purchases, Accounts, More).
 * Preserves in-progress POS cart across tab switches and enforces auto-lock timeout.
 */
public class MainActivity extends AppCompatActivity {
    // Active cart persists during normal navigation (SRS §7)
    public static final List<CartItem> activeCart = new ArrayList<>();
    public static long activeBillDiscountCents = 0L;
    public static Long activeCustomerId = null;
    public static String activeCustomerName = "Walk-in Customer";

    private BottomNavigationView bottomNav;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(getColor(R.color.white));

        FrameLayout container = new FrameLayout(this);
        int containerId = android.view.View.generateViewId();
        container.setId(containerId);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(container, cLp);

        bottomNav = new BottomNavigationView(this);
        bottomNav.inflateMenu(R.menu.bottom_nav_menu);
        bottomNav.setBackgroundColor(getColor(R.color.white));
        bottomNav.setItemIconTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.fonda_black)));
        bottomNav.setItemTextColor(android.content.res.ColorStateList.valueOf(getColor(R.color.fonda_black)));
        bottomNav.setLabelVisibilityMode(BottomNavigationView.LABEL_VISIBILITY_LABELED);
        root.addView(bottomNav, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, 0, bars.right, bars.bottom);
            return insets;
        });

        bottomNav.setOnItemSelectedListener(item -> {
            Fragment f = null;
            int id = item.getItemId();
            if (id == R.id.nav_pos) {
                f = new PosFragment();
                setTitle("POS Checkout");
            } else if (id == R.id.nav_inventory) {
                f = new InventoryFragment();
                setTitle("Inventory");
            } else if (id == R.id.nav_purchases) {
                f = new PurchasesFragment();
                setTitle("Purchases");
            } else if (id == R.id.nav_accounts) {
                f = new AccountsFragment();
                setTitle("Accounts & Finance");
            } else if (id == R.id.nav_more) {
                f = new MoreFragment();
                setTitle("Fonda ERP Solutions");
            }
            if (f != null) {
                getSupportFragmentManager().beginTransaction().replace(containerId, f).commit();
                return true;
            }
            return false;
        });

        bottomNav.setSelectedItemId(R.id.nav_pos);
    }

    @Override
    protected void onResume() {
        super.onResume();
        int timeoutMin = 5;
        try {
            timeoutMin = Integer.parseInt(FondaApp.get().getDb().getSetting("lock_timeout_min", "5"));
        } catch (Exception ignored) {}
        if (!FondaApp.get().getSession().isUnlocked() || FondaApp.get().getSession().isTimedOut(timeoutMin)) {
            FondaApp.get().getSession().lock();
            startActivity(new Intent(this, PinLockActivity.class));
            finish();
            return;
        }
        FondaApp.get().getSession().touch();
        com.fonda.erp.util.MonthlyLicenseGate.enforceIfLocked(this);
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        FondaApp.get().getSession().touch();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, "Lock").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == 1) {
            FondaApp.get().getSession().lock();
            startActivity(new Intent(this, PinLockActivity.class));
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    public void switchToPos() {
        if (bottomNav != null) bottomNav.setSelectedItemId(R.id.nav_pos);
    }
}
