package app.openconnect;

import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import app.openconnect.core.OpenConnectManagementThread;
import app.openconnect.core.OpenVpnService;

@SuppressLint("StartActivityAndCollapseDeprecated")
public class LimooQuickSettingsTileService extends TileService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private OpenVpnService vpnService;
    private boolean bound;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            int state = vpnService == null ? OpenConnectManagementThread.STATE_DISCONNECTED
                    : vpnService.getConnectionState();
            LimooShortcutController.refreshSystemState(LimooQuickSettingsTileService.this, state);
            refreshTile();
            handler.postDelayed(this, 1000);
        }
    };
    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            vpnService = ((OpenVpnService.LocalBinder) binder).getService();
            refreshTile();
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            vpnService = null;
            refreshTile();
        }
    };

    @Override public void onStartListening() {
        super.onStartListening();
        Intent service = new Intent(this, OpenVpnService.class).setAction(OpenVpnService.START_SERVICE);
        bound = bindService(service, connection, Context.BIND_AUTO_CREATE);
        handler.removeCallbacks(poll);
        handler.post(poll);
        refreshTile();
    }

    @Override public void onStopListening() {
        handler.removeCallbacks(poll);
        if (bound) {
            try { unbindService(connection); } catch (IllegalArgumentException ignored) { }
            bound = false;
            vpnService = null;
        }
        super.onStopListening();
    }

    @Override public void onClick() {
        super.onClick();
        LimooShortcutController.toggle(this);
    }

    private void refreshTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        String state = LimooConnectionShortcut.state(this);
        boolean connected = LimooConnectionShortcut.CONNECTED.equals(state);
        boolean connecting = LimooConnectionShortcut.CONNECTING.equals(state);
        tile.setState(connected || connecting ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(LimooUi.text(this, "Limoo VPN"));
        if (Build.VERSION.SDK_INT >= 29) {
            String subtitle = connected ? "متصل" : connecting ? "در حال اتصال" : "قطع شده";
            String detail = LimooConnectionShortcut.detail(this);
            if (connected && !detail.isEmpty()) subtitle += " · " + ("ikev2".equals(detail) ? "IKEv2" : "OpenConnect");
            tile.setSubtitle(LimooUi.text(this, subtitle));
        }
        tile.updateTile();
    }
}
