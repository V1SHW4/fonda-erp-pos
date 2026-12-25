package com.fonda.erp.ui;

import android.database.Cursor;
import android.graphics.Color;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.util.DateUtils;

public class AuditLogActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Audit Trail Log");
        DatabaseHelper dbHelper = FondaApp.get().getDb();
        String tz = dbHelper.getTimezone();

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(24, 20, 24, 24);

        try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                "SELECT action, user_name, entity, entity_id, after_summary, reason, created_at " +
                        "FROM audit_logs ORDER BY id DESC LIMIT 150", null)) {
            while (c.moveToNext()) {
                TextView tv = new TextView(this);
                tv.setText(c.getString(0) + " • " + c.getString(1) + "\n" +
                        c.getString(2) + "#" + c.getString(3) + " — " + c.getString(4) +
                        "\nReason: " + c.getString(5) + " | " + DateUtils.formatDateTime(c.getLong(6), tz));
                tv.setTextSize(12f);
                tv.setBackgroundResource(R.drawable.bg_card);
                tv.setPadding(18, 12, 18, 12);
                tv.setTextColor(Color.BLACK);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 8;
                ll.addView(tv, lp);
            }
        }
        sv.addView(ll);
        setContentView(sv);
    }
}
