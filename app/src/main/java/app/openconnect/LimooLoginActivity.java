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
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (android.os.Build.VERSION.SDK_INT >= 29) window.setNavigationBarContrastEnforced(false);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false);
        androidx.core.view.WindowInsetsControllerCompat bars =
                androidx.core.view.WindowCompat.getInsetsController(window, window.getDecorView());
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(false);
    }

    private void applyInsets(View root) {
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            androidx.core.graphics.Insets safe = windowInsets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars()
                            | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return windowInsets;
        });
        androidx.core.view.ViewCompat.requestApplyInsets(root);
    }

    private View buildPage() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackground(LimooGlass.backdrop(this));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(LimooUi.isEnglish(this) ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        content.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.CENTER_VERTICAL);
        content.setPadding(dp(20), dp(24), dp(20), dp(24));
        scroll.addView(content);

        TextView languageToggle = text(LimooUi.isEnglish(this) ? "فارسی" : "English", 12, 0xFF5A9BFF, true);
        languageToggle.setGravity(Gravity.CENTER);
        languageToggle.setPadding(dp(14), 0, dp(14), 0);
        languageToggle.setBackground(LimooGlass.glassPill(this, 0x1FFFFFFF));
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
        logo.setBackground(LimooGlass.glass(this, 24, 0xEAF1FF, 0xD9E7FF, 0x66FFFFFF));
        logo.setElevation(dp(10));
        content.addView(logo, new LinearLayout.LayoutParams(dp(104), dp(82)));

        TextView title = text("اتصال امن، ساده و یک‌جا", 24, Color.WHITE, true);
        title.setGravity(Gravity.CENTER); title.setPadding(0, dp(24), 0, dp(7)); content.addView(title);
        TextView subtitle = text("برای ادامه وارد حساب LimooVPN شو", 14, LimooGlass.MUTED, false);
        subtitle.setGravity(Gravity.CENTER); content.addView(subtitle);

        MaterialCardView card = new MaterialCardView(this);
        LimooGlass.card(card, this, 28, 0x2EFFFFFF, 0x52FFFFFF);
        card.setCardElevation(dp(6));
        LinearLayout fields = new LinearLayout(this); fields.setOrientation(LinearLayout.VERTICAL); fields.setPadding(dp(18), dp(18), dp(18), dp(18));
        card.addView(fields);
        content.addView(card, new LinearLayout.LayoutParams(-1, -2) {{ topMargin = dp(26); }});

        if (restoreRetryAvailable) {
            TextView savedHint = text("حساب قبلی روی این گوشی ذخیره شده.",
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

        // The field shell follows the UI language (RTL in Persian, LTR in English), while the
        // credential text itself stays LTR. Keeping the shell and the input on the same layout
        // direction is what makes Material reserve room for the password eye icon; forcing the
        // input to LTR in an RTL shell used to push typed characters underneath the icon.
        int fieldDirection = LimooUi.isEnglish(this) ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL;

        TextInputLayout userLayout = new TextInputLayout(this); userLayout.setHint(LimooUi.text(this, "نام کاربری")); LimooGlass.input(userLayout, this);
        userLayout.setLayoutDirection(fieldDirection);
        usernameInput = new TextInputEditText(this); usernameInput.setSingleLine(true); usernameInput.setTextColor(Color.WHITE); usernameInput.setTextDirection(View.TEXT_DIRECTION_LTR);
        // Autofill often injects the phone number as the username, which the portal rejects.
        usernameInput.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        usernameInput.setAutofillHints(new String[0]);
        userLayout.addView(usernameInput);
        fields.addView(userLayout, matchWrap());

        TextInputLayout passLayout = new TextInputLayout(this); passLayout.setHint(LimooUi.text(this, "رمز عبور حساب")); LimooGlass.input(passLayout, this);
        passLayout.setLayoutDirection(fieldDirection);
        passLayout.setEndIconTintList(android.content.res.ColorStateList.valueOf(0xFFA7B5C9));
        passLayout.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        passwordInput = new TextInputEditText(this); passwordInput.setSingleLine(true); passwordInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD); passwordInput.setTextColor(Color.WHITE); passwordInput.setTextDirection(View.TEXT_DIRECTION_LTR); passLayout.addView(passwordInput);
        LinearLayout.LayoutParams passParams = matchWrap(); passParams.topMargin = dp(14); fields.addView(passLayout, passParams);

        errorText = text("", 13, 0xFFFF8998, false); errorText.setVisibility(View.GONE);
        fields.addView(errorText, matchWrap());
        loginButton = new MaterialButton(this); loginButton.setText(LimooUi.text(this, "ورود به حساب")); loginButton.setTextSize(15); loginButton.setInsetTop(0); loginButton.setInsetBottom(0);
        LimooGlass.primaryButton(loginButton, this);
        LinearLayout.LayoutParams buttonParams = matchWrap(); buttonParams.height = dp(52); buttonParams.topMargin = dp(18); fields.addView(loginButton, buttonParams);
        loginButton.setOnClickListener(v -> login());
        passwordInput.setOnEditorActionListener((v, actionId, event) -> { login(); return true; });

        TextView privacy = text("اطلاعات ورود فقط روی همین گوشی و به‌صورت رمزنگاری‌شده نگه‌داری می‌شه.", 11, LimooGlass.MUTED_DIM, false);
        privacy.setGravity(Gravity.CENTER); privacy.setPadding(dp(14), dp(18), dp(14), 0); content.addView(privacy);
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            child.setAlpha(0f);
            child.setTranslationY(dp(12));
            child.animate().alpha(1f).translationY(0f).setStartDelay(i * 55L).setDuration(360L).start();
        }
        applyInsets(scroll);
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
                runOnUiThread(() -> { setBusy(false); showError(LimooErrors.friendly(this, e)); });
            }
        });
    }

    private View buildCheckingPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLayoutDirection(LimooUi.isEnglish(this) ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        page.setGravity(Gravity.CENTER);
        page.setPadding(dp(28), dp(24), dp(28), dp(24));
        page.setBackground(LimooGlass.backdrop(this));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_brand_mark_legacy);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setPadding(dp(6), dp(7), dp(6), dp(7));
        logo.setBackground(LimooGlass.glass(this, 24, 0xEAF1FF, 0xD9E7FF, 0x66FFFFFF));
        logo.setElevation(dp(10));
        page.addView(logo, new LinearLayout.LayoutParams(dp(100), dp(78)));
        TextView title = text("در حال بررسی حسابت…", 19, Color.WHITE, true);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = matchWrap();
        titleParams.topMargin = dp(22);
        page.addView(title, titleParams);
        TextView detail = text("چند لحظه صبر کن.", 13, LimooGlass.MUTED, false);
        detail.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams detailParams = matchWrap();
        detailParams.topMargin = dp(8);
        page.addView(detail, detailParams);
        android.widget.ProgressBar progress = new android.widget.ProgressBar(this);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(dp(34), dp(34));
        progressParams.topMargin = dp(22);
        progressParams.gravity = Gravity.CENTER_HORIZONTAL;
        page.addView(progress, progressParams);
        applyInsets(page);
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
                LimooErrors.log(error);
                runOnUiThread(() -> {
                    restoreRetryAvailable = LimooSession.hasSavedCredentials(this);
                    setContentView(buildPage());
                    String message = error instanceof LimooSession.ApiException &&
                            ((LimooSession.ApiException) error).statusCode == 401
                            ? "اطلاعات ورود قبلی معتبر نیست؛ رمز حسابت رو به‌روز کن."
                            : "الان به سرور دسترسی نداریم؛ دوباره تلاش کن.";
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
