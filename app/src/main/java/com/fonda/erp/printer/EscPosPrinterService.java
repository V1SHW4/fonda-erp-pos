package com.fonda.erp.printer;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.fonda.erp.data.DatabaseHelper;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.UUID;

/**
 * Xprinter / ESC/POS thermal receipt printer implementation behind PrinterManager.
 * Supports Bluetooth SPP and LAN/Wi-Fi TCP (port 9100). Never reverses a committed sale on failure.
 */
public class EscPosPrinterService implements PrinterManager {
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private final DatabaseHelper dbHelper;

    public EscPosPrinterService(DatabaseHelper dbHelper) {
        this.dbHelper = dbHelper;
    }

    @Override
    public boolean isConfigured() {
        String addr = dbHelper.getSetting("printer_address", "");
        String type = dbHelper.getSetting("printer_type", "BLUETOOTH");
        return !"NONE".equals(type) && addr != null && !addr.trim().isEmpty();
    }

    @Override
    public String getStatusLabel() {
        if (!isConfigured()) return "No Printer";
        return dbHelper.getSetting("printer_name", "Printer") + " (" +
                dbHelper.getSetting("printer_width_mm", "80") + "mm)";
    }

    @Override
    public PrintResult printReceiptForSale(long saleId, boolean isReprint) {
        int widthMm = Integer.parseInt(dbHelper.getSetting("printer_width_mm", "80"));
        boolean cut = "1".equals(dbHelper.getSetting("printer_cut", "1"));
        boolean drawer = "1".equals(dbHelper.getSetting("printer_drawer", "0"));
        String text = ReceiptFormatter.buildReceiptText(dbHelper, saleId, isReprint, widthMm);
        byte[] data = ReceiptFormatter.toEscPosBytes(text, cut, drawer);
        PrintResult res = printRawBytes(data);

        // Log print status against sale without ever altering the committed sale totals
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        String invNo = "";
        int prevAttempts = 0;
        try (Cursor c = db.rawQuery("SELECT invoice_no, print_attempts FROM sales WHERE id = ?",
                new String[]{String.valueOf(saleId)})) {
            if (c.moveToFirst()) {
                invNo = c.getString(0);
                prevAttempts = c.getInt(1);
            }
        }
        ContentValues upd = new ContentValues();
        upd.put("print_status", res.success ? "PRINTED" : "FAILED");
        upd.put("print_attempts", prevAttempts + 1);
        if (res.success) upd.put("last_printed_at", System.currentTimeMillis());
        db.update("sales", upd, "id = ?", new String[]{String.valueOf(saleId)});

        ContentValues job = new ContentValues();
        job.put("sale_id", saleId);
        job.put("invoice_no", invNo);
        job.put("printer_name", dbHelper.getSetting("printer_name", "Unknown"));
        job.put("status", res.success ? "PRINTED" : "FAILED");
        job.put("attempt_count", prevAttempts + 1);
        job.put("last_error", res.success ? null : res.message);
        job.put("created_at", System.currentTimeMillis());
        db.insert("printer_jobs", null, job);

        return res;
    }

    @Override
    public PrintResult printTestPage() {
        int widthMm = Integer.parseInt(dbHelper.getSetting("printer_width_mm", "80"));
        String sep = widthMm <= 58 ? "--------------------------------" : "------------------------------------------------";
        String text = "FONDA ERP TEST PRINT\n" + sep + "\n"
                + "Printer: " + dbHelper.getSetting("printer_name", "Unknown") + "\n"
                + "Width: " + widthMm + " mm\n"
                + sep + "\n"
                + ReceiptFormatter.FONDA_FOOTER_1 + "\n"
                + ReceiptFormatter.FONDA_FOOTER_2 + "\n\n";
        return printRawBytes(ReceiptFormatter.toEscPosBytes(text, true, false));
    }

    @Override
    @SuppressLint("MissingPermission")
    public PrintResult printRawBytes(byte[] data) {
        String type = dbHelper.getSetting("printer_type", "BLUETOOTH");
        String address = dbHelper.getSetting("printer_address", "").trim();
        if (address.isEmpty() || "NONE".equals(type)) {
            return new PrintResult(false, "Printer not configured. Go to Settings > Printer Setup.");
        }

        if ("LAN".equals(type)) {
            int port = 9100;
            try { port = Integer.parseInt(dbHelper.getSetting("printer_port", "9100")); } catch (Exception ignored) {}
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(address, port), 4000);
                OutputStream os = socket.getOutputStream();
                os.write(data);
                os.flush();
                return new PrintResult(true, "Printed via LAN (" + address + ":" + port + ")");
            } catch (Exception e) {
                return new PrintResult(false, "LAN print failed: " + e.getMessage());
            }
        }

        if ("BLUETOOTH".equals(type)) {
            try {
                BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                if (adapter == null || !adapter.isEnabled()) {
                    return new PrintResult(false, "Bluetooth is disabled.");
                }
                BluetoothDevice device = adapter.getRemoteDevice(address);
                try (BluetoothSocket socket = device.createRfcommSocketToServiceRecord(SPP_UUID)) {
                    socket.connect();
                    OutputStream os = socket.getOutputStream();
                    os.write(data);
                    os.flush();
                    return new PrintResult(true, "Printed via Bluetooth.");
                }
            } catch (Exception e) {
                return new PrintResult(false, "Bluetooth print failed: " + e.getMessage());
            }
        }

        return new PrintResult(false, "USB printing requires connecting a compatible USB OTG printer.");
    }
}
