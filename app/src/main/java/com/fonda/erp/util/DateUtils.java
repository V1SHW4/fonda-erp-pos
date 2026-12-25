package com.fonda.erp.util;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public final class DateUtils {
    private DateUtils() {}

    public static String nowIso() {
        return formatDateTime(System.currentTimeMillis(), "UTC");
    }

    public static String todayDate(String tzId) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        sdf.setTimeZone(resolveTz(tzId));
        return sdf.format(new Date());
    }

    public static String todayDate() {
        return todayDate("Asia/Colombo");
    }

    public static String formatDateTime(long epochMs, String tzId) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        sdf.setTimeZone(resolveTz(tzId));
        return sdf.format(new Date(epochMs));
    }

    public static String formatReceiptDateTime(long epochMs, String tzId) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        sdf.setTimeZone(resolveTz(tzId));
        return sdf.format(new Date(epochMs));
    }

    public static String daysAgoDate(int days, String tzId) {
        Calendar cal = Calendar.getInstance(resolveTz(tzId));
        cal.add(Calendar.DAY_OF_YEAR, -days);
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        sdf.setTimeZone(resolveTz(tzId));
        return sdf.format(cal.getTime());
    }

    public static String daysFromNowDate(int days, String tzId) {
        return daysAgoDate(-days, tzId);
    }

    public static String startOfMonth(String tzId) {
        Calendar cal = Calendar.getInstance(resolveTz(tzId));
        cal.set(Calendar.DAY_OF_MONTH, 1);
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        sdf.setTimeZone(resolveTz(tzId));
        return sdf.format(cal.getTime());
    }

    public static long startOfDayMs(String dateStr, String tzId) {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            sdf.setTimeZone(resolveTz(tzId));
            Date d = sdf.parse(dateStr);
            return d != null ? d.getTime() : 0L;
        } catch (Exception e) {
            return 0L;
        }
    }

    public static long endOfDayMs(String dateStr, String tzId) {
        return startOfDayMs(dateStr, tzId) + 86_399_999L;
    }

    private static TimeZone resolveTz(String tzId) {
        if (tzId == null || tzId.isEmpty()) return TimeZone.getTimeZone("Asia/Colombo");
        return TimeZone.getTimeZone(tzId);
    }
}
