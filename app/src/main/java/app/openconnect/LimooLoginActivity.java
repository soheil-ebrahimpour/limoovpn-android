package app.openconnect;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LimooLoginActivity extends Activity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private TextInputEditText usernameInput;
    private TextInputEditText passwordInput;
    private MaterialButton loginButton;
    private TextView errorText;
    private boolean restoreRetryAvailable;
    private boolean quickToggleRequested;
    private String shortcutError;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        quickToggleRequested = LimooConnectionShortcut.isQuickToggle(getIntent());
        shortcutError = getIntent() == null ? null : getIntent().getStringExtra(LimooConnectionShortcut.EXTRA_SHORTCUT_ERROR);
        DiagnosticReporter.breadcrumb("login_screen");
        DiagnosticReporter.setEnabled(this, false);
        setBars();
        if (LimooSession.isAuthenticated()) { openDashboard(); return; }
        if (LimooSession.hasSavedCredentials(this)) {
            setContentView(buildCheckingPage());
            restoreSilently();
        } else {
            setContentView(buildPage());
        }
    }

    private void setBars() {
        Window window = getWindow();
        window.setStatusBarColor(Color.rgb(12, 28, 51));
        window.setNavigationBarColor(Color.rgb(9, 19, 38));
        window.getDecorView().setSystemUiVisibility(0);
    }

    private View buildPage() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(16, 35, 67), Color.rgb(9, 19, 38)}));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(LimooUi.isEnglish(this) ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        content.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.CENTER_VERTICAL);
        content.setPadding(dp(20), dp(24), dp(20), dp(24));
        scroll.addView(content);

        TextView languageToggle = text(LimooUi.isEnglish(this) ? "فارسی" : "English", 12, 0xFF5A9BFF, true);
        languageToggle.setGravity(Gravity.CENTER);
        languageToggle.setPadding(dp(10), 0, dp(10), 0);
        languageToggle.setBackground(roundRect(0xFF1A3553, dp(14)));
        languageToggle.setClickable(true);
        languageToggle.setFocusable(true);
        LinearLayout.LayoutParams languageParams = new LinearLayout.LayoutParams(-2, dp(40));
        languageParams.gravity = Gravity.END;
        content.addView(languageToggle, languageParams);
        languageToggle.setOnClickListener(v -> {
            LimooUi.setEnglish(this, !LimooUi.isEnglish(this));
            setContentView(buildPage());
        });

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_brand_mark_legacy);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setPadding(dp(6), dp(7), dp(6), dp(7));
        logo.setBackground(roundRect(0xFFEAF1FF, dp(22)));
        logo.setElevation(dp(8));
        content.addView(logo, new LinearLayout.LayoutParams(dp(104), dp(82)));

        TextView title = text("اتصال امن، ساده و یک‌جا", 24, Color.WHITE, true);
        title.setGravity(Gravity.CENTER); title.setPadding(0, dp(24), 0, dp(7)); content.addView(title);
        TextView subtitle = text("برای ادامه وارد حساب LimooVPN شو", 14, 0xFF9DAFC8, false);
        subtitle.setGravity(Gravity.CENTER); content.addView(subtitle);

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(0xFF13233C); card.setRadius(dp(22)); card.setCardElevation(dp(3));
        LinearLayout fields = new LinearLayout(this); fields.setOrientation(LinearLayout.VERTICAL); fields.setPadding(dp(18), dp(18), dp(18), dp(18));
        card.addView(fields);
        content.addView(card, new LinearLayout.LayoutParams(-1, -2) {{ topMargin = dp(26); }});

        if (restoreRetryAvailable) {
            TextView savedHint = text("حساب ورود قبلی به‌صورت امن روی گوشی نگه‌داری شده؛ اول بدون واردکردن رمز دوباره بررسیش کن.",
                    12, 0xFF9DAFC8, false);
            savedHint.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams savedHintParams = matchWrap();
            savedHintParams.bottomMargin = dp(8);
            fields.addView(savedHint, 0, savedHintParams);
            MaterialButton retry = new MaterialButton(this);
            retry.setText(LimooUi.text(this, "بررسی دوبارهٔ حساب"));
            retry.setMinHeight(dp(46));
            retry.setOnClickListener(v -> {
                setContentView(buildCheckingPage());
                restoreSilently();
            });
            fields.addView(retry, 1, matchWrap());
        }

        TextInputLayout userLayout = new TextInputLayout(this); userLayout.setHint(LimooUi.text(this, "نام کاربری")); userLayout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        usernameInput = new TextInputEditText(this); usernameInput.setSingleLine(true); usernameInput.setTextColor(Color.WHITE); usernameInput.setTextDirection(View.TEXT_DIRECTION_LTR); usernameInput.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); userLayout.addView(usernameInput);
        fields.addView(userLayout, matchWrap());

        TextInputLayout passLayout = new TextInputLayout(this); passLayout.setHint(LimooUi.text(this, "رمز عبور حساب")); passLayout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        passLayout.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        passwordInput = new TextInputEditText(this); passwordInput.setSingleLine(true); passwordInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD); passwordInput.setTextColor(Color.WHITE); passwordInput.setTextDirection(View.TEXT_DIRECTION_LTR); passwordInput.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); passLayout.addView(passwordInput);
        LinearLayout.LayoutParams passParams = matchWrap(); passParams.topMargin = dp(14); fields.addView(passLayout, passParams);

        errorText = text("", 13, 0xFFFF8998, false); errorText.setVisibility(View.GONE);
        fields.addView(errorText, matchWrap());
        loginButton = new MaterialButton(this); loginButton.setText(LimooUi.text(this, "ورود به حساب")); loginButton.setTextSize(15); loginButton.setCornerRadius(dp(15));
        LinearLayout.LayoutParams buttonParams = matchWrap(); buttonParams.height = dp(52); buttonParams.topMargin = dp(16); fields.addView(loginButton, buttonParams);
        loginButton.setOnClickListener(v -> login());
        passwordInput.setOnEditorActionListener((v, actionId, event) -> { login(); return true; });

        TextView privacy = text("برای اینکه هر بار دوباره رمز ندی، اطلاعات ورود به‌صورت رمزگذاری‌شده در فضای امن اندروید نگه‌داری می‌شن و نشست حساب در پس‌زمینه بررسی می‌شه.", 11, 0xFF9DAFC8, false);
        privacy.setGravity(Gravity.CENTER); privacy.setPadding(dp(14), dp(17), dp(14), 0); content.addView(privacy);
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            child.setAlpha(0f);
            child.setTranslationY(dp(12));
            child.animate().alpha(1f).translationY(0f).setStartDelay(i * 55L).setDuration(360L).start();
        }
        return scroll;
    }

    private void login() {
        String username = usernameInput.getText() == null ? "" : usernameInput.getText().toString().trim();
        String password = passwordInput.getText() == null ? "" : passwordInput.getText().toString();
        if (username.isEmpty() || password.isEmpty()) { showError("نام کاربری و رمز عبور رو وارد کن."); return; }
        setBusy(true); showError("");
        executor.execute(() -> {
            try {
                LimooSession.login(this, username, password);
                runOnUiThread(this::openDashboard);
            } catch (Exception e) {
                runOnUiThread(() -> { setBusy(false); showError(e.getMessage() == null ? "ورود انجام نشد. دوباره تلاش کن." : e.getMessage()); });
            }
        });
    }

    private View buildCheckingPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLayoutDirection(LimooUi.isEnglish(this) ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        page.setGravity(Gravity.CENTER);
        page.setPadding(dp(28), dp(24), dp(28), dp(24));
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(16, 35, 67), Color.rgb(9, 19, 38)}));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_brand_mark_legacy);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setPadding(dp(6), dp(7), dp(6), dp(7));
        logo.setBackground(roundRect(0xFFEAF1FF, dp(22)));
        page.addView(logo, new LinearLayout.LayoutParams(dp(100), dp(78)));
        TextView title = text("در حال بررسی حسابت…", 19, Color.WHITE, true);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = matchWrap();
        titleParams.topMargin = dp(22);
        page.addView(title, titleParams);
        TextView detail = text("وضعیت اشتراک و دسترسی اتصال رو بی‌صدا بررسی می‌کنیم.",
                13, 0xFF9DAFC8, false);
        detail.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams detailParams = matchWrap();
        detailParams.topMargin = dp(8);
        page.addView(detail, detailParams);
        android.widget.ProgressBar progress = new android.widget.ProgressBar(this);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(dp(34), dp(34));
        progressParams.topMargin = dp(22);
        page.addView(progress, progressParams);
        return page;
    }

    private void restoreSilently() {
        executor.execute(() -> {
            try {
                boolean restored = LimooSession.restore(this);
                runOnUiThread(() -> {
                    if (restored) openDashboard();
                    else {
                        restoreRetryAvailable = false;
                        setContentView(buildPage());
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    restoreRetryAvailable = LimooSession.hasSavedCredentials(this);
                    setContentView(buildPage());
                    String message = error instanceof LimooSession.ApiException &&
                            ((LimooSession.ApiException) error).statusCode == 401
                            ? "اطلاعات ورود قبلی معتبر نیست؛ رمز حسابت رو به‌روز کن."
                            : "الان به سرور دسترسی نداریم؛ حساب امن روی گوشی باقی مونده. دوباره تلاش کن.";
                    showError(message);
                });
            }
        });
    }

    private void openDashboard() {
        Intent dashboard = new Intent(this, LimooDashboardActivity.class);
        if (quickToggleRequested) dashboard.setAction(LimooConnectionShortcut.ACTION_QUICK_TOGGLE);
        else if (shortcutError != null) {
            dashboard.setAction(LimooConnectionShortcut.ACTION_SHOW_SHORTCUT_ERROR);
            dashboard.putExtra(LimooConnectionShortcut.EXTRA_SHORTCUT_ERROR, shortcutError);
        }
        dashboard.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(dashboard);
        finish();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        quickToggleRequested = LimooConnectionShortcut.isQuickToggle(intent);
        shortcutError = intent.getStringExtra(LimooConnectionShortcut.EXTRA_SHORTCUT_ERROR);
        if (LimooSession.isAuthenticated()) openDashboard();
    }

    private void showError(String text) {
        errorText.setText(LimooUi.text(this, text)); errorText.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void setBusy(boolean busy) {
        loginButton.setEnabled(!busy);
        loginButton.setText(LimooUi.text(this, busy ? "در حال ورود…" : "ورود به حساب"));
    }

    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(-1, -2); }
    private int dp(float value) { return (int)(value * getResources().getDisplayMetrics().density + .5f); }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView tv = new TextView(this); tv.setText(LimooUi.text(this, value)); tv.setTextSize(size); tv.setTextColor(color);
        tv.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        tv.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        if (bold) tv.setTypeface(null, Typeface.BOLD); return tv;
    }
    private GradientDrawable circle(int color) {
        GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL); d.setColor(color); return d;
    }
    private GradientDrawable roundRect(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(radius); return d;
    }

    @Override protected void onDestroy() { executor.shutdownNow(); super.onDestroy(); }
}
