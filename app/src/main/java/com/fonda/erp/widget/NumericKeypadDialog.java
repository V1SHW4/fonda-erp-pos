package com.fonda.erp.widget;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.fonda.erp.R;

/**
 * Mandatory built-in numeric keypad component (SRS §6.2).
 * Prevents Android soft keyboard from opening for PINs, quantities, prices, discounts, and payments.
 */
public class NumericKeypadDialog extends Dialog {
    public interface OnConfirmListener {
        void onConfirm(String value);
    }

    private final String title;
    private final boolean allowDecimal;
    private final boolean maskInput;
    private final int maxLength;
    private final String initialValue;
    private final OnConfirmListener listener;
    private final StringBuilder buffer = new StringBuilder();
    private TextView tvDisplay;

    public NumericKeypadDialog(Context ctx, String title, String initialValue,
                               boolean allowDecimal, boolean maskInput, int maxLength,
                               OnConfirmListener listener) {
        super(ctx);
        this.title = title;
        this.initialValue = initialValue == null ? "" : initialValue;
        this.allowDecimal = allowDecimal;
        this.maskInput = maskInput;
        this.maxLength = maxLength;
        this.listener = listener;
        buffer.append(this.initialValue);
    }

    public static void showDecimal(Context ctx, String title, String initial, OnConfirmListener listener) {
        new NumericKeypadDialog(ctx, title, initial, true, false, 14, listener).show();
    }

    public static void showInteger(Context ctx, String title, String initial, OnConfirmListener listener) {
        new NumericKeypadDialog(ctx, title, initial, false, false, 10, listener).show();
    }

    public static void showPin(Context ctx, String title, OnConfirmListener listener) {
        new NumericKeypadDialog(ctx, title, "", false, true, 6, listener).show();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(36, 32, 36, 32);
        root.setBackgroundColor(Color.WHITE);

        TextView tvTitle = new TextView(getContext());
        tvTitle.setText(title);
        tvTitle.setTextSize(16f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(getContext().getColor(R.color.fonda_black));
        tvTitle.setPadding(0, 0, 0, 16);
        root.addView(tvTitle);

        tvDisplay = new TextView(getContext());
        tvDisplay.setTextSize(28f);
        tvDisplay.setTypeface(null, Typeface.BOLD);
        tvDisplay.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        tvDisplay.setPadding(24, 24, 24, 24);
        tvDisplay.setTextColor(getContext().getColor(R.color.fonda_black));
        tvDisplay.setBackgroundResource(R.drawable.bg_input);
        LinearLayout.LayoutParams dispLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dispLp.bottomMargin = 20;
        root.addView(tvDisplay, dispLp);

        GridLayout grid = new GridLayout(getContext());
        grid.setColumnCount(3);
        grid.setRowCount(4);

        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", allowDecimal ? "." : "C", "0", "⌫"};
        for (String key : keys) {
            Button b = makeKey(key);
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.height = 140;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            glp.setMargins(8, 8, 8, 8);
            grid.addView(b, glp);
        }
        root.addView(grid);

        LinearLayout actions = new LinearLayout(getContext());
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = 16;

        Button btnCancel = new Button(getContext());
        btnCancel.setText("Cancel");
        btnCancel.setAllCaps(false);
        btnCancel.setBackgroundColor(Color.parseColor("#E5E7EB"));
        btnCancel.setTextColor(Color.BLACK);
        btnCancel.setOnClickListener(v -> dismiss());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, 128, 1f);
        cLp.rightMargin = 8;
        actions.addView(btnCancel, cLp);

        Button btnClear = new Button(getContext());
        btnClear.setText("Clear");
        btnClear.setAllCaps(false);
        btnClear.setBackgroundColor(getContext().getColor(R.color.fonda_black));
        btnClear.setTextColor(Color.WHITE);
        btnClear.setOnClickListener(v -> {
            buffer.setLength(0);
            refreshDisplay();
        });
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(0, 128, 1f);
        clLp.rightMargin = 8;
        actions.addView(btnClear, clLp);

        Button btnOk = new Button(getContext());
        btnOk.setText("OK");
        btnOk.setAllCaps(false);
        btnOk.setTypeface(null, Typeface.BOLD);
        btnOk.setBackgroundColor(getContext().getColor(R.color.fonda_yellow));
        btnOk.setTextColor(getContext().getColor(R.color.fonda_black));
        btnOk.setOnClickListener(v -> {
            if (listener != null) listener.onConfirm(buffer.toString());
            dismiss();
        });
        LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(0, 128, 1.3f);
        actions.addView(btnOk, okLp);

        root.addView(actions, actLp);
        setContentView(root);
        if (getWindow() != null) {
            getWindow().setBackgroundDrawable(new ColorDrawable(Color.WHITE));
            getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        refreshDisplay();
    }

    private Button makeKey(String label) {
        Button b = new Button(getContext());
        b.setText(label);
        b.setTextSize(22f);
        b.setTypeface(null, Typeface.BOLD);
        b.setAllCaps(false);
        b.setTextColor(getContext().getColor(R.color.fonda_black));
        b.setBackgroundResource(R.drawable.bg_input);
        b.setContentDescription("Key " + label);
        b.setOnClickListener(v -> {
            if ("⌫".equals(label)) {
                if (buffer.length() > 0) buffer.deleteCharAt(buffer.length() - 1);
            } else if ("C".equals(label)) {
                buffer.setLength(0);
            } else if (".".equals(label)) {
                if (allowDecimal && buffer.indexOf(".") == -1 && buffer.length() < maxLength) {
                    if (buffer.length() == 0) buffer.append("0");
                    buffer.append(".");
                }
            } else {
                if (buffer.length() < maxLength) {
                    buffer.append(label);
                }
            }
            refreshDisplay();
        });
        return b;
    }

    private void refreshDisplay() {
        if (maskInput) {
            StringBuilder stars = new StringBuilder();
            for (int i = 0; i < buffer.length(); i++) stars.append("● ");
            tvDisplay.setText(stars.length() == 0 ? "Enter PIN" : stars.toString().trim());
        } else {
            tvDisplay.setText(buffer.length() == 0 ? "0" : buffer.toString());
        }
    }
}
