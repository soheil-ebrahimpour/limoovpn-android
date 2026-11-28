package app.openconnect;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.service.quicksettings.TileService;

/** Shared, non-secret status and launch routing for the widget and Quick Settings tile. */
final class LimooConnectionShortcut {
    static final String ACTION_QUICK_TOGGLE = "app.openconnect.action.QUICK_TOGGLE";
    static final String ACTION_SHOW_SHORTCUT_ERROR = "app.openconnect.action.SHOW_SHORTCUT_ERROR";
    static final String EXTRA_SHORTCUT_ERROR = "app.openconnect.extra.SHORTCUT_ERROR";
    static final String DISCONNECTED = "disconnected";
    static final String CONNECTING = "connecting";
    static final String CONNECTED = "connected";
    private static final String PREFS = "limoo_connection_shortcuts";

    static boolean isQuickToggle(Intent intent) {
        return intent != null && ACTION_QUICK_TOGGLE.equals(intent.getAction());
    }

    static void publish(Context context, String state, String detail) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String normalizedDetail = detail == null ? "" : detail;
        if (state.equals(prefs.getString("state", DISCONNECTED)) &&
                normalizedDetail.equals(prefs.getString("detail", ""))) return;
        prefs.edit().putString("state", state).putString("detail", normalizedDetail).apply();
        LimooConnectionWidgetProvider.updateAll(context);
        requestTileUpdate(context);
    }

    static String state(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString("state", DISCONNECTED);
    }

    static String detail(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("detail", "");
    }

    static void requestTileUpdate(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                TileService.requestListeningState(context,
                        new ComponentName(context, LimooQuickSettingsTileService.class));
            } catch (Exception ignored) { }
        }
    }

    static void updateWidget(Context context, int widgetId) {
        LimooConnectionWidgetProvider.updateWidget(context,
                AppWidgetManager.getInstance(context), widgetId);
    }

    private LimooConnectionShortcut() { }
}
