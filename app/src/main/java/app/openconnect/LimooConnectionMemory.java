package app.openconnect;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Remembers the last endpoint that actually connected so a restart, the big connect button,
 * and the Quick Settings tile all return to the same protocol and country instead of falling
 * back to the app default.
 */
final class LimooConnectionMemory {
    private static final String PREFS = "limoo_connection_memory";
    private static final String KEY_PROTOCOL = "protocol";
    private static final String KEY_HOST = "host";
    private static final String KEY_PENDING_PROTOCOL = "pending_protocol";
    private static final String KEY_PENDING_HOST = "pending_host";
    private static final String KEY_DESIRED = "desired_connection";

    static String protocol(Context context) {
        return prefs(context).getString(KEY_PROTOCOL, "");
    }

    static String host(Context context) {
        return prefs(context).getString(KEY_HOST, "");
    }

    static void remember(Context context, String protocol, String host) {
        if (context == null || protocol == null || host == null) return;
        if (protocol.isEmpty() || host.isEmpty()) return;
        prefs(context).edit()
                .putString(KEY_PROTOCOL, protocol)
                .putString(KEY_HOST, host)
                .remove(KEY_PENDING_PROTOCOL)
                .remove(KEY_PENDING_HOST)
                .apply();
    }

    /**
     * Quick Settings starts a connection without a UI to confirm the result. The endpoint is kept
     * pending until the tile observes a real connection, so a failed attempt is never remembered.
     */
    static void markPending(Context context, String protocol, String host) {
        if (context == null || protocol == null || host == null) return;
        if (protocol.isEmpty() || host.isEmpty()) return;
        prefs(context).edit()
                .putString(KEY_PENDING_PROTOCOL, protocol)
                .putString(KEY_PENDING_HOST, host)
                .apply();
    }

    static void confirmPending(Context context) {
        SharedPreferences prefs = prefs(context);
        String protocol = prefs.getString(KEY_PENDING_PROTOCOL, "");
        String host = prefs.getString(KEY_PENDING_HOST, "");
        if (protocol.isEmpty() || host.isEmpty()) return;
        remember(context, protocol, host);
    }

    static void clearPending(Context context) {
        prefs(context).edit()
                .remove(KEY_PENDING_PROTOCOL)
                .remove(KEY_PENDING_HOST)
                .apply();
    }

    static boolean isRemembered(Context context, String protocol, String host) {
        if (protocol == null || host == null) return false;
        return protocol.equals(protocol(context)) && host.equalsIgnoreCase(host(context));
    }

    /**
     * The user's intent: connect automatically after an unexpected drop, but never after they
     * disconnected on purpose (from the app or the Quick Settings tile).
     */
    static boolean desired(Context context) {
        return prefs(context).getBoolean(KEY_DESIRED, false);
    }

    /** Reads the intent, seeding it once from the old activity-scoped preference. */
    static boolean desired(Context context, boolean legacyFallback) {
        SharedPreferences prefs = prefs(context);
        if (!prefs.contains(KEY_DESIRED)) {
            prefs.edit().putBoolean(KEY_DESIRED, legacyFallback).apply();
            return legacyFallback;
        }
        return prefs.getBoolean(KEY_DESIRED, false);
    }

    static void setDesired(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_DESIRED, value).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private LimooConnectionMemory() { }
}
