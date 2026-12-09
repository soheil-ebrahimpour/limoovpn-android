package app.openconnect;

import android.content.Context;
import android.content.Intent;
import android.net.Ikev2VpnProfile;
import android.net.VpnManager;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.TileService;

import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.openconnect.core.OpenVpnService;
import app.openconnect.core.ProfileManager;

/** Performs the routine connect/disconnect action from Quick Settings without opening UI. */
final class LimooShortcutController {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static void toggle(TileService tileService) {
        WORKER.execute(() -> {
            try {
                String state = LimooConnectionShortcut.state(tileService);
                String detail = LimooConnectionShortcut.detail(tileService);
                if ("error".equals(detail) && LimooConnectionShortcut.DISCONNECTED.equals(state)) {
                    LimooConnectionShortcut.publish(tileService, LimooConnectionShortcut.DISCONNECTED, "");
                    open(tileService, false, "اتصال قبلی برقرار نشد؛ جزئیات رو در برنامه بررسی کن.");
                    return;
                }
                if (!LimooConnectionShortcut.CONNECTED.equals(state) &&
                        !LimooConnectionShortcut.CONNECTING.equals(state) && isIkeActive(tileService)) {
                    disconnect(tileService, "ikev2");
                    return;
                }
                if (LimooConnectionShortcut.CONNECTED.equals(state) ||
                        LimooConnectionShortcut.CONNECTING.equals(state)) {
                    disconnect(tileService, detail);
                    return;
                }
                if (!LimooSession.isAuthenticated() && !LimooSession.restore(tileService)) {
                    open(tileService, true, null);
                    return;
                }
                JSONObject account = LimooSession.refresh(tileService);
                if (!LimooSession.connectionBlockReason(account).isEmpty()) {
                    open(tileService, true, null);
                    return;
                }

                JSONArray ikeServers = LimooSession.servers("ikev2");
                JSONArray ocServers = LimooSession.servers("ocserv");
                String rememberedProtocol = LimooConnectionMemory.protocol(tileService);
                String rememberedHost = LimooConnectionMemory.host(tileService);
                JSONObject remembered = findServer(rememberedProtocol, rememberedHost);
                String protocol;
                JSONObject server;
                if (remembered != null) {
                    // The tile mirrors the last endpoint that actually connected, so it never
                    // surprises the user by silently returning to an app default.
                    protocol = rememberedProtocol;
                    server = remembered;
                } else {
                    boolean useIke = ikeServers.length() > 0;
                    protocol = useIke ? "ikev2" : "ocserv";
                    server = chooseReachable(useIke ? ikeServers : ocServers);
                }
                if (server == null) throw new IllegalStateException("هیچ سرور فعالی برای حسابت پیدا نشد.");
                if ("ikev2".equals(protocol)) connectIke(tileService, account, server);
                else connectOpenConnect(tileService, account, server);
            } catch (Exception error) {
                LimooConnectionMemory.clearPending(tileService);
                LimooConnectionShortcut.publish(tileService,
                        LimooConnectionShortcut.DISCONNECTED, "error");
                open(tileService, false, LimooErrors.friendly(tileService, error));
            }
        });
    }

    static void refreshSystemState(Context context, int openConnectState) {
        VpnManager manager = context.getSystemService(VpnManager.class);
        boolean ikeConnected = false;
        boolean ikeConnecting = false;
        boolean ikeFailed = false;
        if (manager != null && Build.VERSION.SDK_INT >= 33) {
            try {
                android.net.VpnProfileState vpnState = manager.getProvisionedVpnProfileState();
                if (vpnState != null) {
                    ikeConnected = vpnState.getState() == android.net.VpnProfileState.STATE_CONNECTED;
                    ikeConnecting = vpnState.getState() == android.net.VpnProfileState.STATE_CONNECTING;
                    ikeFailed = vpnState.getState() == android.net.VpnProfileState.STATE_FAILED;
                }
            } catch (Exception ignored) { }
        }
        if (ikeConnected) {
            LimooConnectionMemory.confirmPending(context);
            LimooConnectionShortcut.publish(context, LimooConnectionShortcut.CONNECTED, "ikev2");
            return;
        } else if (openConnectState == app.openconnect.core.OpenConnectManagementThread.STATE_CONNECTED) {
            LimooConnectionMemory.confirmPending(context);
            LimooConnectionShortcut.publish(context, LimooConnectionShortcut.CONNECTED, "ocserv");
            return;
        } else if (ikeConnecting || openConnectState != app.openconnect.core.OpenConnectManagementThread.STATE_DISCONNECTED) {
            LimooConnectionShortcut.publish(context, LimooConnectionShortcut.CONNECTING,
                    ikeConnecting ? "ikev2" : "ocserv");
            return;
        } else {
            String priorDetail = LimooConnectionShortcut.detail(context);
            if ("ikev2".equals(priorDetail)) {
                android.net.ConnectivityManager connectivity = context.getSystemService(android.net.ConnectivityManager.class);
                android.net.Network network = connectivity == null ? null : connectivity.getActiveNetwork();
                android.net.NetworkCapabilities caps = network == null ? null : connectivity.getNetworkCapabilities(network);
                ikeConnected = caps != null && caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN);
            }
            if (ikeConnected) {
                LimooConnectionMemory.confirmPending(context);
                LimooConnectionShortcut.publish(context, LimooConnectionShortcut.CONNECTED, "ikev2");
                return;
            }
        }
        LimooConnectionShortcut.publish(context, LimooConnectionShortcut.DISCONNECTED, ikeFailed ? "error" : "");
        if (ikeFailed) LimooConnectionMemory.clearPending(context);
    }

    private static boolean isIkeActive(Context context) {
        VpnManager manager = context.getSystemService(VpnManager.class);
        if (manager == null) return false;
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                android.net.VpnProfileState state = manager.getProvisionedVpnProfileState();
                return state != null && (state.getState() == android.net.VpnProfileState.STATE_CONNECTED ||
                        state.getState() == android.net.VpnProfileState.STATE_CONNECTING);
            } catch (Exception ignored) { return false; }
        }
        String detail = LimooConnectionShortcut.detail(context);
        android.net.ConnectivityManager connectivity = context.getSystemService(android.net.ConnectivityManager.class);
        android.net.Network network = connectivity == null ? null : connectivity.getActiveNetwork();
        android.net.NetworkCapabilities caps = network == null ? null : connectivity.getNetworkCapabilities(network);
        return "ikev2".equals(detail) && caps != null && caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN);
    }

    private static void disconnect(Context context, String detail) {
        LimooConnectionMemory.setDesired(context, false);
        if ("ocserv".equals(detail)) {
            Intent stop = new Intent(context, OpenVpnService.class).setAction(OpenVpnService.ACTION_STOP_LIMOO);
            context.startService(stop);
        } else {
            VpnManager manager = context.getSystemService(VpnManager.class);
            if (manager != null) manager.stopProvisionedVpnProfile();
        }
        LimooConnectionShortcut.publish(context, LimooConnectionShortcut.DISCONNECTED, "");
    }

    private static JSONObject findServer(String protocol, String host) {
        if (host == null || host.isEmpty()) return null;
        if (!"ikev2".equals(protocol) && !"ocserv".equals(protocol)) return null;
        JSONArray servers = LimooSession.servers(protocol);
        for (int i = 0; i < servers.length(); i++) {
            JSONObject server = servers.optJSONObject(i);
            if (server != null && host.equalsIgnoreCase(server.optString("host", ""))) return server;
        }
        return null;
    }

    private static JSONObject chooseReachable(JSONArray servers) {
        JSONObject first = servers.optJSONObject(0);
        for (int i = 0; i < servers.length(); i++) {
            JSONObject candidate = servers.optJSONObject(i);
            if (candidate == null) continue;
            String host = candidate.optString("host", "");
            if (host.isEmpty()) continue;
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(host, 8443), 1100);
                return candidate;
            } catch (Exception ignored) { }
        }
        return first;
    }

    private static void connectIke(TileService context, JSONObject account, JSONObject server) throws Exception {
        VpnManager manager = context.getSystemService(VpnManager.class);
        if (manager == null || Build.VERSION.SDK_INT < 30) throw new IllegalStateException("اتصال IKEv2 روی این نسخهٔ اندروید در دسترس نیست.");
        byte[] ca = LimooSession.getBytes("/api/portal/ca");
        X509Certificate certificate = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(ca));
        String host = server.getString("host");
        String username = account.optString("username", LimooSession.username());
        if (username.isEmpty() || LimooSession.password().isEmpty())
            throw new IllegalStateException("نشست حسابت کامل نیست؛ دوباره وارد برنامه شو.");
        Ikev2VpnProfile profile = new Ikev2VpnProfile.Builder(host, username)
                .setAuthUsernamePassword(username, LimooSession.password(), certificate)
                .setBypassable(false).setMetered(false).build();
        Intent consent = manager.provisionVpnProfile(profile);
        if (consent != null) {
            open(context, true, null);
            return;
        }
        LimooConnectionMemory.markPending(context, "ikev2", host);
        LimooConnectionMemory.setDesired(context, true);
        manager.startProvisionedVpnProfileSession();
        LimooConnectionShortcut.publish(context, LimooConnectionShortcut.CONNECTING, "ikev2");
    }

    private static void connectOpenConnect(TileService context, JSONObject account, JSONObject server) throws Exception {
        if (VpnService.prepare(context) != null) {
            open(context, true, null);
            return;
        }
        String url = server.getString("url");
        String host = server.optString("host", url);
        String username = account.optString("username", LimooSession.username());
        if (username.isEmpty() || LimooSession.password().isEmpty())
            throw new IllegalStateException("نشست حسابت کامل نیست؛ دوباره وارد برنامه شو.");
        VpnProfile profile = null;
        for (VpnProfile existing : ProfileManager.getProfiles()) {
            if (url.equals(existing.mPrefs.getString("server_address", ""))) { profile = existing; break; }
        }
        if (profile == null) profile = ProfileManager.create(url);
        profile.mPrefs.edit().putString("profile_name", "Limoo VPN · " + host)
                .putBoolean("disable_username_caching", true).apply();
        AuthFormHandler.setOneShotCredentials(username, LimooSession.password());
        Intent start = new Intent(context, OpenVpnService.class).putExtra(OpenVpnService.EXTRA_UUID, profile.getUUIDString());
        LimooConnectionMemory.markPending(context, "ocserv", host);
        LimooConnectionMemory.setDesired(context, true);
        ContextCompat.startForegroundService(context, start);
        LimooConnectionShortcut.publish(context, LimooConnectionShortcut.CONNECTING, "ocserv");
    }

    private static void open(TileService tileService, boolean retryToggle, String error) {
        Intent intent = new Intent(tileService, retryToggle ? LimooLoginActivity.class : LimooDashboardActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (retryToggle) intent.setAction(LimooConnectionShortcut.ACTION_QUICK_TOGGLE);
        else {
            intent.setAction(LimooConnectionShortcut.ACTION_SHOW_SHORTCUT_ERROR);
            intent.putExtra(LimooConnectionShortcut.EXTRA_SHORTCUT_ERROR, error);
        }
        MAIN.post(() -> {
            if (Build.VERSION.SDK_INT >= 34) {
                android.app.PendingIntent pending = android.app.PendingIntent.getActivity(tileService,
                        retryToggle ? 702 : 703, intent,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
                tileService.startActivityAndCollapse(pending);
            } else tileService.startActivityAndCollapse(intent);
        });
    }

    private LimooShortcutController() { }
}
