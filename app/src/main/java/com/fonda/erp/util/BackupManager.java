package com.fonda.erp.util;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import com.fonda.erp.data.DatabaseHelper;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Consistent offline SQLite backup & restore using VACUUM INTO + ZIP packaging
 * (includes database, business logo, and version metadata).
 */
public final class BackupManager {
    private BackupManager() {}

    public static void createBackupToUri(Context ctx, DatabaseHelper dbHelper, Uri targetUri) throws Exception {
        File tmpDb = new File(ctx.getCacheDir(), "backup_snapshot.db");
        if (tmpDb.exists()) tmpDb.delete();

        // Consistent SQLite snapshot even during active writes
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.execSQL("VACUUM INTO '" + tmpDb.getAbsolutePath().replace("'", "''") + "'");

        try (OutputStream os = ctx.getContentResolver().openOutputStream(targetUri);
             ZipOutputStream zos = new ZipOutputStream(os)) {
            if (os == null) throw new Exception("Unable to open destination file.");

            // Metadata JSON
            JSONObject meta = new JSONObject();
            meta.put("app", "Fonda ERP Solutions");
            meta.put("db_version", DatabaseHelper.DB_VERSION);
            meta.put("created_at", System.currentTimeMillis());
            zos.putNextEntry(new ZipEntry("metadata.json"));
            zos.write(meta.toString().getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            // SQLite DB
            addFileToZip(zos, tmpDb, "fonda_erp.db");

            // Business logo if present
            File logoDir = new File(ctx.getFilesDir(), "brand");
            File logo = new File(logoDir, "shop_logo.png");
            if (logo.exists()) {
                addFileToZip(zos, logo, "shop_logo.png");
            }
        } finally {
            if (tmpDb.exists()) tmpDb.delete();
        }

        String nowStr = DateUtils.formatDateTime(System.currentTimeMillis(), dbHelper.getTimezone());
        dbHelper.setSetting("last_backup_date", nowStr);

        ContentValues cv = new ContentValues();
        cv.put("file_name", "fonda_backup_" + System.currentTimeMillis() + ".zip");
        cv.put("file_uri", targetUri.toString());
        cv.put("db_version", DatabaseHelper.DB_VERSION);
        cv.put("status", "OK");
        cv.put("created_at", System.currentTimeMillis());
        dbHelper.getWritableDatabase().insert("app_backups", null, cv);
    }

    public static void restoreBackupFromUri(Context ctx, Uri sourceUri) throws Exception {
        File tmpDb = new File(ctx.getCacheDir(), "restore_candidate.db");
        if (tmpDb.exists()) tmpDb.delete();
        boolean foundDb = false;
        int backupVersion = -1;

        try (InputStream is = ctx.getContentResolver().openInputStream(sourceUri);
             ZipInputStream zis = new ZipInputStream(is)) {
            if (is == null) throw new Exception("Unable to open backup file.");
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if ("metadata.json".equals(name)) {
                    String json = readStreamToString(zis);
                    JSONObject meta = new JSONObject(json);
                    backupVersion = meta.optInt("db_version", -1);
                } else if ("fonda_erp.db".equals(name)) {
                    writeStreamToFile(zis, tmpDb);
                    foundDb = true;
                } else if ("shop_logo.png".equals(name)) {
                    File logoDir = new File(ctx.getFilesDir(), "brand");
                    if (!logoDir.exists()) logoDir.mkdirs();
                    writeStreamToFile(zis, new File(logoDir, "shop_logo.png"));
                }
                zis.closeEntry();
            }
        }

        if (!foundDb || tmpDb.length() == 0) {
            if (tmpDb.exists()) tmpDb.delete();
            throw new Exception("Invalid backup archive: database missing.");
        }
        if (backupVersion > DatabaseHelper.DB_VERSION) {
            tmpDb.delete();
            throw new Exception("Backup DB version (" + backupVersion + ") is newer than this app.");
        }

        // Replace live DB safely
        DatabaseHelper.resetInstance();
        File targetDb = ctx.getDatabasePath(DatabaseHelper.DB_NAME);
        File wal = new File(targetDb.getPath() + "-wal");
        File shm = new File(targetDb.getPath() + "-shm");
        if (wal.exists()) wal.delete();
        if (shm.exists()) shm.delete();
        if (!targetDb.getParentFile().exists()) targetDb.getParentFile().mkdirs();

        try (FileInputStream fis = new FileInputStream(tmpDb);
             FileOutputStream fos = new FileOutputStream(targetDb)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) > 0) fos.write(buf, 0, n);
        } finally {
            tmpDb.delete();
        }
    }

    private static void addFileToZip(ZipOutputStream zos, File file, String entryName) throws Exception {
        zos.putNextEntry(new ZipEntry(entryName));
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) > 0) zos.write(buf, 0, n);
        }
        zos.closeEntry();
    }

    private static void writeStreamToFile(InputStream is, File file) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
        }
    }

    private static String readStreamToString(InputStream is) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        int n;
        while ((n = is.read(buf)) > 0) baos.write(buf, 0, n);
        return baos.toString(StandardCharsets.UTF_8.name());
    }
}
