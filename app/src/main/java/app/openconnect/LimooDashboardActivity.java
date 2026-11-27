package app.openconnect;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Ikev2VpnProfile;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.VpnManager;
import android.net.VpnProfileState;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.switchmaterial.SwitchMaterial;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.text.DateFormat;
import java.util.Date;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.openconnect.api.GrantPermissionsActivity;
import app.openconnect.core.OpenConnectManagementThread;
import app.openconnect.core.OpenVpnService;
import app.openconnect.core.ProfileManager;
import app.openconnect.core.VPNConnector;

/** Single-screen account and VPN control surface for the Limoo client. */
public class LimooDashboardActivity extends Activity {
    private static final int IKE_CONSENT = 701;
    private static final int OC_CONSENT = 702;
    private static final long FAILOVER_SECONDS = 15;
    private static final int INK = 0xFF091326;
    private static final int SURFACE = 0xFF13233C;
    private static final int BLUE = 0xFF4E88FF;
    private static final int MINT = 0xFF62E0C0;
    private static final int MUTED = 0xFF9DAFC8;
    private static final int BORDER = 0xFF2A3A53;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExecutorService probeExecutor = Executors.newFixedThreadPool(4);
    private final Handler stateHandler = new Handler(Looper.getMainLooper());
    private final Map<String, ProbeResult> probeResults = new ConcurrentHashMap<>();
    private final List<ServerAttempt> attemptQueue = new ArrayList<>();
    private final Runnable attemptTimeout = this::onAttemptTimeout;
    private final Runnable statePoll = new Runnable() {
        @Override public void run() {
            updateConnectionUi();
            stateHandler.postDelayed(this, 1000);
        }
    };

    private VpnManager vpnManager;
    private VPNConnector openConnect;
    private JSONObject account;
    private Spinner ikeServers;
    private Spinner ocServers;
    private MaterialButton ikeButton;
    private MaterialButton ocButton;
    private MaterialButton refreshButton;
    private SwitchMaterial autoFailoverSwitch;
    private ArrayAdapter<String> ikeServerAdapter;
    private ArrayAdapter<String> ocServerAdapter;
    private TextView ikeProbeText;
    private TextView ocProbeText;
    private TextView connectionTitle;
    private TextView connectionDetail;
    private TextView ikeStateText;
    private TextView ocStateText;
    private View connectionDot;
    private boolean busy;
    private boolean ikeStartRequested;
    private long ikeStartElapsed;
    private int ocState = OpenConnectManagementThread.STATE_DISCONNECTED;
    private String connectionError = "";
    private String pendingOcProfile;
    private boolean autoFailover = true;
    private boolean attemptSequenceActive;
    private boolean waitingForInlineAuth;
    private int attemptIndex = -1;
    private ServerAttempt activeAttempt;
    private long attemptStartedAt;
    private int lastObservedOcState = OpenConnectManagementThread.STATE_DISCONNECTED;

    private static final class ServerAttempt {
        final String protocol;
        final JSONObject server;
        ServerAttempt(String protocol, JSONObject server) {
            this.protocol = protocol;
            this.server = server;
        }
    }

    private static final class ProbeResult {
        final int milliseconds;
        final boolean reachable;
        ProbeResult(int milliseconds, boolean reachable) {
            this.milliseconds = milliseconds;
            this.reachable = reachable;
        }
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DiagnosticReporter.breadcrumb("dashboard_create_start");
        if (!LimooSession.isAuthenticated()) { goLogin(); return; }
        Window window = getWindow();
        window.setStatusBarColor(0xFF102343);
        window.setNavigationBarColor(INK);
        vpnManager = getSystemService(VpnManager.class);
        DiagnosticReporter.breadcrumb("dashboard_vpn_manager_ready");
        autoFailover = getPreferences(MODE_PRIVATE).getBoolean("auto_failover", true);
        account = LimooSession.profile();
        DiagnosticReporter.breadcrumb("dashboard_screen_build_start");
        buildScreen(account);
        DiagnosticReporter.breadcrumb("dashboard_screen_build_done");
    }

    private void buildScreen(JSONObject data) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF102343, INK}));

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(14), dp(16), dp(28));
        scroll.addView(page);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView brandMark = new ImageView(this);
        brandMark.setImageResource(R.drawable.ic_brand_mark);
        brandMark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        brandMark.setPadding(dp(5), dp(5), dp(5), dp(5));
        brandMark.setBackground(roundRect(0xFFEAF1FF, dp(14)));
        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(dp(42), dp(42));
        markParams.setMarginEnd(dp(11));
        header.addView(brandMark, markParams);
        TextView brand = text("Limoo VPN", 19, Color.WHITE, true);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        MaterialButton logout = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        logout.setText("خروج");
        logout.setTextSize(12);
        logout.setMinHeight(dp(44));
        logout.setInsetTop(0);
        logout.setInsetBottom(0);
        logout.setOnClickListener(v -> logout());
        header.addView(logout);
        page.addView(header);
        TextView welcome = text("سلام، " + data.optString("username", LimooSession.username()),
                13, MUTED, false);
        LinearLayout.LayoutParams welcomeParams = new LinearLayout.LayoutParams(-1, -2);
        welcomeParams.topMargin = dp(3);
        page.addView(welcome, welcomeParams);

        MaterialCardView usage = card();
        LinearLayout usageBody = vertical(dp(16));
        usage.addView(usageBody);
        LinearLayout usageHeader = new LinearLayout(this);
        usageHeader.setGravity(Gravity.CENTER_VERTICAL);
        usageHeader.addView(text("مصرف و اعتبار", 14, MUTED, false),
                new LinearLayout.LayoutParams(0, -2, 1));
        refreshButton = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        refreshButton.setText("به‌روزرسانی");
        refreshButton.setTextSize(11);
        refreshButton.setMinHeight(dp(42));
        refreshButton.setInsetTop(0);
        refreshButton.setInsetBottom(0);
        refreshButton.setOnClickListener(v -> refresh());
        usageHeader.addView(refreshButton);
        usageBody.addView(usageHeader);

        long used = Math.max(0, data.optLong("usedBytes", 0));
        long quota = Math.max(0, data.optLong("quotaBytes", 0));
        usageBody.addView(text(gb(used) + " GB  از  " +
                (quota == 0 ? "نامحدود" : gb(quota) + " GB"), 22, Color.WHITE, true));
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgress(quota == 0 ? 0 : (int)Math.min(1000, used * 1000.0 / quota));
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, dp(6));
        progressParams.topMargin = dp(12);
        progressParams.bottomMargin = dp(10);
        usageBody.addView(progress, progressParams);
        usageBody.addView(text(data.optBoolean("enabled") ? "حساب فعاله" : "حساب غیرفعاله",
                12, data.optBoolean("enabled") ? MINT : 0xFFFF8998, true));
        long expires = data.optLong("expiresAt", 0);
        if (expires > 0) {
            usageBody.addView(text("اعتبار تا " + DateFormat.getDateInstance(DateFormat.MEDIUM)
                    .format(new Date(expires * 1000)), 12, MUTED, false));
        }
        LinearLayout.LayoutParams usageParams = new LinearLayout.LayoutParams(-1, -2);
        usageParams.topMargin = dp(18);
        page.addView(usage, usageParams);

        addConnectionStatusCard(page);

        TextView sectionTitle = text("روش اتصال", 17, Color.WHITE, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = dp(22);
        page.addView(sectionTitle, titleParams);
        TextView sectionHint = text("پروتکل و سرورت رو انتخاب کن؛ اتصال از همین صفحه کنترل می‌شه.",
                12, MUTED, false);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, -2);
        hintParams.topMargin = dp(4);
        page.addView(sectionHint, hintParams);

        MaterialCardView failoverCard = card();
        LinearLayout failoverBody = vertical(dp(14));
        failoverCard.addView(failoverBody);
        LinearLayout failoverRow = new LinearLayout(this);
        failoverRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout failoverLabels = new LinearLayout(this);
        failoverLabels.setOrientation(LinearLayout.VERTICAL);
        failoverLabels.addView(text("اتصال خودکار به سرور بعدی", 13, Color.WHITE, true));
        TextView failoverHint = text("هر تلاش تا ۱۵ ثانیه؛ بعد سرور و پروتکل بعدی.", 11, MUTED, false);
        LinearLayout.LayoutParams failoverHintParams = new LinearLayout.LayoutParams(-1, -2);
        failoverHintParams.topMargin = dp(3);
        failoverLabels.addView(failoverHint, failoverHintParams);
        failoverRow.addView(failoverLabels, new LinearLayout.LayoutParams(0, -2, 1));
        autoFailoverSwitch = new SwitchMaterial(this);
        autoFailoverSwitch.setChecked(autoFailover);
        autoFailoverSwitch.setContentDescription("فعال‌کردن تلاش خودکار برای سرورهای بعدی");
        autoFailoverSwitch.setOnCheckedChangeListener((button, checked) -> {
            autoFailover = checked;
            getPreferences(MODE_PRIVATE).edit().putBoolean("auto_failover", checked).apply();
        });
        failoverRow.addView(autoFailoverSwitch);
        failoverBody.addView(failoverRow);
        LinearLayout.LayoutParams failoverParams = new LinearLayout.LayoutParams(-1, -2);
        failoverParams.topMargin = dp(12);
        page.addView(failoverCard, failoverParams);

        JSONArray protocols = data.optJSONArray("protocols");
        boolean hasIke = hasProtocol(protocols, "ikev2") && LimooSession.servers("ikev2").length() > 0;
        boolean hasOc = hasProtocol(protocols, "ocserv") && LimooSession.servers("ocserv").length() > 0;
        if (hasIke) addProtocolCard(page, "IKEv2", "اتصال داخلی اندروید؛ برنامهٔ دیگری لازم نیست.", true);
        if (hasOc) addProtocolCard(page, "OpenConnect", "تونل OpenConnect با ورود امن حساب خودت.", false);
        if (!hasIke && !hasOc) {
            MaterialCardView none = card();
            LinearLayout content = vertical(dp(16));
            none.addView(content);
            content.addView(text("اطلاعات اتصال از پنل کامل دریافت نشد.", 14, Color.WHITE, true));
            content.addView(text("به‌روزرسانی رو بزن. اگر همچنان این پیام رو دیدی، دسترسی پروتکل و دامنهٔ سرور باید در پنل بررسی بشه.",
                    12, MUTED, false));
            LinearLayout.LayoutParams emptyParams = new LinearLayout.LayoutParams(-1, -2);
            emptyParams.topMargin = dp(14);
            page.addView(none, emptyParams);
        }

        TextView systemNote = text("فقط بار اول، اندروید اجازهٔ VPN رو می‌پرسه؛ بعدش به همین صفحه برمی‌گردی.",
                11, MUTED, false);
        systemNote.setGravity(Gravity.CENTER);
        systemNote.setPadding(dp(8), dp(16), dp(8), 0);
        page.addView(systemNote);

        setContentView(scroll);
        for (int i = 0; i < page.getChildCount(); i++) {
            View child = page.getChildAt(i);
            child.setAlpha(0f);
            child.setTranslationY(dp(10));
            child.animate().alpha(1f).translationY(0f).setStartDelay(i * 65L).setDuration(380L).start();
        }
        updateConnectionUi();
        DiagnosticReporter.breadcrumb("dashboard_screen_attached");
        startServerProbes();
        DiagnosticReporter.breadcrumb("server_probes_started");
    }

    private void addConnectionStatusCard(LinearLayout page) {
        MaterialCardView statusCard = card();
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        statusCard.addView(row);

        connectionDot = new View(this);
        connectionDot.setBackground(circle(MUTED));
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotParams.setMargins(0, 0, dp(12), 0);
        row.addView(connectionDot, dotParams);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        connectionTitle = text("اتصال برقرار نیست", 14, Color.WHITE, true);
        connectionDetail = text("یکی از روش‌های اتصال رو انتخاب کن.", 11, MUTED, false);
        labels.addView(connectionTitle);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
        detailParams.topMargin = dp(3);
        labels.addView(connectionDetail, detailParams);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(14);
        page.addView(statusCard, params);
    }

    private void addProtocolCard(LinearLayout page, String title, String subtitle, boolean ike) {
        MaterialCardView protocolCard = card();
        LinearLayout body = vertical(dp(16));
        protocolCard.addView(body);

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        ImageView protocolIcon = new ImageView(this);
        protocolIcon.setImageResource(ike ? R.drawable.ic_security_24 : R.drawable.ic_dns_24);
        protocolIcon.setPadding(dp(9), dp(9), dp(9), dp(9));
        protocolIcon.setBackgroundResource(R.drawable.bg_dashboard_icon_well);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(38), dp(38));
        iconParams.setMarginEnd(dp(11));
        heading.addView(protocolIcon, iconParams);
        heading.addView(text(title, 16, Color.WHITE, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        TextView state = text("آماده", 11, MUTED, true);
        heading.addView(state);
        body.addView(heading);
        if (ike) ikeStateText = state; else ocStateText = state;

        TextView description = text(subtitle, 12, MUTED, false);
        LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(-1, -2);
        descriptionParams.topMargin = dp(4);
        body.addView(description, descriptionParams);

        JSONArray servers = LimooSession.servers(ike ? "ikev2" : "ocserv");
        String[] labels = new String[servers.length()];
        for (int i = 0; i < servers.length(); i++) {
            JSONObject server = servers.optJSONObject(i);
            String serverName = "secondary".equals(server.optString("id")) ? "جایگزین" : "اصلی";
            String country = server.optString("countryName", "");
            String countryCode = server.optString("countryCode", "");
            ProbeResult probe = probeResults.get(server.optString("host"));
            String ping = probe == null ? "در حال سنجش…" :
                    probe.reachable ? probe.milliseconds + " ms" : "پاسخ نداد";
            String location = country.isEmpty() ? serverName : countryFlag(countryCode) + " " + country;
            labels[i] = location + "  ·  " + ping + "  ·  " + server.optString("host");
        }
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, new ArrayList<>(java.util.Arrays.asList(labels))) {
            @Override public View getView(int position, View convertView, android.view.ViewGroup parent) {
                TextView view = (TextView)super.getView(position, convertView, parent);
                view.setTextColor(Color.WHITE);
                view.setTextSize(13);
                view.setGravity(Gravity.CENTER_VERTICAL);
                return view;
            }
            @Override public View getDropDownView(int position, View convertView, android.view.ViewGroup parent) {
                TextView view = (TextView)super.getDropDownView(position, convertView, parent);
                view.setTextColor(Color.WHITE);
                view.setTextSize(13);
                view.setPadding(dp(14), dp(12), dp(14), dp(12));
                view.setBackgroundColor(SURFACE);
                return view;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setContentDescription("انتخاب سرور " + title);
        LinearLayout.LayoutParams spinnerParams = new LinearLayout.LayoutParams(-1, dp(48));
        spinnerParams.topMargin = dp(12);
        body.addView(spinner, spinnerParams);

        TextView probeText = text("پاسخ سرور: در حال سنجش…", 11, MUTED, false);
        LinearLayout.LayoutParams probeParams = new LinearLayout.LayoutParams(-1, -2);
        probeParams.topMargin = dp(4);
        body.addView(probeText, probeParams);

        MaterialButton button = new MaterialButton(this);
        button.setText("اتصال");
        button.setTextSize(14);
        button.setCornerRadius(dp(14));
        button.setMinHeight(dp(50));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-1, dp(50));
        buttonParams.topMargin = dp(10);
        body.addView(button, buttonParams);

        if (ike) {
            ikeServers = spinner;
            ikeServerAdapter = adapter;
            ikeProbeText = probeText;
            ikeButton = button;
            button.setOnClickListener(v -> requestConnect("ikev2",
                    selected(LimooSession.servers("ikev2"), ikeServers)));
        } else {
            ocServers = spinner;
            ocServerAdapter = adapter;
            ocProbeText = probeText;
            ocButton = button;
            button.setOnClickListener(v -> requestConnect("ocserv",
                    selected(LimooSession.servers("ocserv"), ocServers)));
        }
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(12);
        page.addView(protocolCard, cardParams);
    }

    private void requestConnect(String protocol, JSONObject server) {
        if (server == null) { showConnectionError("نشانی سرور در دسترس نیست."); return; }
        if (attemptSequenceActive && activeAttempt != null && activeAttempt.protocol.equals(protocol)) {
            finishAttemptSequence();
            stopActiveAttempt(protocol);
            setConnectionMessage("درخواست اتصال لغو شد.", "", MUTED);
            updateConnectionUi();
            return;
        }
        if ("ikev2".equals(protocol) && isOpenConnectActive()) {
            confirmProtocolSwitch("OpenConnect", "IKEv2", () -> {
                disconnectOpenConnect();
                stateHandler.postDelayed(() -> withDisclosure("ikev2", () -> beginConnectionSequence("ikev2", server)), 500);
            });
            return;
        }
        if ("ocserv".equals(protocol) && isIkeActive()) {
            confirmProtocolSwitch("IKEv2", "OpenConnect", () -> {
                disconnectIke();
                stateHandler.postDelayed(() -> withDisclosure("ocserv", () -> beginConnectionSequence("ocserv", server)), 500);
            });
            return;
        }
        if ("ikev2".equals(protocol) && isIkeConnected()) { disconnectIke(); return; }
        if ("ocserv".equals(protocol) && isOpenConnectConnected()) { disconnectOpenConnect(); return; }
        withDisclosure(protocol, () -> {
            beginConnectionSequence(protocol, server);
        });
    }

    private void beginConnectionSequence(String protocol, JSONObject selectedServer) {
        cancelAttemptTimeout();
        attemptQueue.clear();
        attemptIndex = -1;
        attemptSequenceActive = true;
        waitingForInlineAuth = false;
        addAttempt(protocol, selectedServer);
        if (autoFailover) {
            JSONArray sameProtocol = LimooSession.servers(protocol);
            for (int i = 0; i < sameProtocol.length(); i++) {
                JSONObject candidate = sameProtocol.optJSONObject(i);
                if (!sameEndpoint(candidate, selectedServer)) addAttempt(protocol, candidate);
            }
            String nextProtocol = "ikev2".equals(protocol) ? "ocserv" : "ikev2";
            JSONArray enabled = account == null ? null : account.optJSONArray("protocols");
            if (hasProtocol(enabled, nextProtocol)) {
                JSONArray servers = LimooSession.servers(nextProtocol);
                for (int i = 0; i < servers.length(); i++) addAttempt(nextProtocol, servers.optJSONObject(i));
            }
        }
        startNextAttempt();
    }

    private void addAttempt(String protocol, JSONObject server) {
        if (server == null) return;
        for (ServerAttempt item : attemptQueue) {
            if (item.protocol.equals(protocol) && sameEndpoint(item.server, server)) return;
        }
        attemptQueue.add(new ServerAttempt(protocol, server));
    }

    private boolean sameEndpoint(JSONObject a, JSONObject b) {
        return a != null && b != null && a.optString("host").equalsIgnoreCase(b.optString("host"));
    }

    private void selectServer(ServerAttempt attempt) {
        Spinner spinner = "ikev2".equals(attempt.protocol) ? ikeServers : ocServers;
        JSONArray servers = LimooSession.servers(attempt.protocol);
        if (spinner == null) return;
        for (int i = 0; i < servers.length(); i++) {
            if (sameEndpoint(servers.optJSONObject(i), attempt.server)) {
                spinner.setSelection(i);
                return;
            }
        }
    }

    private void startNextAttempt() {
        cancelAttemptTimeout();
        waitingForInlineAuth = false;
        attemptIndex++;
        if (attemptIndex >= attemptQueue.size()) {
            attemptSequenceActive = false;
            activeAttempt = null;
            showConnectionError("به هیچ‌کدام از سرورها وصل نشدیم. اینترنت گوشی یا وضعیت سرورها رو بررسی کن.");
            return;
        }
        activeAttempt = attemptQueue.get(attemptIndex);
        selectServer(activeAttempt);
        String protocolName = "ikev2".equals(activeAttempt.protocol) ? "IKEv2" : "OpenConnect";
        String host = activeAttempt.server.optString("host");
        setConnectionMessage("تلاش " + (attemptIndex + 1) + " از " + attemptQueue.size() + " · " + protocolName,
                host + " · مهلت هر تلاش ۱۵ ثانیه است.", BLUE);
        Runnable start = () -> {
            if (!attemptSequenceActive || activeAttempt == null) return;
            attemptStartedAt = SystemClock.elapsedRealtime();
            lastObservedOcState = OpenConnectManagementThread.STATE_DISCONNECTED;
            if ("ikev2".equals(activeAttempt.protocol)) connectIke(activeAttempt.server);
            else connectOpenConnect(activeAttempt.server);
        };
        String disclosureKey = "limoo_vpn_disclosure_" + activeAttempt.protocol;
        if (getPreferences(MODE_PRIVATE).getBoolean(disclosureKey, false) || attemptIndex == 0) {
            start.run();
        } else {
            withDisclosure(activeAttempt.protocol, start);
        }
    }

    private void scheduleAttemptTimeout() {
        cancelAttemptTimeout();
        stateHandler.postDelayed(attemptTimeout, FAILOVER_SECONDS * 1000);
    }

    private void cancelAttemptTimeout() {
        stateHandler.removeCallbacks(attemptTimeout);
    }

    private void onAttemptTimeout() {
        if (!attemptSequenceActive || waitingForInlineAuth || activeAttempt == null) return;
        String protocol = activeAttempt.protocol;
        setConnectionMessage("این سرور در ۱۵ ثانیه پاسخ نداد؛ سرور بعدی رو امتحان می‌کنیم.",
                activeAttempt.server.optString("host"), BLUE);
        stopActiveAttempt(protocol);
        stateHandler.postDelayed(this::startNextAttempt, 350);
    }

    private void stopActiveAttempt(String protocol) {
        if ("ikev2".equals(protocol)) disconnectIke();
        else disconnectOpenConnect();
    }

    private void finishAttemptSequence() {
        if (!attemptSequenceActive) return;
        cancelAttemptTimeout();
        attemptSequenceActive = false;
        waitingForInlineAuth = false;
        activeAttempt = null;
    }

    private void confirmProtocolSwitch(String current, String next, Runnable action) {
        new AlertDialog.Builder(this)
                .setTitle("تغییر روش اتصال")
                .setMessage("برای اتصال با " + next + "، اتصال " + current + " قطع می‌شه.")
                .setNegativeButton("لغو", null)
                .setPositiveButton("قطع و ادامه", (dialog, which) -> action.run())
                .show();
    }

    private void withDisclosure(String protocol, Runnable connect) {
        String key = "limoo_vpn_disclosure_" + protocol;
        if (getPreferences(MODE_PRIVATE).getBoolean(key, false)) { connect.run(); return; }
        new AlertDialog.Builder(this)
                .setTitle("دربارهٔ اتصال VPN")
                .setMessage("اندروید ترافیک شبکهٔ گوشی رو از تونل رمزگذاری‌شده به سرور انتخابی LimooVPN می‌فرسته. وضعیت اتصال و کنترل قطع و وصل در همین صفحه می‌مونه.")
                .setNegativeButton("فعلاً نه", (dialog, which) -> {
                    if (attemptSequenceActive) {
                        finishAttemptSequence();
                        setConnectionMessage("اتصال شروع نشد.", "", MUTED);
                    }
                })
                .setPositiveButton("متوجه شدم", (dialog, which) -> {
                    getPreferences(MODE_PRIVATE).edit().putBoolean(key, true).apply();
                    connect.run();
                }).show();
    }

    private void connectIke(JSONObject server) {
        if (busy || !LimooSession.isAuthenticated()) return;
        if (Build.VERSION.SDK_INT < 30) {
            showConnectionError("اتصال داخلی IKEv2 به Android 11 یا جدیدتر نیاز داره.");
            return;
        }
        busy = true;
        connectionError = "";
        ikeStartRequested = true;
        ikeStartElapsed = SystemClock.elapsedRealtime();
        setConnectionMessage("در حال آماده‌سازی اتصال IKEv2…", server.optString("host"), BLUE);
        updateConnectionUi();
        executor.execute(() -> {
            try {
                byte[] ca = LimooSession.getBytes("/api/portal/ca");
                X509Certificate certificate = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(ca));
                String host = server.getString("host");
                Ikev2VpnProfile profile = new Ikev2VpnProfile.Builder(host, host)
                        .setAuthUsernamePassword(LimooSession.username(), LimooSession.password(), certificate)
                        .setBypassable(false)
                        .setMetered(false)
                        .build();
                runOnUiThread(() -> {
                    try {
                        Intent consent = vpnManager.provisionVpnProfile(profile);
                        if (consent == null) startIkeSession();
                        else startActivityForResult(consent, IKE_CONSENT);
                    } catch (Exception e) {
                        busy = false;
                        ikeStartRequested = false;
                        DiagnosticReporter.reportHandled(this, e, "ikev2_profile_error");
                        handleAttemptFailure(message(e));
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    busy = false;
                    ikeStartRequested = false;
                    DiagnosticReporter.reportHandled(this, e, "ikev2_setup_error");
                    handleAttemptFailure(message(e));
                });
            }
        });
    }

    private void startIkeSession() {
        try {
            if (Build.VERSION.SDK_INT >= 33) vpnManager.startProvisionedVpnProfileSession();
            else vpnManager.startProvisionedVpnProfile();
            ikeStartRequested = true;
            ikeStartElapsed = SystemClock.elapsedRealtime();
            connectionError = "";
            setConnectionMessage("درخواست اتصال ارسال شد؛ منتظر پاسخ سروریم.", selectedHost(ikeServers), BLUE);
            scheduleAttemptTimeout();
        } catch (Exception e) {
            ikeStartRequested = false;
            handleAttemptFailure(message(e));
        } finally {
            busy = false;
            updateConnectionUi();
        }
    }

    private void connectOpenConnect(JSONObject server) {
        if (busy || !LimooSession.isAuthenticated()) return;
        try {
            String url = server.getString("url");
            String host = server.optString("host", url);
            app.openconnect.VpnProfile profile = null;
            for (app.openconnect.VpnProfile existing : ProfileManager.getProfiles()) {
                if (url.equals(existing.mPrefs.getString("server_address", ""))) {
                    profile = existing;
                    break;
                }
            }
            if (profile == null) profile = ProfileManager.create(url);
            profile.mPrefs.edit()
                    .putString("profile_name", "Limoo VPN · " + host)
                    .putBoolean("disable_username_caching", true)
                    .apply();
            AuthFormHandler.setOneShotCredentials(LimooSession.username(), LimooSession.password());
            pendingOcProfile = profile.getUUIDString();
            setConnectionMessage("در حال شروع OpenConnect…", host, BLUE);
            Intent prepare = VpnService.prepare(this);
            if (prepare != null) startActivityForResult(prepare, OC_CONSENT);
            else startOpenConnectService();
        } catch (Exception e) {
            AuthFormHandler.clearOneShotCredentials();
            DiagnosticReporter.reportHandled(this, e, "ocserv_profile_error");
            handleAttemptFailure(message(e));
        }
    }

    private void startOpenConnectService() {
        if (pendingOcProfile == null) return;
        try {
            Intent intent = new Intent(this, OpenVpnService.class);
            intent.putExtra(OpenVpnService.EXTRA_UUID, pendingOcProfile);
            ContextCompat.startForegroundService(this, intent);
            connectionError = "";
            pendingOcProfile = null;
            scheduleAttemptTimeout();
            updateConnectionUi();
        } catch (Exception e) {
            AuthFormHandler.clearOneShotCredentials();
            DiagnosticReporter.reportHandled(this, e, "ocserv_start_error");
            handleAttemptFailure(message(e));
        }
    }

    private void handleAttemptFailure(String reason) {
        busy = false;
        if (attemptSequenceActive && activeAttempt != null) {
            connectionError = reason;
            cancelAttemptTimeout();
            stopActiveAttempt(activeAttempt.protocol);
            stateHandler.postDelayed(this::startNextAttempt, 350);
        } else {
            showConnectionError(reason);
        }
    }

    private void disconnectIke() {
        try {
            vpnManager.stopProvisionedVpnProfile();
            ikeStartRequested = false;
            connectionError = "";
            setConnectionMessage("اتصال IKEv2 در حال قطع شدنه.", selectedHost(ikeServers), MUTED);
        } catch (Exception e) {
            showConnectionError(message(e));
        }
        updateConnectionUi();
    }

    private void disconnectOpenConnect() {
        AuthFormHandler.clearOneShotCredentials();
        if (openConnect != null && openConnect.service != null) {
            openConnect.service.stopVPN();
        } else {
            Intent stop = new Intent(this, OpenVpnService.class);
            stop.setAction(OpenVpnService.ACTION_STOP_LIMOO);
            startService(stop);
        }
        connectionError = "";
        updateConnectionUi();
    }

    private void refresh() {
        if (busy) return;
        busy = true;
        refreshButton.setEnabled(false);
        setConnectionMessage("در حال دریافت وضعیت حساب…", "", MUTED);
        executor.execute(() -> {
            try {
                JSONObject data = LimooSession.refresh();
                runOnUiThread(() -> {
                    account = data;
                    buildScreen(data);
                    setConnectionMessage("اطلاعات حساب به‌روز شد.", "", MINT);
                });
            } catch (Exception e) {
                DiagnosticReporter.reportHandled(this, e, "profile_refresh_error");
                runOnUiThread(() -> showConnectionError(message(e)));
            } finally {
                runOnUiThread(() -> {
                    busy = false;
                    if (refreshButton != null) refreshButton.setEnabled(true);
                    updateConnectionUi();
                });
            }
        });
    }

    private void logout() {
        new AlertDialog.Builder(this)
                .setTitle("خروج از حساب")
                .setMessage("از حساب خارج بشیم و اتصال‌های فعال این برنامه رو قطع کنیم؟")
                .setNegativeButton("ادامهٔ کار", null)
                .setPositiveButton("خروج", (dialog, which) -> {
                    disconnectIke();
                    disconnectOpenConnect();
                    try { vpnManager.deleteProvisionedVpnProfile(); } catch (Exception ignored) { }
                    executor.execute(() -> {
                        LimooSession.logout();
                        runOnUiThread(this::goLogin);
                    });
                }).show();
    }

    private int ikeState() {
        if (vpnManager == null) return VpnProfileState.STATE_DISCONNECTED;
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                VpnProfileState state = vpnManager.getProvisionedVpnProfileState();
                if (state != null) return state.getState();
            } catch (Exception ignored) { }
        } else {
            if (isVpnTransportActive() && ocState == OpenConnectManagementThread.STATE_DISCONNECTED) {
                return VpnProfileState.STATE_CONNECTED;
            }
            if (ikeStartRequested && SystemClock.elapsedRealtime() - ikeStartElapsed < 30000) {
                return VpnProfileState.STATE_CONNECTING;
            }
            if (ikeStartRequested) {
                ikeStartRequested = false;
                connectionError = "اندروید در زمان انتظار اتصال IKEv2 رو کامل نکرد. سرور انتخابی و اینترنت گوشی رو بررسی کن.";
            }
        }
        return VpnProfileState.STATE_DISCONNECTED;
    }

    private boolean isVpnTransportActive() {
        try {
            ConnectivityManager manager = getSystemService(ConnectivityManager.class);
            Network network = manager == null ? null : manager.getActiveNetwork();
            NetworkCapabilities caps = network == null ? null : manager.getNetworkCapabilities(network);
            return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
        } catch (Exception ignored) { return false; }
    }

    private boolean isIkeConnected() { return ikeState() == VpnProfileState.STATE_CONNECTED; }
    private boolean isIkeActive() {
        int state = ikeState();
        return state == VpnProfileState.STATE_CONNECTED || state == VpnProfileState.STATE_CONNECTING;
    }
    private boolean isOpenConnectConnected() {
        return ocState == OpenConnectManagementThread.STATE_CONNECTED;
    }
    private boolean isOpenConnectActive() {
        return ocState != OpenConnectManagementThread.STATE_DISCONNECTED;
    }

    private void updateConnectionUi() {
        if (openConnect != null && openConnect.service != null) {
            ocState = openConnect.service.getConnectionState();
            if (ocState == OpenConnectManagementThread.STATE_CONNECTED) {
                AuthFormHandler.clearOneShotCredentials();
            }
        }
        int ike = ikeState();
        boolean ikeConnected = ike == VpnProfileState.STATE_CONNECTED;
        boolean ikeConnecting = ike == VpnProfileState.STATE_CONNECTING;
        boolean ocConnected = isOpenConnectConnected();

        if (attemptSequenceActive && activeAttempt != null) {
            if (ikeConnected || ocConnected) {
                finishAttemptSequence();
            } else if ("ikev2".equals(activeAttempt.protocol) && ike == VpnProfileState.STATE_FAILED) {
                cancelAttemptTimeout();
                stopActiveAttempt("ikev2");
                stateHandler.postDelayed(this::startNextAttempt, 350);
            } else if ("ocserv".equals(activeAttempt.protocol)) {
                if (ocState == OpenConnectManagementThread.STATE_USER_PROMPT) {
                    waitingForInlineAuth = true;
                    cancelAttemptTimeout();
                } else if (waitingForInlineAuth && (ocState == OpenConnectManagementThread.STATE_CONNECTING ||
                        ocState == OpenConnectManagementThread.STATE_AUTHENTICATING ||
                        ocState == OpenConnectManagementThread.STATE_AUTHENTICATED)) {
                    waitingForInlineAuth = false;
                    scheduleAttemptTimeout();
                } else if (waitingForInlineAuth && ocState == OpenConnectManagementThread.STATE_DISCONNECTED &&
                        lastObservedOcState == OpenConnectManagementThread.STATE_USER_PROMPT) {
                    waitingForInlineAuth = false;
                    scheduleAttemptTimeout();
                }
                lastObservedOcState = ocState;
            }
        }

        if (ikeConnected) {
            setConnectionUi("متصل با IKEv2", "سرور " + selectedHost(ikeServers), MINT);
        } else if (ocConnected) {
            setConnectionUi("متصل با OpenConnect", "سرور " + selectedHost(ocServers), MINT);
        } else if (ocState == OpenConnectManagementThread.STATE_USER_PROMPT) {
            setConnectionUi("تکمیل ورود OpenConnect", "فرم ورود همین‌جا باز شده.", BLUE);
        } else if (ikeConnecting || ikeStartRequested) {
            setConnectionUi("در حال اتصال با IKEv2…", "در حال مذاکره با سرور.", BLUE);
        } else if (ocState == OpenConnectManagementThread.STATE_CONNECTING ||
                ocState == OpenConnectManagementThread.STATE_AUTHENTICATING ||
                ocState == OpenConnectManagementThread.STATE_AUTHENTICATED) {
            setConnectionUi("در حال اتصال با OpenConnect…", openConnectStateLabel(ocState), BLUE);
        } else if (ike == VpnProfileState.STATE_FAILED) {
            setConnectionUi("اتصال IKEv2 برقرار نشد", connectionError.isEmpty()
                    ? "سرور یا شبکهٔ گوشی پاسخ نداد." : connectionError, 0xFFFF8998);
        } else if (!connectionError.isEmpty()) {
            setConnectionUi("اتصال برقرار نشد", connectionError, 0xFFFF8998);
        } else {
            setConnectionUi("اتصال برقرار نیست", "روش اتصال و سرورت رو انتخاب کن.", MUTED);
        }

        if (ikeStateText != null) {
            ikeStateText.setText(ikeConnected ? "متصل" : ikeConnecting ? "در حال اتصال" :
                    ike == VpnProfileState.STATE_FAILED ? "خطا" : "آماده");
            ikeStateText.setTextColor(ikeConnected ? MINT : ike == VpnProfileState.STATE_FAILED ? 0xFFFF8998 : MUTED);
        }
        if (ocStateText != null) {
            ocStateText.setText(openConnectStateLabel(ocState));
            ocStateText.setTextColor(ocConnected ? MINT :
                    ocState == OpenConnectManagementThread.STATE_USER_PROMPT ? BLUE : MUTED);
        }
        if (ikeButton != null) {
            ikeButton.setText(ikeConnected || ikeConnecting ? "قطع اتصال" :
                    ocState != OpenConnectManagementThread.STATE_DISCONNECTED ? "جابجایی به IKEv2" : "اتصال IKEv2");
            ikeButton.setEnabled(!busy);
        }
        if (ocButton != null) {
            ocButton.setText(ocState != OpenConnectManagementThread.STATE_DISCONNECTED ? "قطع اتصال" :
                    ikeConnected || ikeConnecting ? "جابجایی به OpenConnect" : "اتصال OpenConnect");
            ocButton.setEnabled(!busy);
        }
        if (refreshButton != null) refreshButton.setEnabled(!busy);
    }

    private String openConnectStateLabel(int state) {
        switch (state) {
            case OpenConnectManagementThread.STATE_AUTHENTICATING: return "احراز هویت";
            case OpenConnectManagementThread.STATE_USER_PROMPT: return "در انتظار ورود";
            case OpenConnectManagementThread.STATE_AUTHENTICATED: return "ورود تأیید شد";
            case OpenConnectManagementThread.STATE_CONNECTING: return "در حال اتصال";
            case OpenConnectManagementThread.STATE_CONNECTED: return "متصل";
            default: return "آماده";
        }
    }

    private void startServerProbes() {
        Set<String> hosts = new HashSet<>();
        for (String protocol : new String[]{"ikev2", "ocserv"}) {
            JSONArray servers = LimooSession.servers(protocol);
            for (int i = 0; i < servers.length(); i++) {
                JSONObject server = servers.optJSONObject(i);
                if (server != null && !server.optString("host").isEmpty()) {
                    hosts.add(server.optString("host"));
                }
            }
        }
        for (String host : hosts) {
            if (probeResults.containsKey(host)) continue;
            probeExecutor.execute(() -> {
                long startedAt = SystemClock.elapsedRealtime();
                boolean reachable = false;
                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress(host, 8443), 2500);
                    reachable = true;
                } catch (Exception ignored) { }
                int elapsed = (int)(SystemClock.elapsedRealtime() - startedAt);
                probeResults.put(host, new ProbeResult(elapsed, reachable));
                runOnUiThread(this::refreshServerProbeLabels);
            });
        }
    }

    private void refreshServerProbeLabels() {
        updateServerAdapter(ikeServerAdapter, LimooSession.servers("ikev2"));
        updateServerAdapter(ocServerAdapter, LimooSession.servers("ocserv"));
        updateProbeText(ikeProbeText, ikeServers);
        updateProbeText(ocProbeText, ocServers);
    }

    private void updateServerAdapter(ArrayAdapter<String> adapter, JSONArray servers) {
        if (adapter == null) return;
        adapter.clear();
        for (int i = 0; i < servers.length(); i++) {
            JSONObject server = servers.optJSONObject(i);
            if (server == null) continue;
            String host = server.optString("host", "");
            String name = "secondary".equals(server.optString("id")) ? "جایگزین" : "اصلی";
            String country = server.optString("countryName", "");
            String location = country.isEmpty() ? name : countryFlag(server.optString("countryCode")) + " " + country;
            ProbeResult probe = probeResults.get(host);
            String ping = probe == null ? "در حال سنجش…" : probe.reachable
                    ? probe.milliseconds + " ms" : "پاسخ نداد";
            adapter.add(location + "  ·  " + ping + "  ·  " + host);
        }
        adapter.notifyDataSetChanged();
    }

    private void updateProbeText(TextView target, Spinner spinner) {
        if (target == null || spinner == null) return;
        JSONObject server = selected(LimooSession.servers(spinner == ocServers ? "ocserv" : "ikev2"), spinner);
        if (server == null) return;
        ProbeResult probe = probeResults.get(server.optString("host"));
        if (probe == null) target.setText("پاسخ سرور: در حال سنجش…");
        else if (probe.reachable) target.setText("پاسخ تقریبی سرور: " + probe.milliseconds + " ms");
        else target.setText("سرویس سنجش روی این سرور پاسخ نداد؛ ممکنه خود پروتکل همچنان در دسترس باشه.");
    }

    private String countryFlag(String code) {
        if (code == null || code.length() != 2) return "";
        String upper = code.toUpperCase(Locale.ROOT);
        int first = 0x1F1E6 + upper.charAt(0) - 'A';
        int second = 0x1F1E6 + upper.charAt(1) - 'A';
        return new String(Character.toChars(first)) + new String(Character.toChars(second));
    }

    private void setConnectionUi(String title, String detail, int color) {
        if (connectionTitle != null) connectionTitle.setText(title);
        if (connectionDetail != null) connectionDetail.setText(detail == null ? "" : detail);
        if (connectionDot != null) connectionDot.setBackground(circle(color));
    }

    private void setConnectionMessage(String text, String host, int color) {
        connectionError = "";
        setConnectionUi(text, host == null || host.isEmpty() ? "" : host, color);
    }

    private void showConnectionError(String text) {
        connectionError = text == null || text.isEmpty() ? "اتصال ناموفق بود؛ دوباره تلاش کن." : text;
        setConnectionUi("اتصال برقرار نشد", connectionError, 0xFFFF8998);
        busy = false;
        updateConnectionUi();
    }

    private void bindOpenConnect() {
        if (openConnect != null) return;
        DiagnosticReporter.breadcrumb("openconnect_bind_start");
        openConnect = new VPNConnector(this, true) {
            @Override public void onUpdate(OpenVpnService service) {
                DiagnosticReporter.breadcrumb("openconnect_service_connected");
                service.startActiveDialog(LimooDashboardActivity.this);
                ocState = service.getConnectionState();
                updateConnectionUi();
            }
        };
    }

    private void goLogin() {
        startActivity(new Intent(this, LimooLoginActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
    }

    private boolean hasProtocol(JSONArray list, String value) {
        if (list == null) return false;
        for (int i = 0; i < list.length(); i++) if (value.equals(list.optString(i))) return true;
        return false;
    }

    private JSONObject selected(JSONArray items, Spinner spinner) {
        int index = spinner == null ? 0 : Math.max(0, spinner.getSelectedItemPosition());
        return items.optJSONObject(index);
    }

    private String selectedHost(Spinner spinner) {
        JSONArray items = LimooSession.servers(spinner == ocServers ? "ocserv" : "ikev2");
        JSONObject server = selected(items, spinner);
        return server == null ? "" : server.optString("host", "");
    }

    private void setBusy(boolean value) {
        busy = value;
        if (refreshButton != null) refreshButton.setEnabled(!value);
        if (ikeButton != null) ikeButton.setEnabled(!value);
        if (ocButton != null) ocButton.setEnabled(!value);
    }

    private String message(Exception e) {
        return e.getMessage() == null ? "اتصال ناموفق بود؛ دوباره تلاش کن." : e.getMessage();
    }

    private MaterialCardView card() {
        MaterialCardView view = new MaterialCardView(this);
        view.setCardBackgroundColor(SURFACE);
        view.setStrokeColor(BORDER);
        view.setStrokeWidth(dp(1));
        view.setRadius(dp(18));
        view.setCardElevation(dp(1));
        return view;
    }

    private LinearLayout vertical(int padding) {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(padding, padding, padding, padding);
        return view;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        view.setIncludeFontPadding(true);
        if (bold) view.setTypeface(null, Typeface.BOLD);
        return view;
    }

    private GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    private GradientDrawable roundRect(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private String gb(long bytes) { return String.format(Locale.US, "%.1f", bytes / 1_000_000_000.0); }
    private int dp(float value) { return (int)(value * getResources().getDisplayMetrics().density + .5f); }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == IKE_CONSENT) {
            if (resultCode == RESULT_OK) startIkeSession();
            else {
                ikeStartRequested = false;
                finishAttemptSequence();
                showConnectionError("اجازهٔ اتصال IKEv2 داده نشد.");
            }
        } else if (requestCode == OC_CONSENT) {
            if (resultCode == RESULT_OK) startOpenConnectService();
            else {
                pendingOcProfile = null;
                AuthFormHandler.clearOneShotCredentials();
                finishAttemptSequence();
                showConnectionError("اجازهٔ اتصال VPN داده نشد.");
            }
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (!LimooSession.isAuthenticated()) { goLogin(); return; }
        bindOpenConnect();
        stateHandler.removeCallbacks(statePoll);
        stateHandler.post(statePoll);
    }

    @Override protected void onPause() {
        stateHandler.removeCallbacks(statePoll);
        if (openConnect != null) {
            openConnect.stopActiveDialog();
            openConnect.unbind();
            openConnect = null;
        }
        super.onPause();
    }

    @Override protected void onDestroy() {
        stateHandler.removeCallbacks(statePoll);
        cancelAttemptTimeout();
        executor.shutdownNow();
        probeExecutor.shutdownNow();
        super.onDestroy();
    }
}
