package app.openconnect;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Ikev2VpnProfile;
import android.net.VpnManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;


import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.openconnect.api.GrantPermissionsActivity;
import app.openconnect.core.OpenVpnService;
import app.openconnect.core.ProfileManager;

public class LimooDashboardActivity extends Activity {
    private static final int IKE_CONSENT = 701;
    private static final int INK = 0xFF091326;
    private static final int CARD = 0xFF13233C;
    private static final int BLUE = 0xFF4E88FF;
    private static final int MINT = 0xFF62E0C0;
    private static final int MUTED = 0xFF9DAFC8;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private VpnManager vpnManager;
    private Spinner ikeServers;
    private Spinner ocServers;
    private TextView status;
    private MaterialButton ikeButton;
    private MaterialButton ocButton;
    private MaterialButton refreshButton;
    private boolean busy;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!LimooSession.isAuthenticated()) { goLogin(); return; }
        Window w = getWindow(); w.setStatusBarColor(0xFF102343); w.setNavigationBarColor(INK);
        vpnManager = getSystemService(VpnManager.class);
        buildScreen(LimooSession.profile());
    }

    private void buildScreen(JSONObject data) {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF102343, INK}));
        LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(dp(20), dp(18), dp(20), dp(28));
        scroll.addView(page);

        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL); header.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout who = new LinearLayout(this); who.setOrientation(LinearLayout.VERTICAL);
        who.addView(text("سلام، " + data.optString("username", LimooSession.username()), 19, Color.WHITE, true));
        who.addView(text("حساب LimooVPN", 12, MUTED, false));
        header.addView(who, new LinearLayout.LayoutParams(0, -2, 1));
        MaterialButton logout = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        logout.setText("خروج"); logout.setTextSize(12); logout.setOnClickListener(v -> logout()); header.addView(logout);
        page.addView(header);

        MaterialCardView usage = card(); LinearLayout usageBody = vertical(dp(17)); usage.addView(usageBody);
        LinearLayout usageHead = new LinearLayout(this); usageHead.setGravity(Gravity.CENTER_VERTICAL);
        usageHead.addView(text("مصرف اینترنت", 13, MUTED, false), new LinearLayout.LayoutParams(0, -2, 1));
        refreshButton = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        refreshButton.setText("به‌روزرسانی"); refreshButton.setTextSize(11); refreshButton.setInsetTop(0); refreshButton.setInsetBottom(0);
        usageHead.addView(refreshButton); usageBody.addView(usageHead);
        long used = Math.max(0, data.optLong("usedBytes", 0)); long quota = Math.max(0, data.optLong("quotaBytes", 0));
        usageBody.addView(text(gb(used) + " GB  از  " + (quota == 0 ? "نامحدود" : gb(quota) + " GB"), 21, Color.WHITE, true));
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000); progress.setProgress(quota == 0 ? 0 : (int)Math.min(1000, used * 1000.0 / quota));
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, dp(6)); pp.topMargin = dp(12); pp.bottomMargin = dp(10); usageBody.addView(progress, pp);
        usageBody.addView(text(data.optBoolean("enabled") ? "حساب فعاله" : "حساب غیرفعاله", 12,
                data.optBoolean("enabled") ? MINT : 0xFFFF8998, true));
        long expires = data.optLong("expiresAt", 0);
        if (expires > 0) usageBody.addView(text("اعتبار تا " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date(expires * 1000)), 12, MUTED, false));
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(-1, -2); up.topMargin = dp(20); page.addView(usage, up);
        refreshButton.setOnClickListener(v -> refresh());

        TextView protocolTitle = text("روش اتصال", 16, Color.WHITE, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2); tp.topMargin = dp(22); page.addView(protocolTitle, tp);

        JSONArray protocols = data.optJSONArray("protocols");
        boolean hasIke = hasProtocol(protocols, "ikev2") && LimooSession.servers("ikev2").length() > 0;
        boolean hasOc = hasProtocol(protocols, "ocserv") && LimooSession.servers("ocserv").length() > 0;
        if (hasIke) addProtocolCard(page, "IKEv2", "اتصال داخلی اندروید؛ نصب برنامهٔ دیگری لازم نیست.", true);
        if (hasOc) addProtocolCard(page, "OpenConnect", "اتصال امن به سرورهای OpenConnect شما.", false);
        if (!hasIke && !hasOc) {
            MaterialCardView none = card(); LinearLayout n = vertical(dp(16)); none.addView(n);
            n.addView(text("پروتکل فعالی برای این حساب پیدا نشد.", 14, Color.WHITE, true));
            n.addView(text("اگر تازه حساب خریدی، صفحه رو به‌روزرسانی کن یا با پشتیبانی تماس بگیر.", 12, MUTED, false));
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2); np.topMargin = dp(13); page.addView(none, np);
        }

        status = text("اتصال VPN با اجازهٔ خودت از اندروید فعال می‌شه.", 12, MUTED, false);
        status.setGravity(Gravity.CENTER); status.setPadding(dp(8), dp(18), dp(8), dp(6)); page.addView(status);
        setContentView(scroll);
    }

    private void addProtocolCard(LinearLayout page, String title, String subtitle, boolean ike) {
        MaterialCardView card = card(); LinearLayout body = vertical(dp(16)); card.addView(body);
        body.addView(text(title, 17, Color.WHITE, true));
        TextView hint = text(subtitle, 12, MUTED, false); LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2); hp.topMargin = dp(4); body.addView(hint, hp);
        Spinner spinner = new Spinner(this);
        JSONArray servers = LimooSession.servers(ike ? "ikev2" : "ocserv");
        String[] labels = new String[servers.length()];
        for (int i=0; i<servers.length(); i++) {
            JSONObject s=servers.optJSONObject(i);
            labels[i] = ("secondary".equals(s.optString("id")) ? "جایگزین" : "اصلی") + "  ·  " + s.optString("host");
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); spinner.setAdapter(adapter);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(52)); sp.topMargin = dp(12); body.addView(spinner, sp);
        MaterialButton button = new MaterialButton(this); button.setText("اتصال"); button.setTextSize(14); button.setCornerRadius(dp(15));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(52)); bp.topMargin = dp(9); body.addView(button, bp);
        if (ike) { ikeServers = spinner; ikeButton = button; button.setOnClickListener(v -> withDisclosure("ikev2", () -> connectIke(selected(LimooSession.servers("ikev2"), ikeServers)))); }
        else { ocServers = spinner; ocButton = button; button.setOnClickListener(v -> withDisclosure("ocserv", () -> connectOpenConnect(selected(LimooSession.servers("ocserv"), ocServers)))); }
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2); cp.topMargin = dp(12); page.addView(card, cp);
    }

    private JSONObject selected(JSONArray items, Spinner spinner) {
        int index = spinner == null ? 0 : Math.max(0, spinner.getSelectedItemPosition());
        return items.optJSONObject(index);
    }

    private void withDisclosure(String protocol, Runnable connect) {
        String key = "limoo_vpn_disclosure_" + protocol;
        if (getPreferences(MODE_PRIVATE).getBoolean(key, false)) { connect.run(); return; }
        new AlertDialog.Builder(this)
                .setTitle("دربارهٔ اتصال VPN")
                .setMessage("با اتصال، اندروید ترافیک شبکهٔ دستگاهت رو از تونل رمزگذاری‌شده به سرور انتخابی LimooVPN می‌فرسته تا به اینترنت وصل بشی. این برنامه برای برقرار کردن همین اتصال از سرویس VPN اندروید استفاده می‌کنه.")
                .setNegativeButton("فعلاً نه", (dialog, which) -> { })
                .setPositiveButton("متوجه شدم، ادامه بده", (dialog, which) -> {
                    getPreferences(MODE_PRIVATE).edit().putBoolean(key, true).apply(); connect.run();
                }).show();
    }

    private void connectIke(JSONObject server) {
        if (busy) return;
        if (Build.VERSION.SDK_INT < 30) { toast("اتصال داخلی IKEv2 به Android 11 یا جدیدتر نیاز داره."); return; }
        if (server == null || !LimooSession.isAuthenticated()) { toast("نشست کاربری معتبر نیست."); return; }
        setBusy(true); setStatus("در حال آماده‌کردن IKEv2…", MUTED);
        executor.execute(() -> {
            try {
                byte[] ca = LimooSession.getBytes("/api/portal/ca");
                X509Certificate certificate = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(ca));
                String host = server.getString("host");
                Ikev2VpnProfile profile = new Ikev2VpnProfile.Builder(host, host)
                        .setAuthUsernamePassword(LimooSession.username(), LimooSession.password(), certificate)
                        .setBypassable(false).setMetered(false).build();
                runOnUiThread(() -> {
                    try {
                        Intent consent = vpnManager.provisionVpnProfile(profile);
                        if (consent == null) startIkeSession();
                        else startActivityForResult(consent, IKE_CONSENT);
                    } catch (Exception e) { setBusy(false); setStatus(message(e), 0xFFFF8998); }
                });
            } catch (Exception e) { runOnUiThread(() -> { setBusy(false); setStatus(message(e), 0xFFFF8998); }); }
        });
    }

    private void startIkeSession() {
        try {
            if (Build.VERSION.SDK_INT >= 33) vpnManager.startProvisionedVpnProfileSession();
            else vpnManager.startProvisionedVpnProfile();
            setStatus("درخواست اتصال IKEv2 ارسال شد. وضعیت رو از اعلان VPN اندروید ببین.", MINT);
        } catch (Exception e) { setStatus(message(e), 0xFFFF8998); }
        setBusy(false);
    }

    private void connectOpenConnect(JSONObject server) {
        if (busy) return;
        if (server == null || !LimooSession.isAuthenticated()) { toast("نشست کاربری معتبر نیست."); return; }
        try {
            String url = server.getString("url");
            app.openconnect.VpnProfile profile = null;
            for (app.openconnect.VpnProfile existing : ProfileManager.getProfiles()) {
                if (url.equals(existing.mPrefs.getString("server_address", ""))) { profile = existing; break; }
            }
            if (profile == null) profile = ProfileManager.create(url);
            profile.mPrefs.edit().putBoolean("disable_username_caching", true).apply();
            AuthFormHandler.setOneShotCredentials(LimooSession.username(), LimooSession.password());
            Intent intent = new Intent(this, GrantPermissionsActivity.class);
            intent.putExtra(getPackageName() + GrantPermissionsActivity.EXTRA_UUID, profile.getUUIDString());
            startActivity(intent);
            setStatus("OpenConnect شروع شد؛ در اولین بار اجازهٔ VPN اندروید رو تأیید کن.", MINT);
        } catch (Exception e) { setStatus(message(e), 0xFFFF8998); }
    }

    private void refresh() {
        if (busy) return;
        setBusy(true); setStatus("در حال دریافت وضعیت حساب…", MUTED);
        executor.execute(() -> {
            try {
                JSONObject data = LimooSession.refresh();
                runOnUiThread(() -> { buildScreen(data); setStatus("اطلاعات حساب به‌روز شد.", MINT); });
            } catch (Exception e) { runOnUiThread(() -> setStatus(message(e), 0xFFFF8998)); }
            finally { runOnUiThread(() -> setBusy(false)); }
        });
    }

    private void logout() {
        new AlertDialog.Builder(this).setTitle("خروج از حساب")
                .setMessage("از حساب خارج بشیم و اتصال‌های فعال این برنامه رو قطع کنیم؟")
                .setNegativeButton("ادامهٔ کار", null)
                .setPositiveButton("خروج", (d, w) -> {
                    setBusy(true);
                    try { vpnManager.stopProvisionedVpnProfile(); vpnManager.deleteProvisionedVpnProfile(); } catch (Exception ignored) { }
                    Intent stop = new Intent(this, OpenVpnService.class); stop.setAction(OpenVpnService.ACTION_STOP_LIMOO);
                    startService(stop);
                    executor.execute(() -> { LimooSession.logout(); runOnUiThread(() -> goLogin()); });
                }).show();
    }

    private void goLogin() {
        startActivity(new Intent(this, LimooLoginActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
    }

    private boolean hasProtocol(JSONArray list, String value) {
        if (list == null) return false;
        for (int i=0; i<list.length(); i++) if (value.equals(list.optString(i))) return true;
        return false;
    }

    private void setBusy(boolean value) { busy = value; if (ikeButton != null) ikeButton.setEnabled(!value); if (ocButton != null) ocButton.setEnabled(!value); if (refreshButton != null) refreshButton.setEnabled(!value); }
    private void setStatus(String value, int color) { if (status != null) { status.setText(value); status.setTextColor(color); } }
    private void toast(String value) { Toast.makeText(this, value, Toast.LENGTH_LONG).show(); }
    private String message(Exception e) { return e.getMessage() == null ? "اتصال ناموفق بود؛ دوباره تلاش کن." : e.getMessage(); }
    private MaterialCardView card() { MaterialCardView v = new MaterialCardView(this); v.setCardBackgroundColor(CARD); v.setRadius(dp(21)); v.setCardElevation(dp(2)); return v; }
    private LinearLayout vertical(int padding) { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); v.setPadding(padding,padding,padding,padding); return v; }
    private TextView text(String value, int size, int color, boolean bold) { TextView v = new TextView(this); v.setText(value); v.setTextSize(size); v.setTextColor(color); if (bold) v.setTypeface(null, Typeface.BOLD); return v; }
    private String gb(long bytes) { return String.format(Locale.US, "%.1f", bytes / 1_000_000_000.0); }
    private int dp(float value) { return (int)(value * getResources().getDisplayMetrics().density + .5f); }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == IKE_CONSENT) {
            if (resultCode == RESULT_OK) startIkeSession();
            else { setBusy(false); setStatus("اجازهٔ اتصال داده نشد.", 0xFFFF8998); }
        }
    }

    @Override protected void onResume() { super.onResume(); if (!LimooSession.isAuthenticated()) goLogin(); }
    @Override protected void onDestroy() { executor.shutdownNow(); super.onDestroy(); }
}
