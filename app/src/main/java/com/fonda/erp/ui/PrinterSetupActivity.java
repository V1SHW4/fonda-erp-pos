package com.fonda.erp.ui;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.fonda.erp.FondaApp;
import com.fonda.erp.R;
import com.fonda.erp.data.DatabaseHelper;
import com.fonda.erp.printer.EscPosPrinterService;
import com.fonda.erp.printer.PrinterManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Xprinter setup supporting Bluetooth, LAN/Wi-Fi, USB, 58mm/80mm paper width, auto-print & test print. */
public class PrinterSetupActivity extends AppCompatActivity {
    private DatabaseHelper dbHelper;
    private PrinterManager printer;
    private EditText etAddr, etName, etPort;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Printer Setup (Xprinter)");
        dbHelper = FondaApp.get().getDb();
        printer = new EscPosPrinterService(dbHelper);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 24, 32, 24);

        RadioGroup rgType = new RadioGroup(this);
        RadioButton rbBt = new RadioButton(this); rbBt.setText("Bluetooth (SPP)");
        RadioButton rbLan = new RadioButton(this); rbLan.setText("LAN / Wi-Fi (TCP)");
        RadioButton rbUsb = new RadioButton(this); rbUsb.setText("USB / OTG");
        rgType.addView(rbBt); rgType.addView(rbLan); rgType.addView(rbUsb);
        String curType = dbHelper.getSetting("printer_type", "BLUETOOTH");
        if ("LAN".equals(curType)) rbLan.setChecked(true);
        else if ("USB".equals(curType)) rbUsb.setChecked(true);
        else rbBt.setChecked(true);
        root.addView(label("Connection Type"));
        root.addView(rgType);

        RadioGroup rgWidth = new RadioGroup(this);
        rgWidth.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton rb58 = new RadioButton(this); rb58.setText("58 mm");
        RadioButton rb80 = new RadioButton(this); rb80.setText("80 mm");
        rgWidth.addView(rb58); rgWidth.addView(rb80);
        if ("58".equals(dbHelper.getSetting("printer_width_mm", "80"))) rb58.setChecked(true);
        else rb80.setChecked(true);
        root.addView(label("Paper Width"));
        root.addView(rgWidth);

        etName = field(root, "Printer Name", dbHelper.getSetting("printer_name", "Xprinter"));
        etAddr = field(root, "MAC Address (BT) or IP (LAN)", dbHelper.getSetting("printer_address", ""));
        etPort = field(root, "LAN Port (default 9100)", dbHelper.getSetting("printer_port", "9100"));

        Button btnPickBt = new Button(this);
        btnPickBt.setText("Select Paired Bluetooth Printer");
        btnPickBt.setAllCaps(false);
        btnPickBt.setBackgroundColor(getColor(R.color.surface_muted));
        btnPickBt.setTextColor(Color.BLACK);
        btnPickBt.setOnClickListener(v -> pickPairedBluetooth());
        root.addView(btnPickBt);

        CheckBox cbAuto = new CheckBox(this);
        cbAuto.setText("Auto-print receipt after sale");
        cbAuto.setChecked("1".equals(dbHelper.getSetting("auto_print_receipt", "1")));
        root.addView(cbAuto);

        CheckBox cbCut = new CheckBox(this);
        cbCut.setText("Send paper cut command");
        cbCut.setChecked("1".equals(dbHelper.getSetting("printer_cut", "1")));
        root.addView(cbCut);

        Button btnSave = new Button(this);
        btnSave.setText("Save Printer Settings");
        btnSave.setAllCaps(false);
        btnSave.setTypeface(null, Typeface.BOLD);
        btnSave.setBackgroundColor(getColor(R.color.fonda_yellow));
        btnSave.setTextColor(getColor(R.color.fonda_black));
        btnSave.setOnClickListener(v -> {
            String t = rbLan.isChecked() ? "LAN" : (rbUsb.isChecked() ? "USB" : "BLUETOOTH");
            dbHelper.setSetting("printer_type", t);
            dbHelper.setSetting("printer_width_mm", rb58.isChecked() ? "58" : "80");
            dbHelper.setSetting("printer_name", etName.getText().toString().trim());
            dbHelper.setSetting("printer_address", etAddr.getText().toString().trim());
            dbHelper.setSetting("printer_port", etPort.getText().toString().trim());
            dbHelper.setSetting("auto_print_receipt", cbAuto.isChecked() ? "1" : "0");
            dbHelper.setSetting("printer_cut", cbCut.isChecked() ? "1" : "0");
            Toast.makeText(this, "Printer settings saved.", Toast.LENGTH_SHORT).show();
        });
        root.addView(btnSave);

        Button btnTest = new Button(this);
        btnTest.setText("Test Print");
        btnTest.setAllCaps(false);
        btnTest.setBackgroundColor(getColor(R.color.fonda_black));
        btnTest.setTextColor(Color.WHITE);
        btnTest.setOnClickListener(v -> new Thread(() -> {
            PrinterManager.PrintResult r = printer.printTestPage();
            runOnUiThread(() -> Toast.makeText(this, r.message, Toast.LENGTH_LONG).show());
        }).start());
        root.addView(btnTest);

        sv.addView(root);
        setContentView(sv);
    }

    @SuppressLint("MissingPermission")
    private void pickPairedBluetooth() {
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null || !adapter.isEnabled()) {
                Toast.makeText(this, "Enable Bluetooth first.", Toast.LENGTH_SHORT).show();
                return;
            }
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded == null || bonded.isEmpty()) {
                Toast.makeText(this, "No paired Bluetooth devices found.", Toast.LENGTH_SHORT).show();
                return;
            }
            List<String> labels = new ArrayList<>();
            List<BluetoothDevice> devices = new ArrayList<>(bonded);
            for (BluetoothDevice d : devices) {
                labels.add(d.getName() + " (" + d.getAddress() + ")");
            }
            new AlertDialog.Builder(this)
                    .setTitle("Paired Devices")
                    .setItems(labels.toArray(new String[0]), (dlg, idx) -> {
                        BluetoothDevice sel = devices.get(idx);
                        etName.setText(sel.getName());
                        etAddr.setText(sel.getAddress());
                    }).show();
        } catch (Exception e) {
            Toast.makeText(this, "Bluetooth permission required: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private TextView label(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(0, 14, 0, 4);
        tv.setTextColor(Color.BLACK);
        return tv;
    }

    private EditText field(LinearLayout parent, String lbl, String val) {
        parent.addView(label(lbl));
        EditText et = new EditText(this);
        et.setText(val);
        et.setBackgroundResource(R.drawable.bg_input);
        et.setPadding(18, 16, 18, 16);
        parent.addView(et);
        return et;
    }
}
