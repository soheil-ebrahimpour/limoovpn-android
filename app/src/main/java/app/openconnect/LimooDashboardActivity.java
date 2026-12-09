package app.openconnect;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.StatusBarManager;
import android.content.Intent;
import android.content.ComponentName;
import android.net.Uri;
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
import android.animation.ObjectAnimator;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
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
    private static final int RECEIPT_PICKER = 703;
    private static final long FAILOVER_SECONDS = 15;
    private static final int INK = LimooGlass.INK;
    private static final int SURFACE = LimooGlass.GLASS;
    private static final int BLUE = LimooGlass.BLUE;
    private static final int MINT = LimooGlass.MINT;
    private static final int MUTED = LimooGlass.MUTED;
    private static final int BORDER = LimooGlass.EDGE;
    private static final int TAB_CONNECT = 1101;
    private static final int TAB_ACCOUNT = 1102;
    private static final int TAB_PURCHASE = 1103;
    private static final int TAB_SETTINGS = 1104;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExecutorService probeExecutor = Executors.newFixedThreadPool(4);
    private final Handler stateHandler = new Handler(Looper.getMainLooper());
    private final Map<String, ProbeResult> probeResults = new ConcurrentHashMap<>();
    private final List<ServerAttempt> attemptQueue = new ArrayList<>();
    private final Runnable attemptTimeout = this::onAttemptTimeout;
    private final Runnable reconnectRunnable = this::attemptAutoReconnect;
    private final Runnable statePoll = new Runnable() {
        @Override public void run() {
            updateConnectionUi();
            stateHandler.postDelayed(this, 1000);
        }
    };
    /**
     * Drives the "working" motion by hand instead of with ValueAnimator: some phones ship with
     * animator duration scale at 0 (battery/accessibility tweaks), which freezes every animator.
     * A plain frame loop keeps the connector visibly alive on those devices too.
     */
    private final Runnable busyPulse = new Runnable() {
        @Override public void run() {
            if (connectionBusyRing == null || connectionBusyRing.getVisibility() != View.VISIBLE) return;
            long now = SystemClock.uptimeMillis();
            connectionBusyRing.setRotation((now % 1400L) / 1400f * 360f);
            float breath = (float)Math.sin((now % 1800L) / 1800f * 2.0 * Math.PI);
            if (connectButton != null) {
                float scale = 1f + 0.045f * breath;
                connectButton.setScaleX(scale);
                connectButton.setScaleY(scale);
            }
            if (connectionRing != null) connectionRing.setAlpha(0.55f + 0.45f * (0.5f + 0.5f * breath));
            stateHandler.postDelayed(this, 16);
        }
    };

    private VpnManager vpnManager;
    private VPNConnector openConnect;
    private JSONObject account;
    private LinearLayout countryGrid;
    private int selectedCountryIndex;
    private boolean countryCardsLocked;
    private String renderedCountryHost = "";
    private MaterialButton countryConnectButton;
    private final List<JSONObject> countryEndpoints = new ArrayList<>();
    private JSONObject pendingCountryEndpoint;
    private String attemptOrigin = "auto";
    private String preferredProtocol = "ikev2";
    private String preferredHost = "";
    private ScrollView dashboardScroll;
    private FrameLayout tabContent;
    private BottomNavigationView bottomNavigation;
    private LinearLayout protocolSection;
    private MaterialButton connectButton;
    private TextView connectionActionLabel;
    private View connectionBusyRing;
    private MaterialButton autoModeButton;
    private MaterialButton manualModeButton;
    private MaterialCardView failoverCard;
    private TextView usageValue;
    private ProgressBar usageProgress;
    private TextView accountStateText;
    private TextView expiryText;
    private MaterialButton refreshButton;
    private SwitchMaterial autoFailoverSwitch;
    private SwitchMaterial autoReconnectSwitch;
    private TextView connectionTitle;
    private TextView connectionDetail;
    private TextView connectionCountry;
    private TextView connectionDuration;
    private View connectionRing;
    private ImageView connectionPowerIcon;
    private TextView dashboardUsageSummary;
    private TextView speedResult;
    private MaterialButton speedTestButton;
    private View connectionDot;
    private boolean busy;
    private boolean ikeStartRequested;
    private long ikeStartElapsed;
    private int ocState = OpenConnectManagementThread.STATE_DISCONNECTED;
    private String connectionError = "";
    private String pendingOcProfile;
    private boolean autoFailover = true;
    private boolean autoReconnect = true;
    private boolean desiredConnection;
    private boolean hadConnection;
    private int reconnectAttempts;
    private boolean reconnectScheduled;
    private long reconnectAtElapsed;
    private String lastConnectedProtocol = "";
    private String lastConnectedHost = "";
    private boolean manualMode;
    private boolean accountCheckInFlight;
    private boolean accountStatusVerified = true;
    private long lastAccountCheckElapsed;
    private long connectUiStartedAt;
    private boolean connectAfterAccountCheck;
    private boolean attemptSequenceActive;
    private boolean waitingForInlineAuth;
    /** Set while the current attempt is being torn down so UI callbacks cannot re-trigger it. */
    private boolean attemptFailureHandled;
    private int attemptIndex = -1;
    private ServerAttempt activeAttempt;
    private long attemptStartedAt;
    private int lastObservedOcState = OpenConnectManagementThread.STATE_DISCONNECTED;
    private long connectedSinceWallClock;
    private boolean speedTestRunning;
    private boolean englishUi;
    private BottomSheetDialog purchaseSheet;
    private LinearLayout purchaseSheetBody;
    private String purchaseType = "renewal";
    private String purchaseMethod = "card";
    private long selectedPurchasePlan = -1;
    private Uri selectedReceipt;
    private JSONObject paymentInfo;
    private JSONObject paymentQuote;
    private boolean purchaseSubmitting;
    private boolean quickTogglePending;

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
        quickTogglePending = LimooConnectionShortcut.isQuickToggle(getIntent());
        DiagnosticReporter.breadcrumb("dashboard_create_start");
        if (!LimooSession.isAuthenticated()) { goLogin(); return; }
        englishUi = LimooUi.isEnglish(this);
        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) window.setNavigationBarContrastEnforced(false);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(window, window.getDecorView());
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(false);
        vpnManager = getSystemService(VpnManager.class);
        DiagnosticReporter.breadcrumb("dashboard_vpn_manager_ready");
        autoFailover = getPreferences(MODE_PRIVATE).getBoolean("auto_failover", true);
        autoReconnect = getPreferences(MODE_PRIVATE).getBoolean("auto_reconnect", true);
        desiredConnection = LimooConnectionMemory.desired(this,
                getPreferences(MODE_PRIVATE).getBoolean("desired_connection", false));
        lastConnectedProtocol = LimooConnectionMemory.protocol(this);
        lastConnectedHost = LimooConnectionMemory.host(this);
        if (lastConnectedProtocol.isEmpty() || lastConnectedHost.isEmpty()) {
            // One-time migration from the pre-1.19.3 preference file.
            lastConnectedProtocol = getPreferences(MODE_PRIVATE).getString("last_connected_protocol", "");
            lastConnectedHost = getPreferences(MODE_PRIVATE).getString("last_connected_host", "");
            if (!lastConnectedProtocol.isEmpty() && !lastConnectedHost.isEmpty()) {
                LimooConnectionMemory.remember(this, lastConnectedProtocol, lastConnectedHost);
            }
        }
        preferredProtocol = lastConnectedProtocol.isEmpty() ? "ikev2" : lastConnectedProtocol;
        preferredHost = lastConnectedHost;
        manualMode = getPreferences(MODE_PRIVATE).getBoolean("manual_connection_mode", false);
        account = LimooSession.profile();
        lastAccountCheckElapsed = SystemClock.elapsedRealtime();
        DiagnosticReporter.breadcrumb("dashboard_screen_build_start");
        buildScreen(account);
        DiagnosticReporter.breadcrumb("dashboard_screen_build_done");
        String shortcutError = getIntent().getStringExtra(LimooConnectionShortcut.EXTRA_SHORTCUT_ERROR);
        if (LimooConnectionShortcut.ACTION_SHOW_SHORTCUT_ERROR.equals(getIntent().getAction()) && shortcutError != null) {
            showConnectionError(shortcutError);
        }
    }

    private void buildScreen(JSONObject data) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(englishUi ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        root.setBackground(LimooGlass.backdrop(this));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(8), dp(16), dp(8));
        LinearLayout brandGroup = new LinearLayout(this);
        brandGroup.setGravity(Gravity.CENTER_VERTICAL);
        brandGroup.setLayoutDirection(englishUi ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        ImageView brandMark = new ImageView(this);
        brandMark.setImageResource(R.drawable.ic_brand_mark_legacy);
        brandMark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        brandMark.setPadding(dp(5), dp(5), dp(5), dp(5));
        brandMark.setBackground(LimooGlass.glass(this, 14, 0xEAF1FF, 0xD9E7FF, 0x66FFFFFF));
        brandMark.setElevation(dp(3));
        brandMark.setContentDescription("LIMOO VPN logo");
        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(dp(42), dp(42));
        markParams.setMarginEnd(dp(10));
        brandGroup.addView(brandMark, markParams);
        LinearLayout brandCopy = vertical(0);
        brandCopy.addView(text("LIMOO VPN", 17, Color.WHITE, true));
        brandCopy.addView(text(data.optString("username", LimooSession.username()), 12, MUTED, false));
        brandCopy.setGravity(englishUi ? Gravity.START : Gravity.END);
        brandGroup.addView(brandCopy, new LinearLayout.LayoutParams(-2, -2));
        header.addView(brandGroup, new LinearLayout.LayoutParams(-2, -2));
        header.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        LinearLayout languageToggle = new LinearLayout(this);
        languageToggle.setOrientation(LinearLayout.HORIZONTAL);
        languageToggle.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        languageToggle.setGravity(Gravity.CENTER);
        languageToggle.setPadding(dp(12), 0, dp(12), 0);
        languageToggle.setBackground(LimooGlass.glassPill(this, 0x1FFFFFFF));
        languageToggle.setClickable(true);
        languageToggle.setFocusable(true);
        languageToggle.setContentDescription(englishUi ? "Switch language to Persian" : "تغییر زبان به انگلیسی");
        ImageView languageIcon = new ImageView(this);
        languageIcon.setImageResource(R.drawable.ic_language_24);
        languageIcon.setColorFilter(MINT);
        LinearLayout.LayoutParams languageIconParams = new LinearLayout.LayoutParams(dp(18), dp(18));
        languageIconParams.setMarginEnd(dp(6));
        languageToggle.addView(languageIcon, languageIconParams);
        TextView languageLabel = text("EN / فا", 11, MINT, true);
        languageLabel.setTextDirection(View.TEXT_DIRECTION_LTR);
        languageToggle.addView(languageLabel);
        LinearLayout.LayoutParams languageParams = new LinearLayout.LayoutParams(-2, dp(40));
        languageParams.setMarginStart(dp(8));
        header.addView(languageToggle, languageParams);
        languageToggle.setOnClickListener(v -> {
            int selectedTab = bottomNavigation == null ? TAB_CONNECT : bottomNavigation.getSelectedItemId();
            LimooUi.setEnglish(this, !englishUi);
            englishUi = !englishUi;
            buildScreen(account);
            bottomNavigation.setSelectedItemId(selectedTab);
        });
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        tabContent = new FrameLayout(this);
        LinearLayout.LayoutParams contentParams = new LinearLayout.LayoutParams(-1, 0, 1);
        root.addView(tabContent, contentParams);

        LinearLayout connectPage = vertical(0);
        connectPage.setPadding(dp(16), dp(16), dp(16), dp(24));
        connectPage.addView(text("اتصال امن و ساده", 23, Color.WHITE, true));
        MaterialCardView accountStrip = card();
        LinearLayout accountStripBody = vertical(dp(12));
        accountStrip.addView(accountStripBody);
        dashboardUsageSummary = text("وضعیت حساب در حال بارگذاری…", 13, MUTED, true);
        accountStripBody.addView(dashboardUsageSummary);
        LinearLayout.LayoutParams accountStripParams = new LinearLayout.LayoutParams(-1, -2);
        accountStripParams.topMargin = dp(14);
        connectPage.addView(accountStrip, accountStripParams);
        addConnectionStatusCard(connectPage);
        addConnectionModeSelector(connectPage);

        failoverCard = buildFailoverCard();
        LinearLayout.LayoutParams failoverParams = new LinearLayout.LayoutParams(-1, -2);
        failoverParams.topMargin = dp(12);
        connectPage.addView(failoverCard, failoverParams);
        MaterialCardView reconnectCard = buildReconnectCard();
        LinearLayout.LayoutParams reconnectParams = new LinearLayout.LayoutParams(-1, -2);
        reconnectParams.topMargin = dp(12);
        connectPage.addView(reconnectCard, reconnectParams);
        JSONArray protocols = data.optJSONArray("protocols");
        protocolSection = new LinearLayout(this);
        protocolSection.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams protocolSectionParams = new LinearLayout.LayoutParams(-1, -2);
        protocolSectionParams.topMargin = dp(12);
        connectPage.addView(protocolSection, protocolSectionParams);
        List<JSONObject> destinations = canonicalEndpoints(protocols);
        if (!destinations.isEmpty()) addCountryCard(protocolSection, destinations);
        else {
            MaterialCardView none = card();
            LinearLayout content = vertical(dp(16));
            none.addView(content);
            content.addView(text(LimooUi.text(this, "سروری برای اتصال پیدا نشد."), 14, Color.WHITE, true));
            content.addView(text("به‌روزرسانی کن.",
                    12, MUTED, false));
            LinearLayout.LayoutParams emptyParams = new LinearLayout.LayoutParams(-1, -2);
            emptyParams.topMargin = dp(14);
            protocolSection.addView(none, emptyParams);
        }
        ScrollView connectScroll = wrapPage(connectPage);
        dashboardScroll = connectScroll;

        LinearLayout accountPage = vertical(dp(16));
        accountPage.addView(text("حساب و مصرف", 21, Color.WHITE, true));
        MaterialCardView usage = buildUsageCard(data);
        LinearLayout.LayoutParams usageParams = new LinearLayout.LayoutParams(-1, -2);
        usageParams.topMargin = dp(14);
        accountPage.addView(usage, usageParams);
        LinearLayout accountActions = new LinearLayout(this);
        accountActions.setOrientation(LinearLayout.HORIZONTAL);
        accountActions.setLayoutDirection(englishUi ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        MaterialButton renewButton = primaryButton(LimooUi.text(this, "تمدید حساب"));
        MaterialButton topupButton = secondaryButton("خرید حجم اضافه");
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(0, dp(54), 1);
        accountActions.addView(renewButton, actionParams);
        LinearLayout.LayoutParams secondActionParams = new LinearLayout.LayoutParams(0, dp(54), 1);
        secondActionParams.setMarginStart(dp(10));
        accountActions.addView(topupButton, secondActionParams);
        LinearLayout.LayoutParams accountActionsParams = new LinearLayout.LayoutParams(-1, -2);
        accountActionsParams.topMargin = dp(12);
        accountPage.addView(accountActions, accountActionsParams);
        renewButton.setOnClickListener(v -> showPurchaseSheet("renewal"));
        topupButton.setOnClickListener(v -> showPurchaseSheet("topup"));
        MaterialButton portalButton = secondaryButton("مدیریت اشتراک در پنل کاربری");
        LinearLayout.LayoutParams portalParams = new LinearLayout.LayoutParams(-1, -2);
        portalParams.topMargin = dp(10);
        accountPage.addView(portalButton, portalParams);
        portalButton.setOnClickListener(v -> openPortal());
        addRecentRequests(accountPage, data.optJSONArray("renewals"));

        LinearLayout purchasePage = buildPurchasePage(data);
        addSpeedTestCard(connectPage);

        LinearLayout settingsPage = vertical(dp(16));
        settingsPage.addView(text("تنظیمات", 21, Color.WHITE, true));
        settingsPage.addView(text("رفتار اتصال و به‌روزرسانی برنامه", 13, MUTED, false));
        MaterialCardView updateCard = card();
        LinearLayout updateBody = vertical(dp(16));
        updateCard.addView(updateBody);
        updateBody.addView(text("به‌روزرسانی برنامه", 15, Color.WHITE, true));
        updateBody.addView(text("نسخهٔ فعلی " + BuildConfig.VERSION_NAME, 12, MUTED, false));
        updateBody.addView(text("نسخهٔ جدید از صفحهٔ انتشار دریافت می‌شه؛ نصب نسخهٔ خارج از فروشگاه با تأیید اندروید انجام می‌شه.",
                12, MUTED, false));
        MaterialButton updateButton = secondaryButton("بررسی به‌روزرسانی");
        LinearLayout.LayoutParams updateButtonParams = new LinearLayout.LayoutParams(-1, -2);
        updateButtonParams.topMargin = dp(12);
        updateBody.addView(updateButton, updateButtonParams);
        updateButton.setOnClickListener(v -> app.openconnect.update.GitHubUpdateChecker.checkManually(this));
        LinearLayout.LayoutParams updateCardParams = new LinearLayout.LayoutParams(-1, -2);
        updateCardParams.topMargin = dp(16);
        settingsPage.addView(updateCard, updateCardParams);

        MaterialCardView bypassCard = card();
        LinearLayout bypassBody = vertical(dp(16));
        bypassCard.addView(bypassBody);
        LinearLayout bypassRow = new LinearLayout(this);
        bypassRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout bypassLabels = vertical(0);
        bypassLabels.addView(text("دور زدن محدودیت برای سایت‌های ایرانی", 15, Color.WHITE, true));
        TextView bypassHint = text("سایت‌ها و سرویس‌های ایرانی مستقیم و بدون تونل باز می‌شوند. تغییرش بعد از اتصال مجدد اعمال می‌شود.",
                12, MUTED, false);
        LinearLayout.LayoutParams bypassHintParams = new LinearLayout.LayoutParams(-1, -2);
        bypassHintParams.topMargin = dp(4);
        bypassLabels.addView(bypassHint, bypassHintParams);
        bypassRow.addView(bypassLabels, new LinearLayout.LayoutParams(0, -2, 1));
        SwitchMaterial bypassSwitch = new SwitchMaterial(this);
        bypassSwitch.setChecked(PreferenceManager.getDefaultSharedPreferences(this).getBoolean("bypass_iran", true));
        bypassSwitch.setContentDescription(LimooUi.text(this, "فعال‌کردن دور زدن محدودیت برای سایت‌های ایرانی"));
        bypassSwitch.setOnCheckedChangeListener((button, checked) ->
                PreferenceManager.getDefaultSharedPreferences(this).edit().putBoolean("bypass_iran", checked).apply());
        LinearLayout.LayoutParams bypassSwitchParams = new LinearLayout.LayoutParams(-2, -2);
        bypassSwitchParams.setMarginStart(dp(8));
        bypassRow.addView(bypassSwitch, bypassSwitchParams);
        bypassBody.addView(bypassRow);
        LinearLayout.LayoutParams bypassCardParams = new LinearLayout.LayoutParams(-1, -2);
        bypassCardParams.topMargin = dp(12);
        settingsPage.addView(bypassCard, bypassCardParams);
        MaterialButton tileButton = secondaryButton("افزودن کاشی اتصال به تنظیمات سریع");
        LinearLayout.LayoutParams tileButtonParams = new LinearLayout.LayoutParams(-1, -2);
        tileButtonParams.topMargin = dp(12);
        settingsPage.addView(tileButton, tileButtonParams);
        tileButton.setOnClickListener(v -> requestQuickSettingsTile());
        MaterialButton logout = secondaryButton("خروج از حساب");
        LinearLayout.LayoutParams logoutParams = new LinearLayout.LayoutParams(-1, -2);
        logoutParams.topMargin = dp(12);
        settingsPage.addView(logout, logoutParams);
        logout.setOnClickListener(v -> logout());

        addTabPage(connectScroll);
        addTabPage(wrapPage(accountPage));
        addTabPage(wrapPage(purchasePage));
        addTabPage(wrapPage(settingsPage));
        setupBottomNavigation();
        LinearLayout.LayoutParams navigationParams = new LinearLayout.LayoutParams(-1, -2);
        navigationParams.setMargins(dp(12), 0, dp(12), dp(10));
        root.addView(bottomNavigation, navigationParams);
        applyEdgeInsets(root, header);
        setContentView(root);
        bottomNavigation.setSelectedItemId(TAB_CONNECT);

        updateConnectionModeUi();
        updateConnectionUi();
        DiagnosticReporter.breadcrumb("dashboard_screen_attached");
        startServerProbes();
        DiagnosticReporter.breadcrumb("server_probes_started");
    }

    private LinearLayout buildPurchasePage(JSONObject data) {
        LinearLayout page = vertical(dp(16));
        page.addView(text("تمدید و خرید حجم", 22, Color.WHITE, true));
        page.addView(text("برای همین حساب درخواست بفرست؛ بعد از پرداخت، عکس رسید رو همین‌جا ارسال کن.",
                13, MUTED, false));
        boolean pending = hasPendingRequest(data.optJSONArray("renewals"));
        if (pending) {
            MaterialCardView pendingCard = card();
            LimooGlass.card(pendingCard, this, 26, 0x26FFD479, 0x59FFD479);
            LinearLayout content = vertical(dp(14));
            pendingCard.addView(content);
            content.addView(text("یک درخواستت در حال بررسیه", 15, 0xFFFFD479, true));
            content.addView(text("وقتی نتیجه مشخص بشه، وضعیتش رو در تب حساب می‌بینی.", 12, MUTED, false));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(14);
            page.addView(pendingCard, lp);
        }
        addPurchaseActionCard(page, "تمدید همین حساب",
                "مدت اشتراک رو بیشتر کن و با طرح تازه دوباره شروع کن.",
                R.drawable.ic_refresh_24, 0x2E5AA9FF, "renewal", pending);
        addPurchaseActionCard(page, "خرید حجم اضافه",
                "حجم بیشتر بگیر؛ تاریخ انقضای فعلی حسابت تغییر نمی‌کنه.",
                R.drawable.ic_add_24, 0x2630D158, "topup", pending);
        MaterialCardView steps = card();
        LinearLayout stepsBody = vertical(dp(16));
        steps.addView(stepsBody);
        stepsBody.addView(text("پرداخت و ثبت درخواست", 15, Color.WHITE, true));
        stepsBody.addView(text("۱. طرح رو انتخاب کن  ·  ۲. کارت یا رمزارز رو بزن  ·  ۳. رسید رو آپلود کن", 12, MUTED, false));
        LinearLayout.LayoutParams stepsParams = new LinearLayout.LayoutParams(-1, -2);
        stepsParams.topMargin = dp(14);
        page.addView(steps, stepsParams);
        return page;
    }

    private void addPurchaseActionCard(LinearLayout page, String title, String description,
            int icon, int accent, String type, boolean disabled) {
        MaterialCardView actionCard = card();
        actionCard.setCardBackgroundColor(accent);
        LinearLayout body = vertical(dp(16));
        actionCard.addView(body);
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        ImageView badge = new ImageView(this);
        badge.setImageResource(icon);
        badge.setColorFilter(Color.WHITE);
        badge.setPadding(dp(10), dp(10), dp(10), dp(10));
        badge.setBackground(roundRect(0x3368D8FF, dp(16)));
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        badgeParams.setMarginEnd(dp(12));
        heading.addView(badge, badgeParams);
        LinearLayout copy = vertical(0);
        copy.addView(text(title, 16, Color.WHITE, true));
        LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(-1, -2);
        descParams.topMargin = dp(5);
        copy.addView(text(description, 12, 0xFFD2DDEC, false), descParams);
        heading.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(heading);
        MaterialButton action = primaryButton(disabled ? LimooUi.text(this, "در انتظار بررسی") :
                LimooUi.text(this, type.equals("topup") ? "خرید حجم اضافه" : "تمدید حساب"));
        action.setEnabled(!disabled);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, dp(50));
        actionParams.topMargin = dp(14);
        body.addView(action, actionParams);
        View.OnClickListener listener = v -> showPurchaseSheet(type);
        action.setOnClickListener(listener);
        actionCard.setOnClickListener(listener);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(14);
        page.addView(actionCard, cardParams);
    }

    private void addSpeedTestCard(LinearLayout page) {
        MaterialCardView speedCard = card();
        speedCard.setCardBackgroundColor(0x1F30D158);
        LinearLayout body = vertical(dp(14));
        speedCard.addView(body);
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_speed_24);
        icon.setColorFilter(MINT);
        icon.setBackground(roundRect(0x224FE3C1, dp(14)));
        icon.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        iconParams.setMarginEnd(dp(10));
        heading.addView(icon, iconParams);
        heading.addView(text("سرعت اتصال", 14, Color.WHITE, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        speedTestButton = secondaryButton("شروع آزمون سرعت");
        speedTestButton.setMinHeight(dp(44));
        heading.addView(speedTestButton);
        body.addView(heading);
        speedResult = text("", 12, MUTED, false);
        LinearLayout.LayoutParams resultParams = new LinearLayout.LayoutParams(-1, -2);
        resultParams.topMargin = dp(10);
        body.addView(speedResult, resultParams);
        speedTestButton.setOnClickListener(v -> runSpeedTest());
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(14);
        page.addView(speedCard, cardParams);
    }

    private void addRecentRequests(LinearLayout page, JSONArray requests) {
        if (requests == null || requests.length() == 0) return;
        TextView heading = text("درخواست‌های من", 16, Color.WHITE, true);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(-1, -2);
        headingParams.topMargin = dp(22);
        page.addView(heading, headingParams);
        for (int i = 0; i < Math.min(3, requests.length()); i++) {
            JSONObject request = requests.optJSONObject(i);
            if (request == null) continue;
            boolean topup = "topup".equals(request.optString("requestType"));
            String title = LimooUi.text(this, topup ? "خرید حجم اضافه" : "تمدید حساب") +
                    " · #" + request.optLong("id");
            String status = requestStatus(request.optString("status"));
            String subtitle = request.optString("plan", "") + (status.isEmpty() ? "" : " · " + status);
            MaterialCardView item = card();
            LinearLayout content = vertical(dp(14));
            item.addView(content);
            content.addView(text(title, 14, Color.WHITE, true));
            LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(-1, -2);
            subParams.topMargin = dp(4);
            content.addView(text(subtitle, 12, MUTED, false), subParams);
            LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(-1, -2);
            itemParams.topMargin = dp(9);
            page.addView(item, itemParams);
        }
    }

    private String requestStatus(String value) {
        switch (value) {
            case "pending": case "awaiting_payment": return LimooUi.text(this, "در انتظار بررسی");
            case "approved": return englishUi ? "Approved" : "تأیید شد";
            case "rejected": return englishUi ? "Declined" : "رد شد";
            default: return value;
        }
    }

    private boolean hasPendingRequest(JSONArray requests) {
        if (requests == null) return false;
        for (int i = 0; i < requests.length(); i++) {
            String status = requests.optJSONObject(i) == null ? "" :
                    requests.optJSONObject(i).optString("status");
            if ("pending".equals(status) || "awaiting_payment".equals(status)) return true;
        }
        return false;
    }

    private void showPurchaseSheet(String type) {
        if (hasPendingRequest(account == null ? null : account.optJSONArray("renewals"))) {
            Toast.makeText(this, LimooUi.text(this, "یک درخواستت در حال بررسیه"), Toast.LENGTH_LONG).show();
            return;
        }
        purchaseType = type;
        purchaseMethod = "";
        selectedPurchasePlan = -1;
        selectedReceipt = null;
        paymentInfo = null;
        paymentQuote = null;
        purchaseSubmitting = false;
        purchaseSheet = new BottomSheetDialog(this);
        ScrollView scroller = new ScrollView(this);
        scroller.setFillViewport(false);
        scroller.setBackground(LimooGlass.sheet(this));
        purchaseSheetBody = vertical(dp(20));
        purchaseSheetBody.setLayoutDirection(englishUi ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        scroller.addView(purchaseSheetBody, new ScrollView.LayoutParams(-1, -2));
        purchaseSheet.setContentView(scroller);
        purchaseSheet.setOnDismissListener(dialog -> {
            purchaseSheet = null;
            purchaseSheetBody = null;
        });
        renderPurchaseSheet();
        purchaseSheet.show();
        executor.execute(() -> {
            try {
                JSONObject info = LimooSession.paymentInfo();
                runOnUiThread(() -> {
                    if (purchaseSheet == null || isFinishing()) return;
                    paymentInfo = info;
                    renderPurchaseSheet();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (purchaseSheet == null || isFinishing()) return;
                    paymentInfo = new JSONObject();
                    renderPurchaseSheet();
                    Toast.makeText(this, LimooErrors.friendly(this, error), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void renderPurchaseSheet() {
        if (purchaseSheetBody == null) return;
        purchaseSheetBody.removeAllViews();
        purchaseSheetBody.addView(text(purchaseType.equals("topup") ? "خرید حجم اضافه" : "تمدید همین حساب",
                21, Color.WHITE, true));
        purchaseSheetBody.addView(text(purchaseType.equals("topup")
                ? "حجم به حسابت اضافه می‌شه و اعتبار زمانی دست‌نخورده می‌مونه."
                : "مدت اشتراک رو تمدید کن؛ حجم طرح تازه جایگزین سهمیهٔ فعلی می‌شه.", 13, MUTED, false));

        LinearLayout typeRow = new LinearLayout(this);
        typeRow.setOrientation(LinearLayout.HORIZONTAL);
        typeRow.setPadding(dp(5), dp(5), dp(5), dp(5));
        typeRow.setBackground(LimooGlass.glassTrack(this, 20));
        MaterialButton renewType = secondaryButton("تمدید حساب");
        MaterialButton topupType = secondaryButton("خرید حجم اضافه");
        LimooGlass.segment(renewType, this, purchaseType.equals("renewal"));
        LimooGlass.segment(topupType, this, purchaseType.equals("topup"));
        typeRow.addView(renewType, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams typeTopupParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        typeTopupParams.setMarginStart(dp(4));
        typeRow.addView(topupType, typeTopupParams);
        LinearLayout.LayoutParams typeRowParams = new LinearLayout.LayoutParams(-1, -2);
        typeRowParams.topMargin = dp(16);
        purchaseSheetBody.addView(typeRow, typeRowParams);
        renewType.setOnClickListener(v -> switchPurchaseType("renewal"));
        topupType.setOnClickListener(v -> switchPurchaseType("topup"));

        JSONArray plans = account == null ? null : account.optJSONArray("plans");
        TextView planHeading = text("انتخاب طرح", 15, Color.WHITE, true);
        LinearLayout.LayoutParams planHeadingParams = new LinearLayout.LayoutParams(-1, -2);
        planHeadingParams.topMargin = dp(18);
        purchaseSheetBody.addView(planHeading, planHeadingParams);
        if (plans == null || plans.length() == 0) {
            purchaseSheetBody.addView(text("الان طرح فعالی برای خرید نیست.", 13, MUTED, false));
        } else {
            for (int i = 0; i < plans.length(); i++) {
                JSONObject plan = plans.optJSONObject(i);
                if (plan == null) continue;
                long id = plan.optLong("id", -1);
                boolean selected = id == selectedPurchasePlan;
                MaterialCardView planCard = card();
                planCard.setStrokeColor(selected ? MINT : LimooGlass.EDGE);
                planCard.setStrokeWidth(dp(selected ? 2 : 1));
                planCard.setCardBackgroundColor(selected ? 0x2630D158 : LimooGlass.GLASS);
                LinearLayout content = vertical(dp(13));
                planCard.addView(content);
                content.addView(text(plan.optString("name", "Plan"), 15, Color.WHITE, true));
                String planData = dataAmount(plan.optLong("quotaBytes"));
                String detail = englishUi
                        ? (purchaseType.equals("topup") ? planData + " extra" :
                            plan.optInt("days") + " days · " + planData)
                        : (purchaseType.equals("topup") ? planData + " اضافه" :
                            plan.optInt("days") + " روز · " + planData);
                LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
                detailParams.topMargin = dp(3);
                content.addView(text(detail, 12, MUTED, false), detailParams);
                LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
                cardParams.topMargin = dp(8);
                purchaseSheetBody.addView(planCard, cardParams);
                planCard.setOnClickListener(v -> {
                    if (selectedPurchasePlan != id) selectedReceipt = null;
                    selectedPurchasePlan = id;
                    paymentQuote = null;
                    renderPurchaseSheet();
                    refreshPaymentQuote();
                });
            }
        }

        TextView methodHeading = text("انتخاب روش پرداخت", 15, Color.WHITE, true);
        LinearLayout.LayoutParams methodHeadingParams = new LinearLayout.LayoutParams(-1, -2);
        methodHeadingParams.topMargin = dp(18);
        purchaseSheetBody.addView(methodHeading, methodHeadingParams);
        boolean cardAvailable = paymentInfo != null && paymentInfo.optBoolean("hasCard", false);
        boolean cryptoAvailable = paymentInfo != null && paymentInfo.optBoolean("hasCrypto", false);
        LinearLayout methodRow = new LinearLayout(this);
        methodRow.setOrientation(LinearLayout.HORIZONTAL);
        methodRow.setPadding(dp(5), dp(5), dp(5), dp(5));
        methodRow.setBackground(LimooGlass.glassTrack(this, 20));
        MaterialButton cardMethod = secondaryButton("کارت‌به‌کارت");
        MaterialButton cryptoMethod = secondaryButton("رمزارز");
        cardMethod.setEnabled(cardAvailable);
        cryptoMethod.setEnabled(cryptoAvailable);
        LimooGlass.segment(cardMethod, this, "card".equals(purchaseMethod));
        LimooGlass.segment(cryptoMethod, this, "crypto".equals(purchaseMethod));
        methodRow.addView(cardMethod, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams cryptoParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        cryptoParams.setMarginStart(dp(4));
        methodRow.addView(cryptoMethod, cryptoParams);
        LinearLayout.LayoutParams methodRowParams = new LinearLayout.LayoutParams(-1, -2);
        methodRowParams.topMargin = dp(10);
        purchaseSheetBody.addView(methodRow, methodRowParams);
        cardMethod.setOnClickListener(v -> selectPaymentMethod("card"));
        cryptoMethod.setOnClickListener(v -> selectPaymentMethod("crypto"));

        if (!cardAvailable && !cryptoAvailable && paymentInfo != null) {
            purchaseSheetBody.addView(text("روش پرداختی از طرف مدیر فعال نشده.", 12, 0xFFFFA5AA, false));
        }
        if (!purchaseMethod.isEmpty()) addPaymentDetails();
        addReceiptPicker();
        MaterialButton submit = primaryButton(purchaseSubmitting ? "درخواست در حال ارسال…" : "ارسال درخواست");
        submit.setEnabled(!purchaseSubmitting && selectedPurchasePlan > 0 && !purchaseMethod.isEmpty() &&
                selectedReceipt != null && paymentQuote != null);
        LinearLayout.LayoutParams submitParams = new LinearLayout.LayoutParams(-1, dp(54));
        submitParams.topMargin = dp(18);
        purchaseSheetBody.addView(submit, submitParams);
        submit.setOnClickListener(v -> confirmPurchaseRequest());
    }

    private void switchPurchaseType(String type) {
        if (type.equals(purchaseType)) return;
        purchaseType = type;
        selectedPurchasePlan = -1;
        selectedReceipt = null;
        paymentQuote = null;
        renderPurchaseSheet();
    }

    private void selectPaymentMethod(String method) {
        if (!method.equals(purchaseMethod)) selectedReceipt = null;
        purchaseMethod = method;
        paymentQuote = null;
        renderPurchaseSheet();
        refreshPaymentQuote();
    }

    private void refreshPaymentQuote() {
        if (selectedPurchasePlan <= 0 || purchaseMethod.isEmpty()) return;
        long planId = selectedPurchasePlan;
        String method = purchaseMethod;
        executor.execute(() -> {
            try {
                JSONObject quote = LimooSession.paymentQuote(planId, method);
                runOnUiThread(() -> {
                    if (purchaseSheet == null || selectedPurchasePlan != planId || !purchaseMethod.equals(method)) return;
                    paymentQuote = quote;
                    renderPurchaseSheet();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (purchaseSheet != null && selectedPurchasePlan == planId && purchaseMethod.equals(method)) {
                        Toast.makeText(this, LimooErrors.friendly(this, error), Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void addPaymentDetails() {
        MaterialCardView details = card();
        details.setCardBackgroundColor(purchaseMethod.equals("crypto") ? 0x2630D158 : 0x263B82F6);
        LinearLayout content = vertical(dp(14));
        details.addView(content);
        String label = paymentQuote == null ? LimooUi.text(this, "در حال محاسبهٔ مبلغ…")
                : LimooUi.text(this, "مبلغ پرداختی") + ": " + paymentQuote.optString("amountLabel", "—");
        content.addView(text(label, 15, Color.WHITE, true));
        if (paymentInfo == null) {
            content.addView(text("در حال دریافت مشخصات پرداخت…", 12, MUTED, false));
        } else if (purchaseMethod.equals("card")) {
            content.addView(text(LimooUi.text(this, "شماره کارت"), 12, MUTED, true));
            TextView cardNumber = text(fallback(paymentInfo.optString("card")), 16, MINT, true);
            cardNumber.setTextDirection(View.TEXT_DIRECTION_LTR);
            cardNumber.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            cardNumber.setTextIsSelectable(true);
            content.addView(cardNumber);
            content.addView(text(LimooUi.text(this, "به نام") + ": " + fallback(paymentInfo.optString("holder")),
                    12, MUTED, false));
            content.addView(text(LimooUi.text(this,
                    paymentInfo.optString("tip", "همین مبلغ دقیق را واریز کن تا سفارشت قابل تشخیص باشد.")), 11, MUTED, false));
        } else {
            content.addView(text("🔒 " + LimooUi.text(this, "پرداخت رمزارز محرمانگی و حفظ حریم خصوصی بیشتری دارد."),
                    12, MINT, false));
            content.addView(text(LimooUi.text(this, "شبکه") + ": " + fallback(paymentInfo.optString("network")),
                    12, MUTED, false));
            content.addView(text(LimooUi.text(this, "آدرس والت"), 12, MUTED, true));
            TextView wallet = text(fallback(paymentInfo.optString("wallet")), 12, Color.WHITE, true);
            wallet.setTextDirection(View.TEXT_DIRECTION_LTR);
            wallet.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            wallet.setTextIsSelectable(true);
            content.addView(wallet);
        }
        LinearLayout.LayoutParams detailsParams = new LinearLayout.LayoutParams(-1, -2);
        detailsParams.topMargin = dp(12);
        purchaseSheetBody.addView(details, detailsParams);
        String purchaseHint = purchaseType.equals("topup")
                ? "حجم اضافه می‌شود و تاریخ انقضا تغییر نمی‌کند."
                : "طرح تمدید، سهمیهٔ طرح را جایگزین حجم فعلی می‌کند و مصرف از نو محاسبه می‌شود.";
        purchaseSheetBody.addView(text(purchaseHint, 11, MUTED, false));
    }

    private void addReceiptPicker() {
        MaterialButton receipt = secondaryButton(selectedReceipt == null
                ? "انتخاب عکس رسید" : "رسید انتخاب شد · تغییر عکس");
        LinearLayout.LayoutParams receiptParams = new LinearLayout.LayoutParams(-1, dp(50));
        receiptParams.topMargin = dp(14);
        purchaseSheetBody.addView(receipt, receiptParams);
        receipt.setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("image/*");
            try { startActivityForResult(pick, RECEIPT_PICKER); }
            catch (Exception error) { Toast.makeText(this, LimooUi.text(this, "انتخاب عکس ممکن نشد."), Toast.LENGTH_LONG).show(); }
        });
        if (selectedReceipt != null) {
            TextView filename = text(receiptDisplayName(selectedReceipt), 11, MUTED, false);
            purchaseSheetBody.addView(filename);
        }
    }

    private String receiptDisplayName(Uri uri) {
        try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (index >= 0) return cursor.getString(index);
            }
        } catch (Exception ignored) { }
        return LimooUi.text(this, "رسید انتخاب شد");
    }

    private void confirmPurchaseRequest() {
        if (selectedPurchasePlan <= 0 || selectedReceipt == null || paymentQuote == null) return;
        String title = LimooUi.text(this, purchaseType.equals("topup") ? "خرید حجم اضافه" : "تمدید حساب");
        String amount = paymentQuote.optString("amountLabel", "—");
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(LimooUi.text(this, "درخواست پرداخت") + ": " + amount + "\n" +
                        LimooUi.text(this, "رسید انتخاب شد") + ": " + receiptDisplayName(selectedReceipt) + "\n\n" +
                        LimooUi.text(this, "درخواست ثبت بشه و برای بررسی ادمین فرستاده بشه؟"))
                .setNegativeButton(LimooUi.text(this, "لغو"), null)
                .setPositiveButton(LimooUi.text(this, "ارسال درخواست"), (dialog, which) -> submitPurchase())
                .show();
    }

    private void submitPurchase() {
        if (purchaseSubmitting || selectedReceipt == null) return;
        final Uri receipt = selectedReceipt;
        final long planId = selectedPurchasePlan;
        final String kind = purchaseType;
        final String method = purchaseMethod;
        purchaseSubmitting = true;
        renderPurchaseSheet();
        executor.execute(() -> {
            try {
                JSONObject result = LimooSession.submitAccountPurchase(this, receipt, planId, kind, method);
                JSONObject refreshed = LimooSession.refresh(this);
                runOnUiThread(() -> {
                    account = refreshed;
                    if (purchaseSheet != null) purchaseSheet.dismiss();
                    buildScreen(refreshed);
                    bottomNavigation.setSelectedItemId(TAB_ACCOUNT);
                    Toast.makeText(this, LimooUi.text(this, "درخواست ثبت شد و برای بررسی فرستاده شد.") +
                            " #" + result.optLong("id"), Toast.LENGTH_LONG).show();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    purchaseSubmitting = false;
                    if (purchaseSheet != null) renderPurchaseSheet();
                    new AlertDialog.Builder(this)
                            .setTitle(LimooUi.text(this, "درخواست ارسال نشد"))
                            .setMessage(LimooErrors.friendly(this, error))
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                });
            }
        });
    }

    private String fallback(String value) {
        return value == null || value.trim().isEmpty() ? "—" : value.trim();
    }

    private String persianDigits(long value) {
        if (englishUi) return Long.toString(value);
        char[] digits = new char[]{'۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹'};
        StringBuilder result = new StringBuilder();
        for (char c : Long.toString(value).toCharArray()) {
            result.append(c >= '0' && c <= '9' ? digits[c - '0'] : c);
        }
        return result.toString();
    }

    private String dataAmount(long bytes) {
        if (bytes <= 0) return "—";
        return englishUi
                ? String.format(Locale.US, "%.0f GB", bytes / 1_000_000_000.0)
                : String.format(Locale.US, "%.0f گیگ", bytes / 1_000_000_000.0);
    }

    private MaterialButton primaryButton(String label) {
        MaterialButton button = new MaterialButton(this);
        button.setText(LimooUi.text(this, label));
        button.setTextColor(Color.WHITE);
        button.setTextSize(14);
        button.setMinHeight(dp(50));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        LimooGlass.primaryButton(button, this);
        return button;
    }

    private ScrollView wrapPage(LinearLayout content) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setBackgroundColor(Color.TRANSPARENT);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        return scroll;
    }

    private void addTabPage(View page) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -1);
        page.setVisibility(tabContent.getChildCount() == 0 ? View.VISIBLE : View.GONE);
        tabContent.addView(page, params);
    }

    private void setupBottomNavigation() {
        bottomNavigation = new BottomNavigationView(this);
        bottomNavigation.setLayoutDirection(englishUi ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        bottomNavigation.setBackground(LimooGlass.glass(this, 26, 0x2EFFFFFF, 0x14FFFFFF, LimooGlass.EDGE));
        bottomNavigation.setLabelVisibilityMode(BottomNavigationView.LABEL_VISIBILITY_LABELED);
        bottomNavigation.setItemHorizontalTranslationEnabled(false);
        bottomNavigation.setElevation(dp(10));
        int[][] navStates = new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}};
        int[] navColors = new int[]{Color.WHITE, MUTED};
        android.content.res.ColorStateList navTint = new android.content.res.ColorStateList(navStates, navColors);
        bottomNavigation.setItemIconTintList(navTint);
        bottomNavigation.setItemTextColor(navTint);
        bottomNavigation.setItemActiveIndicatorColor(android.content.res.ColorStateList.valueOf(0x33FFFFFF));
        Menu menu = bottomNavigation.getMenu();
        menu.add(Menu.NONE, TAB_CONNECT, 0, LimooUi.text(this, "اتصال")).setIcon(R.drawable.ic_power_settings_new_24);
        menu.add(Menu.NONE, TAB_ACCOUNT, 1, LimooUi.text(this, "حساب")).setIcon(R.drawable.ic_account_24);
        menu.add(Menu.NONE, TAB_PURCHASE, 2, LimooUi.text(this, "خرید")).setIcon(R.drawable.ic_store_24);
        menu.add(Menu.NONE, TAB_SETTINGS, 3, LimooUi.text(this, "تنظیمات")).setIcon(R.drawable.ic_settings_24);
        bottomNavigation.setOnItemSelectedListener(item -> {
            int index = item.getItemId() == TAB_CONNECT ? 0 : item.getItemId() == TAB_ACCOUNT ? 1
                    : item.getItemId() == TAB_PURCHASE ? 2 : 3;
            for (int i = 0; i < tabContent.getChildCount(); i++) {
                tabContent.getChildAt(i).setVisibility(i == index ? View.VISIBLE : View.GONE);
            }
            return true;
        });
    }

    private void applyEdgeInsets(LinearLayout root, LinearLayout header) {
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets safe = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() |
                    WindowInsetsCompat.Type.displayCutout());
            header.setPadding(dp(16) + safe.left, dp(8) + safe.top, dp(16) + safe.right, dp(8));
            LinearLayout.LayoutParams navigation = (LinearLayout.LayoutParams) bottomNavigation.getLayoutParams();
            navigation.setMargins(dp(12) + safe.left, 0, dp(12) + safe.right, dp(10) + safe.bottom);
            bottomNavigation.setLayoutParams(navigation);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private MaterialCardView buildUsageCard(JSONObject data) {
        MaterialCardView usage = card();
        LinearLayout usageBody = vertical(dp(16));
        usage.addView(usageBody);
        LinearLayout usageHeader = new LinearLayout(this);
        usageHeader.setGravity(Gravity.CENTER_VERTICAL);
        usageHeader.addView(text("مصرف و اعتبار", 14, MUTED, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        refreshButton = secondaryButton("تازه‌سازی");
        refreshButton.setTextSize(12);
        refreshButton.setOnClickListener(v -> refresh());
        usageHeader.addView(refreshButton);
        usageBody.addView(usageHeader);
        usageValue = text("", 22, Color.WHITE, true);
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(-1, -2);
        valueParams.topMargin = dp(8);
        usageBody.addView(usageValue, valueParams);
        usageProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        usageProgress.setMax(1000);
        usageProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, dp(6));
        progressParams.topMargin = dp(12);
        progressParams.bottomMargin = dp(10);
        usageBody.addView(usageProgress, progressParams);
        accountStateText = text("", 13, MINT, true);
        usageBody.addView(accountStateText);
        expiryText = text("", 13, MUTED, false);
        LinearLayout.LayoutParams expiryParams = new LinearLayout.LayoutParams(-1, -2);
        expiryParams.topMargin = dp(4);
        usageBody.addView(expiryText, expiryParams);
        updateAccountSummary(data);
        return usage;
    }

    private MaterialCardView buildFailoverCard() {
        MaterialCardView result = card();
        LinearLayout body = vertical(dp(14));
        result.addView(body);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout labels = vertical(0);
        labels.addView(text("جابه‌جایی خودکار بین سرورها", 14, Color.WHITE, true));
        TextView hint = text(LimooUi.text(this, "اگر سروری پاسخ نداد، بعدی را امتحان می‌کند."), 12, MUTED, false);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, -2);
        hintParams.topMargin = dp(4);
        labels.addView(hint, hintParams);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        autoFailoverSwitch = new SwitchMaterial(this);
        autoFailoverSwitch.setChecked(autoFailover);
        autoFailoverSwitch.setContentDescription(LimooUi.text(this, "فعال‌کردن تلاش خودکار برای سرورهای بعدی"));
        autoFailoverSwitch.setOnCheckedChangeListener((button, checked) -> {
            autoFailover = checked;
            getPreferences(MODE_PRIVATE).edit().putBoolean("auto_failover", checked).apply();
        });
        row.addView(autoFailoverSwitch);
        body.addView(row);
        return result;
    }

    private MaterialCardView buildReconnectCard() {
        MaterialCardView result = card();
        LinearLayout body = vertical(dp(14));
        result.addView(body);
        LinearLayout reconnectRow = new LinearLayout(this);
        reconnectRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout reconnectLabels = vertical(0);
        reconnectLabels.addView(text("اتصال مجدد خودکار", 14, Color.WHITE, true));
        reconnectRow.addView(reconnectLabels, new LinearLayout.LayoutParams(0, -2, 1));
        autoReconnectSwitch = new SwitchMaterial(this);
        autoReconnectSwitch.setChecked(autoReconnect);
        autoReconnectSwitch.setContentDescription(LimooUi.text(this, "فعال‌کردن اتصال مجدد خودکار پس از قطعی ناخواسته"));
        autoReconnectSwitch.setOnCheckedChangeListener((button, checked) -> {
            autoReconnect = checked;
            getPreferences(MODE_PRIVATE).edit().putBoolean("auto_reconnect", checked).apply();
            if (!checked) cancelAutoReconnect();
            else if (desiredConnection && !isIkeActive() && !isOpenConnectActive() && !attemptSequenceActive && !busy) {
                scheduleAutoReconnect(1500);
            }
        });
        reconnectRow.addView(autoReconnectSwitch);
        body.addView(reconnectRow);
        return result;
    }

    private MaterialButton secondaryButton(String label) {
        MaterialButton button = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        button.setText(LimooUi.text(this, label));
        button.setTextSize(13);
        button.setMinHeight(dp(48));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        LimooGlass.secondaryButton(button, this);
        return button;
    }

    private void openPortal() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://accounts.limoovpn.com")));
        } catch (Exception error) {
            Toast.makeText(this, LimooUi.text(this, "پنل کاربری باز نشد."), Toast.LENGTH_SHORT).show();
        }
    }

    private void runSpeedTest() {
        if (speedTestRunning || speedTestButton == null) return;
        speedTestRunning = true;
        speedTestButton.setEnabled(false);
        setUiText(speedTestButton, "در حال اندازه‌گیری…");
        setUiText(speedResult, "در حال سنجش تاخیر و سرعت دانلود");
        probeExecutor.execute(() -> {
            long latency = -1;
            double mbps = -1;
            Exception failure = null;
            HttpURLConnection connection = null;
            try {
                URL url = new URL("https://speed.cloudflare.com/__down?bytes=5000000&limoo=" +
                        System.currentTimeMillis());
                connection = (HttpURLConnection) url.openConnection();
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(20000);
                connection.setUseCaches(false);
                connection.setRequestProperty("Accept-Encoding", "identity");
                long started = SystemClock.elapsedRealtime();
                int status = connection.getResponseCode();
                latency = SystemClock.elapsedRealtime() - started;
                if (status < 200 || status >= 300) throw new java.io.IOException("HTTP " + status);
                long bytes = 0;
                started = SystemClock.elapsedRealtime();
                try (InputStream stream = connection.getInputStream()) {
                    byte[] buffer = new byte[16 * 1024];
                    int count;
                    while ((count = stream.read(buffer)) >= 0) {
                        bytes += count;
                        if (bytes > 6_000_000L) throw new java.io.IOException("speed test exceeded limit");
                    }
                }
                long elapsed = Math.max(1, SystemClock.elapsedRealtime() - started);
                if (bytes == 0) throw new java.io.IOException("empty speed test response");
                mbps = bytes * 8.0 / elapsed / 1000.0;
            } catch (Exception error) {
                failure = error;
            } finally {
                if (connection != null) connection.disconnect();
            }
            long finalLatency = latency;
            double finalMbps = mbps;
            Exception finalFailure = failure;
            runOnUiThread(() -> {
                speedTestRunning = false;
                speedTestButton.setEnabled(true);
                setUiText(speedTestButton, "دوباره تست کن");
                if (finalFailure == null) {
                    speedResult.setText(englishUi
                            ? "Latency " + finalLatency + " ms   ·   Download " + String.format(Locale.US, "%.1f Mbps", finalMbps)
                            : "تاخیر " + finalLatency + " ms   ·   دانلود " + String.format(Locale.US, "%.1f Mbps", finalMbps));
                } else {
                    setUiText(speedResult, "آزمون انجام نشد؛ اتصال اینترنت یا دسترسی به سرور تست رو بررسی کن.");
                }
            });
        });
    }

    private void addConnectionStatusCard(LinearLayout page) {
        MaterialCardView statusCard = card();
        LimooGlass.card(statusCard, this, 32, 0x2EFFFFFF, 0x52FFFFFF);
        statusCard.setCardElevation(dp(5));
        LinearLayout body = vertical(dp(20));
        statusCard.addView(body);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(4), dp(2), dp(4), dp(2));
        body.addView(row);

        connectionDot = new View(this);
        connectionDot.setBackground(circle(MUTED));
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotParams.setMarginEnd(dp(10));
        row.addView(connectionDot, dotParams);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setGravity(Gravity.CENTER);
        connectionTitle = text("آمادهٔ اتصال", 17, Color.WHITE, true);
        connectionTitle.setGravity(Gravity.CENTER);
        connectionDetail = text("", 12, MUTED, false);
        connectionDetail.setGravity(Gravity.CENTER);
        labels.addView(connectionTitle);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-2, -2);
        detailParams.topMargin = dp(3);
        labels.addView(connectionDetail, detailParams);
        row.addView(labels, new LinearLayout.LayoutParams(-2, -2));

        connectionDuration = text("مدت اتصال —", 22, Color.WHITE, true);
        connectionDuration.setGravity(Gravity.CENTER);
        connectionDuration.setVisibility(View.GONE);
        LinearLayout.LayoutParams durationParams = new LinearLayout.LayoutParams(-1, -2);
        durationParams.topMargin = dp(12);
        body.addView(connectionDuration, durationParams);

        FrameLayout powerScene = new FrameLayout(this);
        powerScene.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams powerSceneParams = new LinearLayout.LayoutParams(-1, dp(184));
        powerSceneParams.topMargin = dp(2);
        body.addView(powerScene, powerSceneParams);
        View powerGlow = new View(this);
        powerGlow.setBackground(LimooGlass.glow(this, 0x663B82F6));
        powerGlow.setAlpha(.9f);
        FrameLayout.LayoutParams glowParams = new FrameLayout.LayoutParams(dp(232), dp(232), Gravity.CENTER);
        powerScene.addView(powerGlow, glowParams);

        FrameLayout powerWrap = new FrameLayout(this);
        powerWrap.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        powerScene.addView(powerWrap,
                new FrameLayout.LayoutParams(dp(156), dp(156), Gravity.CENTER));
        connectionRing = new View(this);
        connectionRing.setBackground(ring(MINT));
        powerWrap.addView(connectionRing, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        connectButton = new MaterialButton(this);
        connectButton.setText("اتصال");
        connectButton.setTextSize(11);
        connectButton.setAllCaps(false);
        connectButton.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        connectButton.setCornerRadius(dp(64));
        connectButton.setInsetTop(0);
        connectButton.setInsetBottom(0);
        connectButton.setPadding(0, 0, 0, dp(16));
        connectButton.setElevation(0);
        connectButton.setStateListAnimator(null);
        connectButton.setMinWidth(dp(128));
        connectButton.setMinimumWidth(dp(128));
        connectButton.setMinimumHeight(dp(128));
        connectButton.setContentDescription(LimooUi.text(this, "اتصال خودکار"));
        connectButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(BLUE));
        connectButton.setStrokeColor(android.content.res.ColorStateList.valueOf(0x4DFFFFFF));
        connectButton.setStrokeWidth(dp(1));
        connectButton.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            onPrimaryConnectClick();
        });
        connectButton.setOnLongClickListener(v -> {
            if (!isConnecting()) return false;
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            cancelActiveConnection();
            return true;
        });
        connectButton.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.93f).scaleY(0.93f).setDuration(90).start();
                if (connectionRing != null) {
                    connectionRing.animate().scaleX(1.08f).scaleY(1.08f).setDuration(90).start();
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                if (connectionRing != null) {
                    connectionRing.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                }
            }
            return false;
        });
        powerWrap.addView(connectButton,
                new FrameLayout.LayoutParams(dp(128), dp(128), Gravity.CENTER));
        // A rotating comet arc around the big button is the "work in progress" signal: unlike a
        // generic spinner it reads as motion on the button itself, not as another tappable icon.
        connectionBusyRing = new View(this);
        connectionBusyRing.setBackground(new BusyArcDrawable(MINT, dp(4)));
        connectionBusyRing.setVisibility(View.INVISIBLE);
        connectionBusyRing.setClickable(false);
        connectionBusyRing.setFocusable(false);
        powerWrap.addView(connectionBusyRing,
                new FrameLayout.LayoutParams(dp(156), dp(156), Gravity.CENTER));
        connectionBusyRing.bringToFront();
        connectionPowerIcon = new ImageView(this);
        connectionPowerIcon.setImageResource(R.drawable.ic_power_settings_new_24);
        connectionPowerIcon.setColorFilter(Color.WHITE);
        connectionPowerIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        connectionPowerIcon.setElevation(dp(2));
        connectionPowerIcon.setTranslationZ(dp(2));
        connectionPowerIcon.setTranslationX(0f);
        connectionPowerIcon.setTranslationY(0f);
        connectionPowerIcon.setClickable(false);
        connectionPowerIcon.setFocusable(false);
        powerWrap.addView(connectionPowerIcon,
                new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));
        connectionPowerIcon.bringToFront();

        connectionActionLabel = text("", 13, MUTED, true);
        connectionActionLabel.setGravity(Gravity.CENTER);
        connectionActionLabel.setVisibility(View.GONE);
        LinearLayout.LayoutParams actionLabelParams = new LinearLayout.LayoutParams(-1, -2);
        actionLabelParams.topMargin = dp(2);
        body.addView(connectionActionLabel, actionLabelParams);

        connectionCountry = text("", 13, MUTED, true);
        connectionCountry.setGravity(Gravity.CENTER);
        connectionCountry.setVisibility(View.GONE);
        LinearLayout.LayoutParams serverParams = new LinearLayout.LayoutParams(-1, -2);
        serverParams.topMargin = dp(8);
        body.addView(connectionCountry, serverParams);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(16);
        page.addView(statusCard, params);
    }

    private void addConnectionModeSelector(LinearLayout page) {
        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        modes.setPadding(dp(5), dp(5), dp(5), dp(5));
        modes.setBackground(LimooGlass.glassTrack(this, 20));
        autoModeButton = new MaterialButton(this);
        setUiText(autoModeButton, "اتصال خودکار");
        manualModeButton = new MaterialButton(this);
        setUiText(manualModeButton, "انتخاب دستی");
        for (MaterialButton button : new MaterialButton[]{autoModeButton, manualModeButton}) {
            button.setMinHeight(dp(44));
            button.setInsetTop(0);
            button.setInsetBottom(0);
            button.setCornerRadius(dp(14));
            button.setTextSize(12);
            button.setTextColor(Color.WHITE);
        }
        modes.addView(autoModeButton, new LinearLayout.LayoutParams(0, -2, 1));
        modes.addView(manualModeButton, new LinearLayout.LayoutParams(0, -2, 1));
        autoModeButton.setOnClickListener(v -> setManualMode(false));
        manualModeButton.setOnClickListener(v -> setManualMode(true));
        LinearLayout.LayoutParams modesParams = new LinearLayout.LayoutParams(-1, -2);
        modesParams.topMargin = dp(14);
        page.addView(modes, modesParams);
    }

    private void setManualMode(boolean manual) {
        if (manualMode == manual) return;
        manualMode = manual;
        getPreferences(MODE_PRIVATE).edit().putBoolean("manual_connection_mode", manual).apply();
        updateConnectionModeUi();
        if (manual && protocolSection != null) {
            stateHandler.postDelayed(() -> dashboardScroll.smoothScrollTo(0, protocolSection.getTop()), 120);
        }
    }

    private void updateConnectionModeUi() {
        if (autoModeButton != null) {
            LimooGlass.segment(autoModeButton, this, !manualMode);
            LimooGlass.segment(manualModeButton, this, manualMode);
        }
        if (protocolSection != null) protocolSection.setVisibility(manualMode ? View.VISIBLE : View.GONE);
        if (failoverCard != null) failoverCard.setVisibility(manualMode ? View.GONE : View.VISIBLE);
        if (connectionTitle != null && !isIkeActive() && !isOpenConnectActive()) {
            setUiText(connectionTitle, manualMode ? "انتخاب کشور" : "آمادهٔ اتصال");
            setUiText(connectionDetail, "");
        }
        if (connectButton != null && !isIkeActive() && !isOpenConnectActive()) {
            connectButton.setContentDescription(LimooUi.text(this, manualMode ? "اتصال به کشور انتخاب‌شده" : "اتصال خودکار"));
            if (!isConnecting() && !accountCheckInFlight) {
                connectButton.setText(LimooUi.text(this, manualMode ? "اتصال به کشور" : "اتصال"));
            }
        }
    }

    private void onPrimaryConnectClick() {
        if (isIkeConnected()) { setDesiredConnection(false); disconnectIke(); return; }
        if (isOpenConnectConnected()) { setDesiredConnection(false); disconnectOpenConnect(); return; }
        if (isConnecting() || accountCheckInFlight) {
            rejectConnectTap();
            setConnectionMessage("اتصال در حال انجام است…", "برای لغو، دکمه را نگه دار.", BLUE);
            return;
        }
        if (busy) {
            rejectConnectTap();
            setConnectionMessage("در حال آماده‌سازی…", "چند لحظه صبر کن.", BLUE);
            return;
        }
        if (manualMode) {
            // In manual mode the big button connects the selected country directly, which matches
            // the same "last choice wins" expectation as auto mode and the Quick Settings tile.
            connectSelectedCountry();
            return;
        }
        if (!accountStatusVerified) {
            setConnectionMessage("در حال بررسی حساب…", "چند لحظه صبر کن؛ بعد خودکار وصل می‌شویم.", BLUE);
            connectAfterAccountCheck = true;
            pendingCountryEndpoint = null;
            if (!checkAccountQuietly()) {
                connectAfterAccountCheck = false;
                rejectConnectTap();
                setConnectionMessage("فعلاً امکان بررسی حساب نیست.", "چند لحظه بعد دوباره بزن.", 0xFFB94358);
            }
            return;
        }
        String blocked = LimooSession.connectionBlockReason(account);
        if (!blocked.isEmpty()) { showConnectionError(blocked); return; }
        showConnectingFeedback();
        beginAutomaticConnectionSequence();
    }

    private void rejectConnectTap() {
        if (connectButton == null) return;
        connectButton.performHapticFeedback(HapticFeedbackConstants.REJECT);
        ObjectAnimator shake = ObjectAnimator.ofFloat(connectButton, View.TRANSLATION_X,
                0f, -dp(7), dp(7), -dp(4), dp(4), 0f);
        shake.setDuration(260);
        shake.start();
        if (connectionRing != null) {
            connectionRing.animate().scaleX(1.07f).scaleY(1.07f).setDuration(110)
                    .withEndAction(() -> {
                        if (connectionRing != null) {
                            connectionRing.animate().scaleX(1f).scaleY(1f).setDuration(130).start();
                        }
                    }).start();
        }
    }

    private String connectElapsedText() {
        if (connectUiStartedAt == 0) return "";
        long seconds = Math.max(0, (SystemClock.elapsedRealtime() - connectUiStartedAt) / 1000L);
        return (LimooUi.isEnglish(this) ? String.valueOf(seconds) : persianDigits(seconds)) + " ثانیه";
    }

    private void showConnectingFeedback() {
        connectUiStartedAt = SystemClock.elapsedRealtime();
        setConnectionMessage("در حال اتصال…", "در حال آماده‌سازی و انتخاب سرور.", BLUE);
        if (connectionActionLabel != null) {
            setUiText(connectionActionLabel, "برای لغو نگه دار");
            connectionActionLabel.setVisibility(View.VISIBLE);
        }
        if (connectButton != null) {
            setUiText(connectButton, "در حال اتصال");
            connectButton.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        }
        if (connectionBusyRing != null) connectionBusyRing.setVisibility(View.VISIBLE);
        if (connectionPowerIcon != null) connectionPowerIcon.setVisibility(View.INVISIBLE);
        setConnectionPulse(true);
    }

    private void cancelActiveConnection() {
        setDesiredConnection(false);
        cancelAutoReconnect();
        finishAttemptSequence();
        cancelAttemptTimeout();
        connectAfterAccountCheck = false;
        connectUiStartedAt = 0;
        if (ikeStartRequested || isIkeActive()) disconnectIke();
        if (isOpenConnectActive()) disconnectOpenConnect();
        setConnectionMessage("اتصال لغو شد.", "", MUTED);
        updateConnectionUi();
    }

    private void beginAutomaticConnectionSequence() {
        setDesiredConnection(true);
        reconnectAttempts = 0;
        cancelAutoReconnect();
        attemptQueue.clear();
        attemptOrigin = "auto";
        // Reopening the app must return to the endpoint that last worked, so it is queued first
        // and kept ahead of the latency ordering unless the reachability check marks it dead.
        JSONObject last = findServer(lastConnectedProtocol, lastConnectedHost);
        if (last != null) addAttempt(lastConnectedProtocol, last);
        for (String protocol : new String[]{"ikev2", "ocserv"}) {
            JSONArray servers = LimooSession.servers(protocol);
            for (int i = 0; i < servers.length(); i++) addAttempt(protocol, servers.optJSONObject(i));
        }
        Collections.sort(attemptQueue, (left, right) -> {
            int aRank = attemptRank(left);
            int bRank = attemptRank(right);
            if (aRank != bRank) return Integer.compare(aRank, bRank);
            ProbeResult a = probeResults.get(left.server.optString("host"));
            ProbeResult b = probeResults.get(right.server.optString("host"));
            if (a != null && b != null && a.reachable && b.reachable)
                return Integer.compare(a.milliseconds, b.milliseconds);
            if (left.protocol.equals(right.protocol)) return 0;
            return "ikev2".equals(left.protocol) ? -1 : 1;
        });
        if (!autoFailover && attemptQueue.size() > 1) {
            ServerAttempt first = attemptQueue.get(0);
            attemptQueue.clear();
            attemptQueue.add(first);
        }
        startPreparedSequence();
    }

    private int attemptRank(ServerAttempt attempt) {
        boolean remembered = attempt.protocol.equals(lastConnectedProtocol)
                && lastConnectedHost.equalsIgnoreCase(attempt.server.optString("host", ""));
        if (remembered) {
            ProbeResult probe = probeResults.get(attempt.server.optString("host"));
            return probe != null && !probe.reachable ? 3 : -1;
        }
        ProbeResult probe = probeResults.get(attempt.server.optString("host"));
        return probe == null ? 1 : probe.reachable ? 0 : 2;
    }

    private void startPreparedSequence() {
        cancelAttemptTimeout();
        attemptIndex = -1;
        attemptSequenceActive = true;
        waitingForInlineAuth = false;
        if (attemptQueue.isEmpty()) {
            finishAttemptSequence();
            showConnectionError("هیچ سرور فعالی برای این حساب پیدا نشد.");
            return;
        }
        startNextAttempt();
    }

    private void updateAccountSummary(JSONObject data) {
        if (data == null) return;
        long used = Math.max(0, data.optLong("usedBytes", 0));
        long quota = Math.max(0, data.optLong("quotaBytes", 0));
        if (usageValue != null) usageValue.setText(englishUi
                ? gb(used) + " GB used of " + (quota == 0 ? "Unlimited" : gb(quota) + " GB")
                : gb(used) + " GB  از  " + (quota == 0 ? "نامحدود" : gb(quota) + " GB"));
        if (usageProgress != null) usageProgress.setProgress(quota == 0 ? 0 :
                (int)Math.min(1000, used * 1000.0 / quota));
        if (dashboardUsageSummary != null) {
            dashboardUsageSummary.setText(englishUi
                    ? "Used " + gb(used) + " of " + (quota == 0 ? "unlimited data" : gb(quota) + " GB")
                    : "مصرف " + gb(used) + " از " + (quota == 0 ? "حجم نامحدود" : gb(quota) + " گیگابایت"));
        }
        String blocked = LimooSession.connectionBlockReason(data);
        if (accountStateText != null) {
            accountStateText.setText(LimooUi.text(this, blocked.isEmpty() ? "حساب فعاله" : blocked));
            accountStateText.setTextColor(blocked.isEmpty() ? MINT : 0xFFFF8998);
        }
        if (expiryText != null) {
            long expires = data.optLong("expiresAt", 0);
            expiryText.setVisibility(expires > 0 ? View.VISIBLE : View.GONE);
            if (expires > 0) {
                String date = englishUi ? LimooDate.gregorian(expires * 1000)
                        : LimooDate.jalali(expires * 1000);
                long remaining = expires * 1000L - System.currentTimeMillis();
                String countdown;
                int countdownColor;
                if (remaining <= 0) {
                    countdown = LimooUi.text(this, "منقضی شده");
                    countdownColor = 0xFFFF8998;
                } else {
                    long days = remaining / 86_400_000L;
                    long hours = (remaining % 86_400_000L) / 3_600_000L;
                    long minutes = (remaining % 3_600_000L) / 60_000L;
                    if (days > 0) countdown = englishUi ? days + " days left" : persianDigits(days) + " روز باقی مانده";
                    else if (hours > 0) countdown = englishUi ? hours + " hours left" : persianDigits(hours) + " ساعت باقی مانده";
                    else countdown = englishUi ? minutes + " min left" : persianDigits(minutes) + " دقیقه باقی مانده";
                    countdownColor = days <= 3 ? 0xFFFFD479 : MUTED;
                }
                expiryText.setText(LimooUi.text(this, "اعتبار تا ") + date + " · " + countdown);
                expiryText.setTextColor(countdownColor);
            }
        }
    }

    private boolean checkAccountQuietly() {
        if (accountCheckInFlight || busy || !LimooSession.isAuthenticated()) return false;
        accountCheckInFlight = true;
        accountStatusVerified = false;
        if (accountStateText != null) setUiText(accountStateText, "در حال بررسی وضعیت اشتراک…");
        updateConnectionUi();
        executor.execute(() -> {
            try {
                JSONObject fresh = LimooSession.refresh(this);
                runOnUiThread(() -> {
                    accountCheckInFlight = false;
                    account = fresh;
                    accountStatusVerified = true;
                    lastAccountCheckElapsed = SystemClock.elapsedRealtime();
                    updateAccountSummary(fresh);
                    updateConnectionUi();
                    if (connectAfterAccountCheck) {
                        connectAfterAccountCheck = false;
                        String blocked = LimooSession.connectionBlockReason(account);
                        JSONObject country = pendingCountryEndpoint;
                        pendingCountryEndpoint = null;
                        if (!blocked.isEmpty()) {
                            showConnectionError(blocked);
                        } else if (!isConnecting() && !isIkeActive() && !isOpenConnectActive()) {
                            showConnectingFeedback();
                            if (country != null) beginCountryConnectionSequence(country);
                            else beginAutomaticConnectionSequence();
                        }
                    }
                });
            } catch (Exception error) {
                DiagnosticReporter.reportHandled(this, error, "silent_account_check");
                runOnUiThread(() -> {
                    connectAfterAccountCheck = false;
                    pendingCountryEndpoint = null;
                    accountCheckInFlight = false;
                    accountStatusVerified = false;
                    if (!LimooSession.isAuthenticated()) goLogin();
                    else {
                        if (accountStateText != null) setUiText(accountStateText, "وضعیت حساب بررسی نشد؛ اتصال موقتاً در دسترس نیست.");
                        updateConnectionUi();
                    }
                });
            } finally {
                accountCheckInFlight = false;
            }
        });
        return true;
    }

    private List<JSONObject> canonicalEndpoints(JSONArray protocols) {
        List<JSONObject> endpoints = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String protocol : new String[]{"ikev2", "ocserv"}) {
            if (!hasProtocol(protocols, protocol)) continue;
            JSONArray servers = LimooSession.servers(protocol);
            for (int i = 0; i < servers.length(); i++) {
                JSONObject server = servers.optJSONObject(i);
                if (server == null) continue;
                String host = server.optString("host", "");
                if (host.isEmpty() || !seen.add(host.toLowerCase(Locale.ROOT))) continue;
                endpoints.add(server);
            }
        }
        return endpoints;
    }

    private void addCountryCard(LinearLayout page, List<JSONObject> destinations) {
        countryEndpoints.clear();
        countryEndpoints.addAll(destinations);

        MaterialCardView countryCard = card();
        LinearLayout body = vertical(dp(16));
        countryCard.addView(body);

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_language_24);
        icon.setPadding(dp(9), dp(9), dp(9), dp(9));
        icon.setColorFilter(MINT);
        icon.setBackgroundResource(R.drawable.bg_dashboard_icon_well);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(38), dp(38));
        iconParams.setMarginEnd(dp(11));
        heading.addView(icon, iconParams);
        heading.addView(text("کشور مقصد", 16, Color.WHITE, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(heading);

        countryGrid = new LinearLayout(this);
        countryGrid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(-1, -2);
        gridParams.topMargin = dp(14);
        body.addView(countryGrid, gridParams);
        for (int i = 0; i < countryEndpoints.size(); i++) {
            if (lastConnectedHost != null && !lastConnectedHost.isEmpty() &&
                    lastConnectedHost.equalsIgnoreCase(countryEndpoints.get(i).optString("host", ""))) {
                selectedCountryIndex = i;
                break;
            }
        }

        countryConnectButton = new MaterialButton(this);
        countryConnectButton.setText(LimooUi.text(this, "اتصال به این کشور"));
        countryConnectButton.setTextSize(14);
        countryConnectButton.setMinHeight(dp(50));
        countryConnectButton.setInsetTop(0);
        countryConnectButton.setInsetBottom(0);
        LimooGlass.primaryButton(countryConnectButton, this);
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-1, dp(50));
        buttonParams.topMargin = dp(10);
        body.addView(countryConnectButton, buttonParams);
        countryConnectButton.setOnClickListener(v -> connectSelectedCountry());

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(12);
        page.addView(countryCard, cardParams);
        renderCountryCards();
    }

    /**
     * One card per destination: flags and country names only, never a host or port. While a tunnel
     * exists the other cards are dimmed and inert so a stray tap cannot start a second connection.
     */
    private void renderCountryCards() {
        if (countryGrid == null) return;
        countryGrid.removeAllViews();
        countryCardsLocked = isIkeActive() || isOpenConnectActive() || attemptSequenceActive;
        String connectedHost = connectedCountryHost();
        if (selectedCountryIndex < 0 || selectedCountryIndex >= countryEndpoints.size()) {
            selectedCountryIndex = 0;
        }
        LinearLayout row = null;
        for (int i = 0; i < countryEndpoints.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                if (i > 0) {
                    LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
                    rowParams.topMargin = dp(8);
                    countryGrid.addView(row, rowParams);
                } else {
                    countryGrid.addView(row, new LinearLayout.LayoutParams(-1, -2));
                }
            }
            JSONObject endpoint = countryEndpoints.get(i);
            boolean connectedHere = connectedHost != null && !connectedHost.isEmpty() &&
                    connectedHost.equalsIgnoreCase(endpoint.optString("host", ""));
            LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(0, dp(54), 1);
            if (i % 2 == 0) tileParams.setMarginEnd(dp(8));
            else tileParams.setMarginStart(dp(8));
            row.addView(buildCountryTile(i, endpoint, connectedHere), tileParams);
            if (i % 2 == 0 && i == countryEndpoints.size() - 1) {
                // Keep the last lone card at the same width as the others.
                View spacer = new View(this);
                LinearLayout.LayoutParams spacerParams = new LinearLayout.LayoutParams(0, 1, 1);
                spacerParams.setMarginStart(dp(8));
                row.addView(spacer, spacerParams);
            }
        }
        if (countryConnectButton != null) {
            countryConnectButton.setEnabled(!busy);
            setUiText(countryConnectButton, countryCardsLocked ? "قطع اتصال" : "اتصال به این کشور");
        }
    }

    private View buildCountryTile(int index, JSONObject endpoint, boolean connectedHere) {
        boolean selected = index == selectedCountryIndex;
        MaterialCardView tile = new MaterialCardView(this);
        tile.setRadius(dp(16));
        tile.setCardElevation(0);
        tile.setStrokeWidth(dp(selected || connectedHere ? 2 : 1));
        tile.setStrokeColor(selected || connectedHere ? MINT : 0x33FFFFFF);
        tile.setCardBackgroundColor(connectedHere ? 0x2E34D399 : selected ? 0x2234D399 : 0x14FFFFFF);
        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setRippleColor(android.content.res.ColorStateList.valueOf(0x33FFFFFF));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setPadding(dp(14), 0, dp(12), 0);
        tile.addView(content, new LinearLayout.LayoutParams(-1, -1));

        TextView label = text(countryEndpointLabel(endpoint), 13, selected || connectedHere ? MINT : Color.WHITE, true);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        content.addView(label, new LinearLayout.LayoutParams(0, -2, 1));

        if (connectedHere) {
            View dot = new View(this);
            dot.setBackground(circle(MINT));
            LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(7), dp(7));
            dotParams.setMarginStart(dp(6));
            content.addView(dot, dotParams);
        }

        boolean disabled = countryCardsLocked && !connectedHere;
        tile.setAlpha(disabled ? 0.42f : 1f);
        tile.setEnabled(!countryCardsLocked);
        tile.setClickable(!countryCardsLocked);
        if (!countryCardsLocked) {
            tile.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                selectedCountryIndex = index;
                renderCountryCards();
            });
        } else {
            tile.setOnClickListener(null);
        }
        return tile;
    }

    /** The endpoint of the tunnel that is currently up, so its card can stay highlighted. */
    private String connectedCountryHost() {
        if (isIkeConnected()) {
            JSONObject endpoint = connectedEndpoint("ikev2");
            return endpoint == null ? "" : endpoint.optString("host", "");
        }
        if (isOpenConnectConnected()) {
            JSONObject endpoint = connectedEndpoint("ocserv");
            return endpoint == null ? "" : endpoint.optString("host", "");
        }
        return "";
    }

    private void updateCountryAdapter() {
        renderCountryCards();
    }

    private void selectCountry(String host) {
        if (countryEndpoints.isEmpty()) return;
        if (host != null && !host.isEmpty()) {
            for (int i = 0; i < countryEndpoints.size(); i++) {
                if (host.equalsIgnoreCase(countryEndpoints.get(i).optString("host", ""))) {
                    selectedCountryIndex = i;
                    renderCountryCards();
                    return;
                }
            }
        }
        renderCountryCards();
    }

    /** Shows only the country (plus an index when a country has several entry points). */
    private String countryEndpointLabel(JSONObject server) {
        if (server == null) return "";
        String code = server.optString("countryCode", "");
        String country = localizedCountry(code, server.optString("countryName", ""));
        if (country.isEmpty()) country = LimooUi.text(this, "سرور");
        int sameCountry = 0;
        int index = 0;
        for (JSONObject item : countryEndpoints) {
            if (!item.optString("countryCode", "").equalsIgnoreCase(code)) continue;
            sameCountry++;
            if (sameEndpoint(item, server)) index = sameCountry;
        }
        String flag = countryFlag(code);
        String prefix = flag.isEmpty() ? "" : flag + " ";
        if (sameCountry > 1 && index > 0) {
            String number = englishUi ? String.valueOf(index) : persianDigits(index);
            return prefix + country + " " + number;
        }
        return prefix + country;
    }

    private JSONObject selectedCountry() {
        if (countryEndpoints.isEmpty()) return null;
        if (selectedCountryIndex < 0 || selectedCountryIndex >= countryEndpoints.size()) {
            selectedCountryIndex = 0;
        }
        return countryEndpoints.get(selectedCountryIndex);
    }

    private void connectSelectedCountry() {
        JSONObject endpoint = selectedCountry();
        if (endpoint == null) {
            showConnectionError("سروری برای اتصال پیدا نشد.");
            return;
        }
        if (isIkeConnected() || isOpenConnectConnected()) {
            setDesiredConnection(false);
            if (isIkeActive()) disconnectIke();
            if (isOpenConnectActive()) disconnectOpenConnect();
            updateConnectionUi();
            return;
        }
        if (isConnecting() || attemptSequenceActive) {
            cancelActiveConnection();
            return;
        }
        if (accountCheckInFlight) {
            rejectConnectTap();
            setConnectionMessage("اتصال در حال انجام است…", "برای لغو، دکمه را نگه دار.", BLUE);
            return;
        }
        if (busy) {
            rejectConnectTap();
            setConnectionMessage("در حال آماده‌سازی…", "چند لحظه صبر کن.", BLUE);
            return;
        }
        if (!accountStatusVerified) {
            pendingCountryEndpoint = endpoint;
            connectAfterAccountCheck = true;
            setConnectionMessage("در حال بررسی حساب…", "چند لحظه صبر کن؛ بعد خودکار وصل می‌شویم.", BLUE);
            if (!checkAccountQuietly()) {
                connectAfterAccountCheck = false;
                pendingCountryEndpoint = null;
                rejectConnectTap();
                setConnectionMessage("فعلاً امکان بررسی حساب نیست.", "چند لحظه بعد دوباره بزن.", 0xFFB94358);
            }
            return;
        }
        String blocked = LimooSession.connectionBlockReason(account);
        if (!blocked.isEmpty()) { showConnectionError(blocked); return; }
        showConnectingFeedback();
        beginCountryConnectionSequence(endpoint);
    }

    /**
     * Connects to one chosen country. The protocol is picked by the app: the protocol that last
     * worked for this endpoint first, then the remaining supported protocols. All attempts stay
     * on the same country, so a country that is down never silently turns into another country.
     */
    private void beginCountryConnectionSequence(JSONObject endpoint) {
        setDesiredConnection(true);
        reconnectAttempts = 0;
        cancelAutoReconnect();
        attemptQueue.clear();
        attemptOrigin = "manual-country";
        String host = endpoint.optString("host", "");
        for (String protocol : protocolOrderForHost(host)) {
            JSONObject server = findServer(protocol, host);
            if (server != null) addAttempt(protocol, server);
        }
        if (attemptQueue.isEmpty()) {
            setDesiredConnection(false);
            showConnectionError("این مقصد در دسترس نیست؛ کشور دیگری را انتخاب کن.");
            return;
        }
        startPreparedSequence();
    }

    private List<String> protocolOrderForHost(String host) {
        List<String> order = new ArrayList<>();
        String preferred = !lastConnectedHost.isEmpty() && lastConnectedHost.equalsIgnoreCase(host)
                ? lastConnectedProtocol : preferredProtocol;
        if ("ikev2".equals(preferred) || "ocserv".equals(preferred)) order.add(preferred);
        for (String protocol : new String[]{"ikev2", "ocserv"}) {
            if (!order.contains(protocol)) order.add(protocol);
        }
        return order;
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
        if (attempt == null || attempt.server == null) return;
        for (int i = 0; i < countryEndpoints.size(); i++) {
            if (sameEndpoint(countryEndpoints.get(i), attempt.server)) {
                if (selectedCountryIndex != i) {
                    selectedCountryIndex = i;
                    renderCountryCards();
                }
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
            if ("manual-country".equals(attemptOrigin)) {
                // Every protocol for this country failed. Do not silently move to a different
                // country the user did not pick.
                setDesiredConnection(false);
                showConnectionError("اتصال به این کشور برقرار نشد. کشور دیگری را انتخاب کن.");
            } else {
                showConnectionError("سرور انتخابی پاسخ نداد. وضعیت اینترنت یا سرور رو بررسی کن.");
                if (desiredConnection && autoReconnect) scheduleAutoReconnect(nextReconnectDelay());
            }
            return;
        }
        activeAttempt = attemptQueue.get(attemptIndex);
        selectServer(activeAttempt);
        String protocolName = "ikev2".equals(activeAttempt.protocol) ? "IKEv2" : "OpenConnect";
        String attemptLabel = englishUi
                ? "Attempt " + (attemptIndex + 1) + " of " + attemptQueue.size()
                : "تلاش " + persianDigits(attemptIndex + 1) + " از " + persianDigits(attemptQueue.size());
        setConnectionMessage(attemptLabel + " · " + protocolName,
                "مهلت هر تلاش ۱۵ ثانیه است.", BLUE);
        Runnable start = () -> {
            if (!attemptSequenceActive || activeAttempt == null) return;
            attemptStartedAt = SystemClock.elapsedRealtime();
            attemptFailureHandled = false;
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
        setConnectionMessage("این سرور پاسخ نداد؛ سرور بعدی رو امتحان می‌کنیم.", "", BLUE);
        failActiveAttempt(activeAttempt.protocol);
    }

    private void stopActiveAttempt(String protocol) {
        if ("ikev2".equals(protocol)) disconnectIke();
        else disconnectOpenConnect();
    }

    /**
     * Tears down the attempt that just failed and queues the next one. Disconnecting calls back
     * into {@link #updateConnectionUi()}, so the teardown must never run inline from there: that
     * would recurse (UI update → disconnect → UI update) until the stack overflows.
     */
    private void failActiveAttempt(String protocol) {
        if (attemptFailureHandled) return;
        attemptFailureHandled = true;
        cancelAttemptTimeout();
        waitingForInlineAuth = false;
        lastObservedOcState = OpenConnectManagementThread.STATE_DISCONNECTED;
        stateHandler.postDelayed(() -> {
            if (!attemptSequenceActive) return;
            stopActiveAttempt(protocol);
            stateHandler.postDelayed(this::startNextAttempt, 350);
        }, 20);
    }

    private void finishAttemptSequence() {
        if (!attemptSequenceActive) return;
        cancelAttemptTimeout();
        attemptSequenceActive = false;
        waitingForInlineAuth = false;
        attemptFailureHandled = false;
        activeAttempt = null;
    }

    private void withDisclosure(String protocol, Runnable connect) {
        String key = "limoo_vpn_disclosure_" + protocol;
        if (getPreferences(MODE_PRIVATE).getBoolean(key, false)) { connect.run(); return; }
        new AlertDialog.Builder(this)
                .setTitle(LimooUi.text(this, "دربارهٔ اتصال VPN"))
                .setMessage(LimooUi.text(this, "ترافیک شبکهٔ گوشی از تونل رمزگذاری‌شده به سرور LimooVPN می‌رود."))
                .setNegativeButton(LimooUi.text(this, "فعلاً نه"), (dialog, which) -> {
                    if (attemptSequenceActive) {
                        finishAttemptSequence();
                        setConnectionMessage("اتصال شروع نشد.", "", MUTED);
                    }
                })
                .setPositiveButton(LimooUi.text(this, "متوجه شدم"), (dialog, which) -> {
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
        setConnectionMessage("در حال آماده‌سازی اتصال IKEv2…", "", BLUE);
        updateConnectionUi();
        executor.execute(() -> {
            try {
                JSONObject freshAccount = LimooSession.refresh(this);
                String blocked = LimooSession.connectionBlockReason(freshAccount);
                if (!blocked.isEmpty()) {
                    runOnUiThread(() -> {
                        busy = false;
                        ikeStartRequested = false;
                        account = freshAccount;
                        accountStatusVerified = true;
                        updateAccountSummary(freshAccount);
                        finishAttemptSequence();
                        showConnectionError(blocked);
                    });
                    return;
                }
                byte[] ca = LimooSession.getBytes("/api/portal/ca");
                X509Certificate certificate = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(ca));
                String host = server.getString("host");
                String eapUsername = freshAccount.optString("username", LimooSession.username());
                if (eapUsername.isEmpty() || LimooSession.password().isEmpty())
                    throw new IllegalStateException("اطلاعات ورود IKEv2 کامل نیست؛ از حساب خارج شو و دوباره وارد شو.");
                // Android uses the profile identity for the local IKE/EAP identity. The
                // hostname belongs to the remote server; sending it as our identity makes
                // FreeRADIUS look up the server domain as the account name.
                Ikev2VpnProfile profile = new Ikev2VpnProfile.Builder(host, eapUsername)
                        .setAuthUsernamePassword(eapUsername, LimooSession.password(), certificate)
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
            setConnectionMessage("درخواست اتصال ارسال شد؛ منتظر پاسخ سروریم.", "", BLUE);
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
            String accountUsername = account == null ? LimooSession.username()
                    : account.optString("username", LimooSession.username());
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
            AuthFormHandler.setOneShotCredentials(accountUsername, LimooSession.password());
            pendingOcProfile = profile.getUUIDString();
            setConnectionMessage("در حال شروع OpenConnect…", "", BLUE);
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
            failActiveAttempt(activeAttempt.protocol);
        } else {
            showConnectionError(reason);
            if (desiredConnection && autoReconnect) scheduleAutoReconnect(nextReconnectDelay());
        }
    }

    private void disconnectIke() {
        try {
            vpnManager.stopProvisionedVpnProfile();
            ikeStartRequested = false;
            connectionError = "";
            setConnectionMessage("اتصال IKEv2 در حال قطع شدنه.", "", MUTED);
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
        if (busy || accountCheckInFlight) return;
        busy = true;
        accountStatusVerified = false;
        refreshButton.setEnabled(false);
        setConnectionMessage("در حال دریافت وضعیت حساب…", "", MUTED);
        executor.execute(() -> {
            try {
                JSONObject data = LimooSession.refresh(this);
                runOnUiThread(() -> {
                    account = data;
                    accountStatusVerified = true;
                    lastAccountCheckElapsed = SystemClock.elapsedRealtime();
                    updateAccountSummary(data);
                    updateCountryAdapter();
                    setConnectionMessage("اطلاعات حساب به‌روز شد.", "", MINT);
                });
            } catch (Exception e) {
                DiagnosticReporter.reportHandled(this, e, "profile_refresh_error");
                runOnUiThread(() -> accountStatusVerified = false);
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
                .setTitle(LimooUi.text(this, "خروج از حساب"))
                .setMessage(LimooUi.text(this, "از حساب خارج بشیم و اتصال‌های فعال این برنامه رو قطع کنیم؟"))
                .setNegativeButton(LimooUi.text(this, "ادامهٔ کار"), null)
                .setPositiveButton(LimooUi.text(this, "خروج"), (dialog, which) -> {
                    setDesiredConnection(false);
                    disconnectIke();
                    disconnectOpenConnect();
                    try { vpnManager.deleteProvisionedVpnProfile(); } catch (Exception ignored) { }
                    executor.execute(() -> {
                        LimooSession.logout(this);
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
    private boolean isConnecting() {
        if (attemptSequenceActive || ikeStartRequested) return true;
        if (ikeState() == VpnProfileState.STATE_CONNECTING) return true;
        return ocState == OpenConnectManagementThread.STATE_CONNECTING ||
                ocState == OpenConnectManagementThread.STATE_AUTHENTICATING ||
                ocState == OpenConnectManagementThread.STATE_AUTHENTICATED ||
                ocState == OpenConnectManagementThread.STATE_USER_PROMPT;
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
        boolean connected = ikeConnected || ocConnected;
        String connectedProtocol = ikeConnected ? "ikev2" : "ocserv";
        JSONObject connectedServer = connected ? connectedEndpoint(connectedProtocol) : null;
        updateConnectedMetadata(connected, connectedProtocol, connectedServer);
        // Rebuild the country cards only when the tunnel state or landing host changes: while a
        // tunnel is up every other card must look and behave disabled, and the live one stays lit.
        boolean cardsLockedNow = isIkeActive() || isOpenConnectActive() || attemptSequenceActive;
        String cardsHostNow = connected && connectedServer != null
                ? connectedServer.optString("host", "") : "";
        if (cardsLockedNow != countryCardsLocked ||
                !cardsHostNow.equalsIgnoreCase(renderedCountryHost)) {
            renderedCountryHost = cardsHostNow;
            renderCountryCards();
        }
        trackConnectionTransition(connected, connectedProtocol, connectedServer);
        if (!connected && desiredConnection && autoReconnect && !attemptSequenceActive && !busy
                && !reconnectScheduled && !isFinishing()) {
            scheduleAutoReconnect(1500);
        }

        if (attemptSequenceActive && activeAttempt != null && !attemptFailureHandled) {
            if (ikeConnected || ocConnected) {
                finishAttemptSequence();
            } else if ("ikev2".equals(activeAttempt.protocol) && ike == VpnProfileState.STATE_FAILED) {
                failActiveAttempt("ikev2");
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
                } else if (!waitingForInlineAuth &&
                        ocState == OpenConnectManagementThread.STATE_DISCONNECTED &&
                        (lastObservedOcState == OpenConnectManagementThread.STATE_CONNECTING ||
                                lastObservedOcState == OpenConnectManagementThread.STATE_AUTHENTICATING ||
                                lastObservedOcState == OpenConnectManagementThread.STATE_AUTHENTICATED)) {
                    // The OpenConnect thread failed without a user prompt: move on right away
                    // instead of making the user wait for the attempt timeout.
                    failActiveAttempt("ocserv");
                }
                lastObservedOcState = ocState;
            }
        }

        boolean connectingNow = isConnecting();
        if (connected || (!connectingNow && !accountCheckInFlight)) connectUiStartedAt = 0;
        else if (connectUiStartedAt == 0) connectUiStartedAt = SystemClock.elapsedRealtime();

        if (ikeConnected) {
            setConnectionUi("متصل با IKEv2", "", MINT);
        } else if (ocConnected) {
            setConnectionUi("متصل با OpenConnect", "", MINT);
        } else if (ocState == OpenConnectManagementThread.STATE_USER_PROMPT) {
            setConnectionUi("تکمیل ورود OpenConnect", "فرم ورود همین‌جا باز شده.", BLUE);
        } else if (ikeConnecting || ikeStartRequested) {
            setConnectionUi("در حال اتصال با IKEv2…",
                    (englishUi ? "Negotiating with server · " : "در حال مذاکره با سرور · ") + connectElapsedText(), BLUE);
        } else if (ocState == OpenConnectManagementThread.STATE_CONNECTING ||
                ocState == OpenConnectManagementThread.STATE_AUTHENTICATING ||
                ocState == OpenConnectManagementThread.STATE_AUTHENTICATED) {
            setConnectionUi("در حال اتصال با OpenConnect…",
                    openConnectStateLabel(ocState) + " · " + connectElapsedText(), BLUE);
        } else if (attemptSequenceActive) {
            setConnectionUi("در حال اتصال…",
                    (englishUi ? "Trying the next server · " : "سرور بعدی رو امتحان می‌کنیم · ") + connectElapsedText(), BLUE);
        } else if (accountCheckInFlight) {
            setConnectionUi("در حال بررسی حساب…", "چند لحظه صبر کن؛ بعد خودکار وصل می‌شویم.", BLUE);
        } else if (ike == VpnProfileState.STATE_FAILED) {
            setConnectionUi("اتصال IKEv2 برقرار نشد", connectionError.isEmpty()
                    ? "سرور یا شبکهٔ گوشی پاسخ نداد." : connectionError, 0xFFFF8998);
        } else if (!connectionError.isEmpty()) {
            setConnectionUi("اتصال برقرار نشد", connectionError, 0xFFFF8998);
        } else {
            setConnectionUi(manualMode ? "انتخاب کشور" : "آمادهٔ اتصال", "", MUTED);
        }

        if (countryConnectButton != null) {
            boolean active = isIkeActive() || isOpenConnectActive() || attemptSequenceActive;
            setUiText(countryConnectButton, active ? "قطع اتصال" : "اتصال به این کشور");
            countryConnectButton.setEnabled(!busy);
        }
        if (connectButton != null) {
            boolean checking = accountCheckInFlight && !connected;
            boolean connecting = !connected && (attemptSequenceActive || ikeStartRequested || ikeConnecting ||
                    ocState == OpenConnectManagementThread.STATE_CONNECTING ||
                    ocState == OpenConnectManagementThread.STATE_AUTHENTICATING ||
                    ocState == OpenConnectManagementThread.STATE_AUTHENTICATED ||
                    ocState == OpenConnectManagementThread.STATE_USER_PROMPT);
            boolean active = connecting || checking;
            int color = connected ? MINT : active ? BLUE : connectionError.isEmpty() ? BLUE : 0xFFB94358;
            connectButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
            if (connectionRing != null) connectionRing.setBackground(ring(color));
            String caption;
            if (connected) caption = "قطع اتصال";
            else if (checking) caption = "بررسی حساب";
            else if (connecting) caption = "در حال اتصال";
            else if (!connectionError.isEmpty()) caption = "تلاش دوباره";
            else if (manualMode) caption = "اتصال به کشور";
            else caption = "اتصال";
            setUiText(connectButton, caption);
            connectButton.setContentDescription(LimooUi.text(this, connected ? "قطع اتصال VPN" :
                    active ? "اتصال در حال انجام؛ برای لغو دکمه را نگه دار" :
                    manualMode ? "اتصال به کشور انتخاب‌شده" : "اتصال خودکار VPN"));
            connectButton.setEnabled(!isFinishing());
            if (connectionBusyRing != null) connectionBusyRing.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
            if (connectionPowerIcon != null) {
                connectionPowerIcon.setVisibility(active ? View.INVISIBLE : View.VISIBLE);
                connectionPowerIcon.setAlpha(1f);
            }
            setConnectionPulse(active);
            if (connectionActionLabel != null) {
                connectionActionLabel.setVisibility(connecting ? View.VISIBLE : View.GONE);
                if (connecting) {
                    String label = attemptSequenceActive
                            ? "برای لغو نگه دار"
                            : (englishUi ? "Hold to cancel" : "برای لغو نگه دار");
                    setUiText(connectionActionLabel, label);
                }
                connectionActionLabel.setTextColor(active ? BLUE : MUTED);
            }
        }
        String shortcutState = connected ? LimooConnectionShortcut.CONNECTED :
                (ikeConnecting || ikeStartRequested || attemptSequenceActive ||
                        ocState == OpenConnectManagementThread.STATE_CONNECTING ||
                        ocState == OpenConnectManagementThread.STATE_AUTHENTICATING ||
                        ocState == OpenConnectManagementThread.STATE_AUTHENTICATED)
                        ? LimooConnectionShortcut.CONNECTING : LimooConnectionShortcut.DISCONNECTED;
        String shortcutDetail = connected ? (ikeConnected ? "ikev2" : "ocserv") :
                (ikeConnecting || ikeStartRequested) ? "ikev2" :
                (ocState != OpenConnectManagementThread.STATE_DISCONNECTED) ? "ocserv" :
                attemptSequenceActive && activeAttempt != null ? activeAttempt.protocol :
                connectionError.isEmpty() ? "" : "error";
        LimooConnectionShortcut.publish(this, shortcutState, shortcutDetail);
        if (refreshButton != null) refreshButton.setEnabled(!busy);
    }

    private void setConnectionPulse(boolean active) {
        stateHandler.removeCallbacks(busyPulse);
        if (active) {
            if (connectionBusyRing != null) connectionBusyRing.setVisibility(View.VISIBLE);
            stateHandler.post(busyPulse);
            return;
        }
        if (connectionBusyRing != null) connectionBusyRing.setVisibility(View.INVISIBLE);
        if (connectButton != null) {
            connectButton.setScaleX(1f);
            connectButton.setScaleY(1f);
        }
        if (connectionRing != null) connectionRing.setAlpha(1f);
    }

    private void setDesiredConnection(boolean value) {
        desiredConnection = value;
        LimooConnectionMemory.setDesired(this, value);
        getPreferences(MODE_PRIVATE).edit().putBoolean("desired_connection", value).apply();
        if (!value) cancelAutoReconnect();
    }

    private void cancelAutoReconnect() {
        reconnectScheduled = false;
        stateHandler.removeCallbacks(reconnectRunnable);
    }

    private long nextReconnectDelay() {
        return Math.min(60_000L, 4_000L << Math.min(reconnectAttempts, 4));
    }

    private void scheduleAutoReconnect(long delayMs) {
        if (!autoReconnect || !desiredConnection || reconnectScheduled || isFinishing()) return;
        if (!LimooSession.isAuthenticated()) return;
        if (account != null) {
            String blocked = LimooSession.connectionBlockReason(account);
            if (!blocked.isEmpty()) {
                setDesiredConnection(false);
                return;
            }
        }
        long delay = Math.max(1_000L, delayMs);
        reconnectScheduled = true;
        reconnectAtElapsed = SystemClock.elapsedRealtime() + delay;
        stateHandler.removeCallbacks(reconnectRunnable);
        stateHandler.postDelayed(reconnectRunnable, delay);
        setConnectionMessage("اتصال قطع شد؛ تلاش برای اتصال مجدد…", "", BLUE);
    }

    private void attemptAutoReconnect() {
        reconnectScheduled = false;
        if (!autoReconnect || !desiredConnection || isFinishing()) return;
        if (isIkeActive() || isOpenConnectActive() || attemptSequenceActive || busy) return;
        if (!LimooSession.isAuthenticated()) { goLogin(); return; }
        if (!accountStatusVerified) {
            checkAccountQuietly();
            scheduleAutoReconnect(3_000L);
            return;
        }
        String blocked = LimooSession.connectionBlockReason(account);
        if (!blocked.isEmpty()) {
            setDesiredConnection(false);
            showConnectionError(blocked);
            return;
        }
        reconnectAttempts++;
        beginAutoReconnectSequence();
    }

    private void beginAutoReconnectSequence() {
        attemptQueue.clear();
        JSONObject last = findServer(lastConnectedProtocol, lastConnectedHost);
        if (last != null) addAttempt(lastConnectedProtocol, last);
        if (autoFailover || attemptQueue.isEmpty()) {
            for (String protocol : new String[]{"ikev2", "ocserv"}) {
                JSONArray servers = LimooSession.servers(protocol);
                for (int i = 0; i < servers.length(); i++) {
                    addAttempt(protocol, servers.optJSONObject(i));
                }
            }
        }
        if (attemptQueue.isEmpty()) {
            setDesiredConnection(false);
            showConnectionError("هیچ سرور فعالی برای این حساب پیدا نشد.");
            return;
        }
        setConnectionMessage("در حال اتصال مجدد…", "", BLUE);
        startPreparedSequence();
    }

    private JSONObject findServer(String protocol, String host) {
        if (host == null || host.isEmpty()) return null;
        if (!"ikev2".equals(protocol) && !"ocserv".equals(protocol)) return null;
        JSONArray servers = LimooSession.servers(protocol);
        for (int i = 0; i < servers.length(); i++) {
            JSONObject server = servers.optJSONObject(i);
            if (server != null && host.equalsIgnoreCase(server.optString("host", ""))) return server;
        }
        return null;
    }

    private void trackConnectionTransition(boolean connected, String protocol, JSONObject endpoint) {
        if (connected) {
            if (!hadConnection) {
                reconnectAttempts = 0;
                cancelAutoReconnect();
                setDesiredConnection(true);
                String host = endpoint == null ? "" : endpoint.optString("host", "");
                // Remembering the endpoint that actually connected is what makes the next launch,
                // the big button and the Quick Settings tile return to the same protocol+country.
                if (!protocol.isEmpty() && !host.isEmpty()) rememberPreferred(protocol, host);
            }
        } else if (hadConnection && desiredConnection && autoReconnect
                && !attemptSequenceActive && !busy) {
            scheduleAutoReconnect(nextReconnectDelay());
        }
        hadConnection = connected;
    }

    /** The endpoint backing the protocol that is currently connected (or being attempted). */
    private JSONObject connectedEndpoint(String protocol) {
        if (activeAttempt != null && protocol.equals(activeAttempt.protocol)) return activeAttempt.server;
        JSONObject remembered = findServer(lastConnectedProtocol, lastConnectedHost);
        if (remembered != null && protocol.equals(lastConnectedProtocol)) return remembered;
        return null;
    }

    private void requestQuickSettingsTile() {
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(this, LimooUi.text(this, "برای افزودن کاشی، از ویرایش تنظیمات سریع استفاده کن."), Toast.LENGTH_LONG).show();
            return;
        }
        try {
            StatusBarManager statusBar = getSystemService(StatusBarManager.class);
            if (statusBar == null) return;
            statusBar.requestAddTileService(
                    new ComponentName(this, LimooQuickSettingsTileService.class),
                    LimooUi.text(this, "اتصال Limoo VPN"),
                    android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_power_settings_new_24),
                    getMainExecutor(), result -> {
                        String message = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ? "کاشی اتصال اضافه شد."
                                : result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ? "کاشی اتصال از قبل اضافه شده."
                                : "درخواست افزودن کاشی لغو شد.";
                        Toast.makeText(this, LimooUi.text(this, message), Toast.LENGTH_LONG).show();
                    });
        } catch (Exception error) {
            Toast.makeText(this, LimooUi.text(this, "برای افزودن کاشی، از ویرایش تنظیمات سریع استفاده کن."), Toast.LENGTH_LONG).show();
        }
    }

    private void updateConnectedMetadata(boolean connected, String protocol, JSONObject endpoint) {
        if (!connected) {
            connectedSinceWallClock = 0;
            getPreferences(MODE_PRIVATE).edit().remove("connected_since_wallclock").apply();
            if (connectionCountry != null) {
                // A quiet "last connection" line tells the user what the big button is likely to
                // restore, without adding another block of copy.
                String last = lastKnownCountryLabel();
                connectionCountry.setTextColor(MUTED);
                connectionCountry.setText(last.isEmpty()
                        ? "" : LimooUi.text(this, "آخرین اتصال") + " · " + last);
                connectionCountry.setVisibility(last.isEmpty() ? View.GONE : View.VISIBLE);
            }
            if (connectionDuration != null) connectionDuration.setVisibility(View.GONE);
            return;
        }
        if (connectedSinceWallClock == 0) {
            long saved = getPreferences(MODE_PRIVATE).getLong("connected_since_wallclock", 0);
            connectedSinceWallClock = saved > 0 && saved <= System.currentTimeMillis()
                    ? saved : System.currentTimeMillis();
            getPreferences(MODE_PRIVATE).edit()
                    .putLong("connected_since_wallclock", connectedSinceWallClock).apply();
        }
        if (connectionDuration != null) {
            connectionDuration.setText(LimooUi.text(this, "مدت اتصال ") +
                    formatDuration(System.currentTimeMillis() - connectedSinceWallClock));
        }
        JSONObject server = endpoint;
        if (server == null) server = findServer(protocol, lastConnectedHost);
        if (server == null) server = findServer(lastConnectedProtocol, lastConnectedHost);
        if (connectionCountry != null) {
            String code = server == null ? "" : server.optString("countryCode", "");
            String rawName = server == null ? "" : server.optString("countryName", "");
            String country = localizedCountry(code, rawName);
            String label = country.isEmpty() ? "" : countryFlag(code) + " " + country;
            connectionCountry.setVisibility(View.VISIBLE);
            connectionCountry.setTextColor(MINT);
            connectionCountry.setText(label.isEmpty() ? LimooUi.text(this, "سرور متصل") : label);
        }
        if (connectionDuration != null) connectionDuration.setVisibility(View.VISIBLE);
    }

    /** Country label for the endpoint that last worked, used as the idle "last connection" hint. */
    private String lastKnownCountryLabel() {
        JSONObject server = findServer(lastConnectedProtocol, lastConnectedHost);
        if (server == null) server = findServer("ikev2", lastConnectedHost);
        if (server == null) server = findServer("ocserv", lastConnectedHost);
        if (server == null) return "";
        String code = server.optString("countryCode", "");
        String country = localizedCountry(code, server.optString("countryName", ""));
        if (country.isEmpty()) return "";
        String flag = countryFlag(code);
        return (flag.isEmpty() ? "" : flag + " ") + country;
    }

    private String localizedCountry(String code, String fallback) {
        if ("SE".equalsIgnoreCase(code)) return LimooUi.text(this, "سوئد");
        if ("NL".equalsIgnoreCase(code)) return LimooUi.text(this, "هلند");
        if ("DE".equalsIgnoreCase(code)) return LimooUi.text(this, "آلمان");
        if ("FI".equalsIgnoreCase(code)) return LimooUi.text(this, "فنلاند");
        if ("FR".equalsIgnoreCase(code)) return LimooUi.text(this, "فرانسه");
        if ("GB".equalsIgnoreCase(code) || "UK".equalsIgnoreCase(code)) return LimooUi.text(this, "انگلیس");
        if ("US".equalsIgnoreCase(code)) return LimooUi.text(this, "آمریکا");
        if ("TR".equalsIgnoreCase(code)) return LimooUi.text(this, "ترکیه");
        return fallback == null ? "" : fallback;
    }

    private String formatDuration(long millis) {
        long seconds = Math.max(0, millis / 1000L);
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long remainder = seconds % 60;
        return hours > 0 ? String.format(Locale.US, "%d:%02d:%02d", hours, minutes, remainder)
                : String.format(Locale.US, "%02d:%02d", minutes, remainder);
    }

    private String openConnectStateLabel(int state) {
        switch (state) {
            case OpenConnectManagementThread.STATE_AUTHENTICATING: return LimooUi.text(this, "احراز هویت");
            case OpenConnectManagementThread.STATE_USER_PROMPT: return LimooUi.text(this, "در انتظار ورود");
            case OpenConnectManagementThread.STATE_AUTHENTICATED: return LimooUi.text(this, "ورود تأیید شد");
            case OpenConnectManagementThread.STATE_CONNECTING: return LimooUi.text(this, "در حال اتصال");
            case OpenConnectManagementThread.STATE_CONNECTED: return LimooUi.text(this, "متصل");
            default: return LimooUi.text(this, "آماده");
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
        // Probes are used to rank automatic attempts. Country labels stay clean (country only).
        updateCountryAdapter();
    }

    private void rememberPreferred(String protocol, String host) {
        if (protocol == null || host == null || host.isEmpty()) return;
        preferredProtocol = protocol;
        preferredHost = host;
        lastConnectedProtocol = protocol;
        lastConnectedHost = host;
        LimooConnectionMemory.remember(this, protocol, host);
    }

    private String countryFlag(String code) {
        if (code == null || code.length() != 2) return "";
        String upper = code.toUpperCase(Locale.ROOT);
        int first = 0x1F1E6 + upper.charAt(0) - 'A';
        int second = 0x1F1E6 + upper.charAt(1) - 'A';
        return new String(Character.toChars(first)) + new String(Character.toChars(second));
    }

    private void setConnectionUi(String title, String detail, int color) {
        setUiText(connectionTitle, title);
        setUiText(connectionDetail, detail == null ? "" : detail);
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

    private void setBusy(boolean value) {
        busy = value;
        if (refreshButton != null) refreshButton.setEnabled(!value);
        if (countryConnectButton != null) countryConnectButton.setEnabled(!value);
    }

    private String message(Exception e) {
        return LimooErrors.friendly(this, e);
    }

    private MaterialCardView card() {
        MaterialCardView view = new MaterialCardView(this);
        LimooGlass.card(view, this);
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
        view.setText(LimooUi.text(this, value));
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        view.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        view.setIncludeFontPadding(true);
        if (bold) view.setTypeface(null, Typeface.BOLD);
        return view;
    }

    private void setUiText(TextView view, String value) {
        if (view != null) view.setText(LimooUi.text(this, value));
    }

    private GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    private GradientDrawable ring(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(Color.TRANSPARENT);
        drawable.setStroke(dp(2), color);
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
                setDesiredConnection(false);
                finishAttemptSequence();
                showConnectionError("اجازهٔ اتصال IKEv2 داده نشد.");
            }
        } else if (requestCode == OC_CONSENT) {
            if (resultCode == RESULT_OK) startOpenConnectService();
            else {
                pendingOcProfile = null;
                setDesiredConnection(false);
                AuthFormHandler.clearOneShotCredentials();
                finishAttemptSequence();
                showConnectionError("اجازهٔ اتصال VPN داده نشد.");
            }
        } else if (requestCode == RECEIPT_PICKER && resultCode == RESULT_OK && data != null && data.getData() != null) {
            selectedReceipt = data.getData();
            try {
                int flags = data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
                getContentResolver().takePersistableUriPermission(selectedReceipt, flags);
            } catch (Exception ignored) { }
            renderPurchaseSheet();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (!LimooSession.isAuthenticated()) { goLogin(); return; }
        // The Quick Settings tile runs in this same process but outside the activity, so pick up
        // its explicit disconnect (or reconnect) before the polling loop acts on a stale intent.
        desiredConnection = LimooConnectionMemory.desired(this, desiredConnection);
        if (!desiredConnection) cancelAutoReconnect();
        bindOpenConnect();
        if (quickTogglePending) {
            quickTogglePending = false;
            stateHandler.postDelayed(this::runQuickToggle, 850);
        }
        stateHandler.removeCallbacks(statePoll);
        stateHandler.post(statePoll);
        if (SystemClock.elapsedRealtime() - lastAccountCheckElapsed > 60_000L) checkAccountQuietly();
    }

    private void runQuickToggle() {
        if (isIkeActive() || isOpenConnectActive() || attemptSequenceActive) {
            onPrimaryConnectClick();
            return;
        }
        if (!LimooSession.isAuthenticated()) { goLogin(); return; }
        if (!accountStatusVerified) { checkAccountQuietly(); return; }
        String blocked = LimooSession.connectionBlockReason(account);
        if (!blocked.isEmpty()) { showConnectionError(blocked); return; }
        beginAutomaticConnectionSequence();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (LimooConnectionShortcut.ACTION_SHOW_SHORTCUT_ERROR.equals(intent.getAction())) {
            String error = intent.getStringExtra(LimooConnectionShortcut.EXTRA_SHORTCUT_ERROR);
            if (error != null) showConnectionError(error);
            return;
        }
        if (LimooConnectionShortcut.isQuickToggle(intent)) {
            quickTogglePending = true;
            if (!isFinishing()) onResumeShortcutToggle();
        }
    }

    private void onResumeShortcutToggle() {
        if (quickTogglePending) {
            quickTogglePending = false;
            stateHandler.postDelayed(this::runQuickToggle, 500);
        }
    }

    @Override protected void onPause() {
        stateHandler.removeCallbacks(statePoll);
        setConnectionPulse(false);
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
        setConnectionPulse(false);
        executor.shutdownNow();
        probeExecutor.shutdownNow();
        super.onDestroy();
    }

    /** Thin comet-style arc that spins around the big button while a connection is negotiated. */
    private static final class BusyArcDrawable extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint =
                new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF oval = new android.graphics.RectF();
        private final int color;
        private final float strokeWidth;

        BusyArcDrawable(int color, float strokeWidth) {
            this.color = color;
            this.strokeWidth = strokeWidth;
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(strokeWidth);
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        }

        @Override public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            float inset = strokeWidth / 2f + 1f;
            oval.set(bounds.left + inset, bounds.top + inset,
                    bounds.right - inset, bounds.bottom - inset);
            int transparent = color & 0x00FFFFFF;
            paint.setShader(new android.graphics.SweepGradient(oval.centerX(), oval.centerY(),
                    new int[]{transparent, color, color}, new float[]{0f, 0.6f, 1f}));
            canvas.drawArc(oval, -90f, 280f, false, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }

        @Override public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
}
