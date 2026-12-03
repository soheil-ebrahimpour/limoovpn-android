package app.openconnect;

import android.content.Context;

import java.util.regex.Pattern;

/**
 * Turns technical failures into short user-facing copy.
 * Host names, IP addresses, ports and exception details must never reach the UI.
 */
final class LimooErrors {
    private static final Pattern PERSIAN = Pattern.compile("[\u0600-\u06FF]");
    private static final Pattern TECHNICAL = Pattern.compile(
            "(?i)(https?://|\\b\\d{1,3}(?:\\.\\d{1,3}){3}\\b|\\bport\\b|"
                    + "\\bjava\\.[a-z0-9_.]+|\\b(?:ssl|tls|socket|handshake|timeout|timed out|"
                    + "econn|unreachable|unknownhost|connection reset|connection refused|"
                    + "exception|http [0-9]{3})\\b|"
                    + "[a-z0-9-]+(?:\\.[a-z0-9-]+)+\\.(?:com|net|org|ir|io|dev|me|co|xyz|info)\\b)");

    private LimooErrors() { }

    static String friendly(Context context, Throwable error) {
        log(error);
        if (error instanceof LimooSession.ApiException) {
            int code = ((LimooSession.ApiException) error).statusCode;
            if (code == 401 || code == 403) {
                return LimooUi.text(context, "اطلاعات ورودت تأیید نشد؛ دوباره وارد شو.");
            }
            if (code == 408 || code == 429) {
                return LimooUi.text(context, "درخواست‌ها زیاد شده؛ چند لحظه بعد دوباره تلاش کن.");
            }
            if (code >= 500) {
                return LimooUi.text(context, "سرور موقتاً در دسترس نیست؛ چند لحظه بعد دوباره تلاش کن.");
            }
        }
        String message = error == null ? null : error.getMessage();
        return sanitize(context, message);
    }

    static String sanitize(Context context, String message) {
        if (isSafeUserMessage(message)) return message.trim();
        return LimooUi.text(context, "اتصال به سرور برقرار نشد؛ اینترنتت رو بررسی کن و دوباره تلاش کن.");
    }

    /** Diagnostics only: the class name is always logged, the message only in debug builds. */
    static void log(Throwable error) {
        if (error == null) return;
        String detail = BuildConfig.DEBUG && error.getMessage() != null ? ": " + error.getMessage() : "";
        android.util.Log.w("LimooErrors", error.getClass().getSimpleName() + detail);
    }

    private static boolean isSafeUserMessage(String message) {
        if (message == null) return false;
        String value = message.trim();
        if (value.isEmpty() || value.length() > 240) return false;
        if (!PERSIAN.matcher(value).find()) return false;
        return !TECHNICAL.matcher(value).find();
    }
}
