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
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LimooLoginActivity extends Activity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private TextInputEditText usernameInput;
    private TextInputEditText passwordInput;
    private MaterialButton loginButton;
    private TextView errorText;
    private SwitchMaterial diagnosticsSwitch;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DiagnosticReporter.breadcrumb("login_screen");
        setBars();
        if (LimooSession.isAuthenticated()) { openDashboard(); return; }
        setContentView(buildPage());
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
        content.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.CENTER_VERTICAL);
        content.setPadding(dp(24), dp(32), dp(24), dp(30));
        scroll.addView(content);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_brand_mark);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setPadding(dp(10), dp(10), dp(10), dp(10));
        logo.setBackground(roundRect(0xFFEAF1FF, dp(22)));
        logo.setElevation(dp(8));
        content.addView(logo, new LinearLayout.LayoutParams(dp(82), dp(82)));

        TextView title = text("اتصال امن، ساده و یک‌جا", 24, Color.WHITE, true);
        title.setGravity(Gravity.CENTER); title.setPadding(0, dp(24), 0, dp(7)); content.addView(title);
        TextView subtitle = text("برای ادامه وارد حساب LimooVPN شو", 14, 0xFF9DAFC8, false);
        subtitle.setGravity(Gravity.CENTER); content.addView(subtitle);

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(0xFF13233C); card.setRadius(dp(22)); card.setCardElevation(dp(3));
        LinearLayout fields = new LinearLayout(this); fields.setOrientation(LinearLayout.VERTICAL); fields.setPadding(dp(18), dp(18), dp(18), dp(18));
        card.addView(fields);
        content.addView(card, new LinearLayout.LayoutParams(-1, -2) {{ topMargin = dp(26); }});

        TextInputLayout userLayout = new TextInputLayout(this); userLayout.setHint("نام کاربری"); userLayout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        usernameInput = new TextInputEditText(this); usernameInput.setSingleLine(true); usernameInput.setTextColor(Color.WHITE); userLayout.addView(usernameInput);
        fields.addView(userLayout, matchWrap());

        TextInputLayout passLayout = new TextInputLayout(this); passLayout.setHint("رمز عبور حساب"); passLayout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        passLayout.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        passwordInput = new TextInputEditText(this); passwordInput.setSingleLine(true); passwordInput.setTextColor(Color.WHITE); passLayout.addView(passwordInput);
        LinearLayout.LayoutParams passParams = matchWrap(); passParams.topMargin = dp(14); fields.addView(passLayout, passParams);

        errorText = text("", 13, 0xFFFF8998, false); errorText.setVisibility(View.GONE);
        fields.addView(errorText, matchWrap());
        diagnosticsSwitch = new SwitchMaterial(this);
        diagnosticsSwitch.setText("ارسال گزارش خطا برای نسخهٔ آزمایشی");
        diagnosticsSwitch.setTextColor(0xFFDCE7F7);
        diagnosticsSwitch.setTextSize(12);
        diagnosticsSwitch.setChecked(DiagnosticReporter.isEnabled(this));
        diagnosticsSwitch.setOnCheckedChangeListener((button, checked) ->
                DiagnosticReporter.setEnabled(this, checked));
        LinearLayout.LayoutParams diagnosticsParams = matchWrap();
        diagnosticsParams.topMargin = dp(14);
        fields.addView(diagnosticsSwitch, diagnosticsParams);
        TextView diagnosticsPrivacy = text("اختیاریه؛ در صورت خطا، نوع خطا، مسیر کد و نسخهٔ اندروید به سرور Limoo فرستاده می‌شه. رمز و نام کاربری داخل گزارش نیست.",
                10, 0xFF9DAFC8, false);
        diagnosticsPrivacy.setPadding(0, dp(4), 0, 0);
        fields.addView(diagnosticsPrivacy, matchWrap());
        loginButton = new MaterialButton(this); loginButton.setText("ورود به حساب"); loginButton.setTextSize(15); loginButton.setCornerRadius(dp(15));
        LinearLayout.LayoutParams buttonParams = matchWrap(); buttonParams.height = dp(52); buttonParams.topMargin = dp(16); fields.addView(loginButton, buttonParams);
        loginButton.setOnClickListener(v -> login());
        passwordInput.setOnEditorActionListener((v, actionId, event) -> { login(); return true; });

        TextView privacy = text("نام کاربری و رمز فقط برای ورود و ساخت اتصال استفاده می‌شن و داخل گوشی ذخیره نمی‌شن.", 11, 0xFF9DAFC8, false);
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
                LimooSession.login(username, password);
                runOnUiThread(this::openDashboard);
            } catch (Exception e) {
                LimooSession.clear();
                runOnUiThread(() -> { setBusy(false); showError(e.getMessage() == null ? "ورود انجام نشد. دوباره تلاش کن." : e.getMessage()); });
            }
        });
    }

    private void openDashboard() {
        startActivity(new Intent(this, LimooDashboardActivity.class));
        finish();
    }

    private void showError(String text) {
        errorText.setText(text); errorText.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void setBusy(boolean busy) {
        loginButton.setEnabled(!busy);
        loginButton.setText(busy ? "در حال ورود…" : "ورود به حساب");
    }

    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(-1, -2); }
    private int dp(float value) { return (int)(value * getResources().getDisplayMetrics().density + .5f); }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView tv = new TextView(this); tv.setText(value); tv.setTextSize(size); tv.setTextColor(color);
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
