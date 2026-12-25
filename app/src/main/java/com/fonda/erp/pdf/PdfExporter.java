package com.fonda.erp.pdf;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import com.fonda.erp.model.BusinessProfile;
import com.fonda.erp.printer.ReceiptFormatter;
import com.fonda.erp.util.DateUtils;
import java.io.File;
import java.io.FileOutputStream;
import java.util.List;

/**
 * Generates clean paginated A4 PDF reports with shop header, filters, repeated headers,
 * totals, page numbers, and mandatory Fonda ERP Solutions footer.
 */
public final class PdfExporter {
    private static final int PAGE_W = 595; // A4 pt
    private static final int PAGE_H = 842;
    private static final int MARGIN = 36;

    private PdfExporter() {}

    public static File exportTableReport(Context ctx, BusinessProfile profile, String title,
                                         String filterSummary, String[] headers,
                                         List<String[]> rows, String totalSummary) throws Exception {
        PdfDocument doc = new PdfDocument();
        Paint titlePaint = new Paint();
        titlePaint.setColor(Color.BLACK);
        titlePaint.setTextSize(16f);
        titlePaint.setFakeBoldText(true);

        Paint subPaint = new Paint();
        subPaint.setColor(Color.DKGRAY);
        subPaint.setTextSize(9f);

        Paint headerBg = new Paint();
        headerBg.setColor(Color.rgb(11, 18, 32));

        Paint headerText = new Paint();
        headerText.setColor(Color.WHITE);
        headerText.setTextSize(9f);
        headerText.setFakeBoldText(true);

        Paint rowPaint = new Paint();
        rowPaint.setColor(Color.BLACK);
        rowPaint.setTextSize(8.5f);

        Paint linePaint = new Paint();
        linePaint.setColor(Color.LTGRAY);
        linePaint.setStrokeWidth(0.7f);

        Paint yellowBar = new Paint();
        yellowBar.setColor(Color.rgb(249, 220, 0));

        int usableW = PAGE_W - MARGIN * 2;
        int colCount = headers.length;
        float colW = (float) usableW / Math.max(1, colCount);

        int pageNum = 1;
        int rowIdx = 0;
        boolean done = false;

        while (!done) {
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create();
            PdfDocument.Page page = doc.startPage(info);
            Canvas c = page.getCanvas();

            // Yellow top bar
            c.drawRect(0, 0, PAGE_W, 8, yellowBar);

            float y = MARGIN + 10;
            c.drawText(profile.businessName.isEmpty() ? "Fonda ERP Solutions" : profile.businessName, MARGIN, y, titlePaint);
            y += 16;
            c.drawText(title, MARGIN, y, titlePaint);
            y += 13;
            c.drawText("Filters: " + filterSummary + "  |  Generated: " +
                    DateUtils.formatDateTime(System.currentTimeMillis(), profile.timezone) +
                    "  |  Currency: " + profile.currency, MARGIN, y, subPaint);
            y += 14;

            // Table header
            c.drawRect(MARGIN, y, PAGE_W - MARGIN, y + 20, headerBg);
            for (int i = 0; i < colCount; i++) {
                c.drawText(clip(headers[i], (int) (colW / 5.2f)), MARGIN + i * colW + 4, y + 13, headerText);
            }
            y += 28;

            while (rowIdx < rows.size() && y < PAGE_H - 70) {
                String[] r = rows.get(rowIdx);
                for (int i = 0; i < Math.min(r.length, colCount); i++) {
                    c.drawText(clip(r[i], (int) (colW / 4.8f)), MARGIN + i * colW + 4, y, rowPaint);
                }
                y += 4;
                c.drawLine(MARGIN, y, PAGE_W - MARGIN, y, linePaint);
                y += 12;
                rowIdx++;
            }

            if (rowIdx >= rows.size()) {
                done = true;
                if (totalSummary != null && !totalSummary.isEmpty() && y < PAGE_H - 55) {
                    y += 8;
                    rowPaint.setFakeBoldText(true);
                    c.drawText(totalSummary, MARGIN, y, rowPaint);
                    rowPaint.setFakeBoldText(false);
                }
            }

            // Footer on every page
            c.drawLine(MARGIN, PAGE_H - 36, PAGE_W - MARGIN, PAGE_H - 36, linePaint);
            c.drawText(ReceiptFormatter.FONDA_FOOTER_1 + " | " + ReceiptFormatter.FONDA_FOOTER_2,
                    MARGIN, PAGE_H - 22, subPaint);
            c.drawText("Page " + pageNum, PAGE_W - MARGIN - 40, PAGE_H - 22, subPaint);

            doc.finishPage(page);
            pageNum++;
        }

        File dir = new File(ctx.getFilesDir(), "pdfs");
        if (!dir.exists()) dir.mkdirs();
        String safeName = title.replaceAll("[^a-zA-Z0-9_-]", "_") + "_" + System.currentTimeMillis() + ".pdf";
        File outFile = new File(dir, safeName);
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
        return outFile;
    }

    private static String clip(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, Math.max(1, max - 1)) + "…";
    }
}
