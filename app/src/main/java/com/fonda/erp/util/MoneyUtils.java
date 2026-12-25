package com.fonda.erp.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Decimal-safe monetary arithmetic using integer minor units (cents = value * 100).
 * Never uses binary floating-point for money calculations per SRS §2.1.
 */
public final class MoneyUtils {
    public static final long SCALE = 100L;
    public static final long QTY_SCALE = 1000L; // 3 decimal places for kg/g/l/m

    private MoneyUtils() {}

    public static long parseMoney(String input) {
        if (input == null || input.trim().isEmpty()) return 0L;
        String clean = input.trim().replace(",", "");
        try {
            BigDecimal bd = new BigDecimal(clean).setScale(2, RoundingMode.HALF_UP);
            return bd.movePointRight(2).longValueExact();
        } catch (Exception e) {
            return 0L;
        }
    }

    public static long parseQty(String input) {
        if (input == null || input.trim().isEmpty()) return 0L;
        String clean = input.trim().replace(",", "");
        try {
            BigDecimal bd = new BigDecimal(clean).setScale(3, RoundingMode.HALF_UP);
            return bd.movePointRight(3).longValueExact();
        } catch (Exception e) {
            return 0L;
        }
    }

    /** Multiplies qtyMilli (qty * 1000) by unitPriceCents (price * 100) using BigDecimal. */
    public static long multiplyQtyPrice(long qtyMilli, long unitPriceCents) {
        return BigDecimal.valueOf(qtyMilli)
                .multiply(BigDecimal.valueOf(unitPriceCents))
                .divide(BigDecimal.valueOf(QTY_SCALE), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    /** Applies basis points percentage (100 bps = 1%, 10000 bps = 100%) safely. */
    public static long applyPercentBps(long amountCents, int basisPoints) {
        if (basisPoints <= 0 || amountCents <= 0) return 0L;
        return BigDecimal.valueOf(amountCents)
                .multiply(BigDecimal.valueOf(basisPoints))
                .divide(BigDecimal.valueOf(10000L), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    /** Calculates gross margin % scaled to 2 decimals string (returns "N/A" when netSales <= 0). */
    public static String formatMargin(long grossProfitCents, long netSalesCents) {
        if (netSalesCents <= 0) return "N/A";
        BigDecimal pct = BigDecimal.valueOf(grossProfitCents)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(netSalesCents), 2, RoundingMode.HALF_UP);
        return pct.toPlainString() + "%";
    }

    public static String formatPlain(long cents) {
        BigDecimal bd = BigDecimal.valueOf(cents, 2);
        DecimalFormatSymbols sym = DecimalFormatSymbols.getInstance(Locale.US);
        DecimalFormat df = new DecimalFormat("0.00", sym);
        return df.format(bd);
    }

    public static String formatAmount(long cents) {
        BigDecimal bd = BigDecimal.valueOf(cents, 2);
        DecimalFormatSymbols sym = DecimalFormatSymbols.getInstance(Locale.US);
        DecimalFormat df = new DecimalFormat("#,##0.00", sym);
        return df.format(bd);
    }

    public static String formatCurrency(long cents, String currency) {
        String cur = (currency == null || currency.isEmpty()) ? "LKR" : currency;
        return cur + " " + formatAmount(cents);
    }

    public static String formatQty(long qtyMilli) {
        BigDecimal bd = BigDecimal.valueOf(qtyMilli, 3).stripTrailingZeros();
        if (bd.compareTo(BigDecimal.ZERO) == 0) return "0";
        return bd.toPlainString();
    }
}
