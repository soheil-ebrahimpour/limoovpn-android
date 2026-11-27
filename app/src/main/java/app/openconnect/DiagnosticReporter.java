package app.openconnect;

import android.content.Context;
import android.os.Build;
import android.os.StrictMode;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.UUID;

/** Temporary, opt-in diagnostics for the private Android test build. */
final class DiagnosticReporter {
    private static final String PREFS = "limoo_test_diagnostics";
    private static final String ENABLED = "enabled";
    private static final String PENDING = "pending_report";
    private static final int MAX_FRAMES = 36;
    private static final ArrayDeque<String> BREADCRUMBS = new ArrayDeque<>();
    private static volatile Context appContext;

    private DiagnosticReporter() { }

    static synchronized void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(ENABLED, enabled)
                .apply();
        if (!enabled) clearPending(context);
    }

    static boolean isEnabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(ENABLED, false);
    }

    static synchronized void breadcrumb(String stage) {
        if (stage == null || stage.length() > 48) return;
        while (BREADCRUMBS.size() >= 20) BREADCRUMBS.removeFirst();
        BREADCRUMBS.addLast(stage);
    }

    static void install(Context context) {
        appContext = context.getApplicationContext();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                saveCrash(appContext, thread, error);
                if (LimooSession.isAuthenticated()) LimooSession.uploadPendingDiagnostic();
            } catch (Throwable ignored) { }
            if (previous != null) previous.uncaughtException(thread, error);
            else {
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        });
    }

    private static synchronized void saveCrash(Context context, Thread thread, Throwable error) {
        if (!isEnabled(context)) return;
        JSONObject report = new JSONObject();
        try {
            report.put("id", UUID.randomUUID().toString());
            report.put("kind", "uncaught_exception");
            report.put("thread", safeThreadName(thread));
            report.put("exceptionType", error == null ? "unknown" : error.getClass().getName());
            report.put("stack", stackOnly(error));
            report.put("breadcrumbs", breadcrumbSnapshot());
            report.put("appVersion", BuildConfig.VERSION_NAME);
            report.put("androidApi", Build.VERSION.SDK_INT);
            report.put("occurredAt", System.currentTimeMillis());
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(PENDING, report.toString())
                    .commit();
        } catch (Exception ignored) { }
    }

    static synchronized void reportHandled(Context context, Throwable error, String stage) {
        if (!isEnabled(context)) return;
        breadcrumb(stage);
        JSONObject report = new JSONObject();
        try {
            report.put("id", UUID.randomUUID().toString());
            report.put("kind", "handled_exception");
            report.put("thread", "main");
            report.put("exceptionType", error == null ? "unknown" : error.getClass().getName());
            report.put("stack", stackOnly(error));
            report.put("breadcrumbs", breadcrumbSnapshot());
            report.put("appVersion", BuildConfig.VERSION_NAME);
            report.put("androidApi", Build.VERSION.SDK_INT);
            report.put("occurredAt", System.currentTimeMillis());
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(PENDING, report.toString())
                    .commit();
        } catch (Exception ignored) { }
        if (LimooSession.isAuthenticated()) LimooSession.uploadPendingDiagnostic();
    }

    static synchronized String pending(Context context) {
        if (!isEnabled(context)) return null;
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PENDING, null);
    }

    static synchronized void clearPending(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(PENDING).apply();
    }

    private static String safeThreadName(Thread thread) {
        String name = thread == null ? "unknown" : thread.getName();
        return name == null ? "unknown" : name.replaceAll("[^A-Za-z0-9_.-]", "_").substring(0,
                Math.min(40, name.replaceAll("[^A-Za-z0-9_.-]", "_").length()));
    }

    private static synchronized JSONArray breadcrumbSnapshot() {
        JSONArray result = new JSONArray();
        for (String item : BREADCRUMBS) result.put(item);
        return result;
    }

    private static String stackOnly(Throwable error) {
        StringBuilder result = new StringBuilder();
        int frames = 0;
        for (Throwable cause = error; cause != null && frames < MAX_FRAMES; cause = cause.getCause()) {
            if (frames > 0) result.append("\nCAUSE ").append(cause.getClass().getName());
            for (StackTraceElement frame : cause.getStackTrace()) {
                if (frames++ >= MAX_FRAMES) break;
                result.append("\n").append(frame.getClassName()).append('#').append(frame.getMethodName());
                if (frame.getFileName() != null) result.append('(').append(frame.getFileName())
                        .append(':').append(frame.getLineNumber()).append(')');
            }
        }
        return result.toString();
    }

    static boolean postPending(String cookie, String csrf) {
        if (cookie == null || cookie.isEmpty()) return false;
        Context context = appContext;
        if (context == null) return false;
        StrictMode.ThreadPolicy previous = StrictMode.getThreadPolicy();
        StrictMode.setThreadPolicy(new StrictMode.ThreadPolicy.Builder(previous)
                .permitNetwork().permitDiskReads().permitDiskWrites().build());
        HttpURLConnection connection = null;
        try {
            String json = pending(context);
            if (json == null || json.length() > 9000) return false;
            connection = (HttpURLConnection) new URL(LimooSession.API_BASE + "/api/portal/app-diagnostics").openConnection();
            connection.setConnectTimeout(2500);
            connection.setReadTimeout(2500);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Cookie", cookie);
            if (csrf != null && !csrf.isEmpty()) connection.setRequestProperty("X-CSRF-Token", csrf);
            byte[] payload = json.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(payload.length);
            try (java.io.OutputStream output = connection.getOutputStream()) { output.write(payload); }
            int status = connection.getResponseCode();
            if (status >= 200 && status < 300) {
                clearPending(context);
                return true;
            }
        } catch (Throwable ignored) {
            // Keep the private pending report for the next successful login.
        } finally {
            if (connection != null) connection.disconnect();
            StrictMode.setThreadPolicy(previous);
        }
        return false;
    }
}
