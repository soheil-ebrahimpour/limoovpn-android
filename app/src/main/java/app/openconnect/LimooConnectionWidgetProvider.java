package app.openconnect;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.widget.RemoteViews;

public class LimooConnectionWidgetProvider extends AppWidgetProvider {
    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        for (int id : widgetIds) updateWidget(context, manager, id);
    }

    static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, LimooConnectionWidgetProvider.class));
        for (int id : ids) updateWidget(context, manager, id);
    }

    static void updateWidget(Context context, AppWidgetManager manager, int id) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_connection);
        boolean english = LimooUi.isEnglish(context);
        String state = LimooConnectionShortcut.state(context);
        boolean connected = LimooConnectionShortcut.CONNECTED.equals(state);
        boolean connecting = LimooConnectionShortcut.CONNECTING.equals(state);
        views.setTextViewText(R.id.widget_title, "Limoo VPN");
        views.setTextViewText(R.id.widget_status, english
                ? connected ? "Connected" : connecting ? "Connecting…" : "Disconnected"
                : connected ? "متصل" : connecting ? "در حال اتصال…" : "قطع شده");
        String detail = LimooConnectionShortcut.detail(context);
        if (connected && !detail.isEmpty()) {
            views.setTextViewText(R.id.widget_detail, detail);
            views.setViewVisibility(R.id.widget_detail, android.view.View.VISIBLE);
        } else {
            views.setViewVisibility(R.id.widget_detail, android.view.View.GONE);
        }
        views.setTextViewText(R.id.widget_action, english
                ? connected || connecting ? "Disconnect" : "Connect"
                : connected || connecting ? "قطع اتصال" : "اتصال");
        views.setInt(R.id.widget_action, "setBackgroundResource", connected
                ? R.drawable.bg_widget_action_active : R.drawable.bg_widget_action);
        Intent launch = new Intent(context, LimooLoginActivity.class)
                .setAction(LimooConnectionShortcut.ACTION_QUICK_TOGGLE)
                .setData(android.net.Uri.parse("limoo-vpn://widget/" + id))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, id, launch,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widget_root, pending);
        manager.updateAppWidget(id, views);
    }
}
