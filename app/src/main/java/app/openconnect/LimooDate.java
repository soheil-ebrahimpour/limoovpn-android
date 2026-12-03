package app.openconnect;

import java.text.DateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Date helpers for the Limoo screens. Persian dates use the Jalali calendar. */
final class LimooDate {
    private static final String[] JALALI_MONTHS = {
            "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
            "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
    };

    private LimooDate() { }

    /** Formats a wall-clock instant for the Persian UI, e.g. «۲۸ آذر ۱۴۰۵». */
    static String jalali(long epochMillis) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(epochMillis);
        int[] parts = toJalali(calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH));
        return persianDigits(parts[2]) + " " + JALALI_MONTHS[parts[1] - 1] + " " + persianDigits(parts[0]);
    }

    /** Formats the same instant with the device locale, used by the English UI. */
    static String gregorian(long epochMillis) {
        return DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.US).format(new Date(epochMillis));
    }

    private static String persianDigits(int value) {
        String latin = Integer.toString(value);
        StringBuilder out = new StringBuilder(latin.length());
        for (int i = 0; i < latin.length(); i++) {
            char c = latin.charAt(i);
            out.append(c >= '0' && c <= '9' ? (char) ('۰' + (c - '0')) : c);
        }
        return out.toString();
    }

    /**
     * Gregorian to Jalali conversion (the well-known jalaali-js algorithm, which
     * matches the official Iranian calendar for the supported modern range).
     */
    private static int[] toJalali(int gy, int gm, int gd) {
        int[] monthDays = {0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334};
        int gy2 = gm > 2 ? gy + 1 : gy;
        int days = 355666 + (365 * gy) + div(gy2 + 3, 4) - div(gy2 + 99, 100)
                + div(gy2 + 399, 400) + gd + monthDays[gm - 1];
        int jy = -1595 + (33 * div(days, 12053));
        days %= 12053;
        jy += 4 * div(days, 1461);
        days %= 1461;
        if (days > 365) {
            jy += div(days - 1, 365);
            days = (days - 1) % 365;
        }
        int jm;
        int jd;
        if (days < 186) {
            jm = 1 + div(days, 31);
            jd = 1 + (days % 31);
        } else {
            jm = 7 + div(days - 186, 30);
            jd = 1 + ((days - 186) % 30);
        }
        return new int[]{jy, jm, jd};
    }

    private static int div(int a, int b) {
        return a / b;
    }
}
