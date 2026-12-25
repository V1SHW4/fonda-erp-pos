package com.fonda.erp.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/** Lightweight Canvas bar chart (no external chart lib overhead) using Fonda palette. */
public class SimpleBarChartView extends View {
    public static class Bar {
        public final String label;
        public final long value;
        public Bar(String label, long value) { this.label = label; this.value = value; }
    }

    private final List<Bar> bars = new ArrayList<>();
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public SimpleBarChartView(Context ctx) { super(ctx); init(); }
    public SimpleBarChartView(Context ctx, AttributeSet attrs) { super(ctx, attrs); init(); }

    private void init() {
        barPaint.setColor(Color.rgb(249, 220, 0));
        axisPaint.setColor(Color.rgb(11, 18, 32));
        axisPaint.setStrokeWidth(3f);
        labelPaint.setColor(Color.DKGRAY);
        labelPaint.setTextSize(26f);
        labelPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setData(List<Bar> data) {
        bars.clear();
        if (data != null) bars.addAll(data);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        int padB = 50, padT = 24, padX = 24;
        canvas.drawLine(padX, h - padB, w - padX, h - padB, axisPaint);

        if (bars.isEmpty()) {
            canvas.drawText("No data yet", w / 2f, h / 2f, labelPaint);
            return;
        }
        long max = 1;
        for (Bar b : bars) if (b.value > max) max = b.value;

        float slot = (float) (w - padX * 2) / bars.size();
        float barW = Math.min(80f, slot * 0.65f);
        float maxH = h - padB - padT;

        for (int i = 0; i < bars.size(); i++) {
            Bar b = bars.get(i);
            float cx = padX + i * slot + slot / 2f;
            float bh = (b.value / (float) max) * maxH;
            float top = (h - padB) - bh;
            canvas.drawRect(cx - barW / 2f, top, cx + barW / 2f, h - padB, barPaint);
            canvas.drawRect(cx - barW / 2f, top, cx + barW / 2f, Math.min(top + 6, h - padB), axisPaint);
            String lbl = b.label.length() > 6 ? b.label.substring(b.label.length() - 5) : b.label;
            canvas.drawText(lbl, cx, h - 14, labelPaint);
        }
    }
}
