package app.openconnect;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputLayout;

/** Shared Liquid Glass surfaces for the Limoo-owned screens. */
final class LimooGlass {
    static final int INK = 0xFF050B16;
    static final int INK_MID = 0xFF081426;
    static final int TEXT = 0xFFFFFFFF;
    static final int MUTED = 0xFFA7B5C9;
    static final int MUTED_DIM = 0xFF74839A;
    static final int BLUE = 0xFF0A84FF;
    static final int BLUE_DEEP = 0xFF0066D6;
    static final int MINT = 0xFF30D158;
    static final int AMBER = 0xFFFFD60A;
    static final int DANGER = 0xFFFF453A;
    static final int GLASS = 0x26FFFFFF;
    static final int GLASS_STRONG = 0x38FFFFFF;
    static final int GLASS_TRACK = 0x14FFFFFF;
    static final int EDGE = 0x38FFFFFF;
    static final int EDGE_STRONG = 0x5CFFFFFF;
    static final int EDGE_SOFT = 0x24FFFFFF;
    static final int HAIRLINE = 0x1FFFFFFF;

    private LimooGlass() { }

    static int dp(Context context, float value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + .5f);
    }

    static Drawable backdrop(Context context) {
        return new BackdropDrawable();
    }

    static GradientDrawable glass(Context context, float radiusDp) {
        return glass(context, radiusDp, 0x2EFFFFFF, 0x12FFFFFF, EDGE);
    }

    static GradientDrawable glass(Context context, float radiusDp, int topColor, int bottomColor, int edgeColor) {
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{topColor, bottomColor});
        drawable.setCornerRadius(dp(context, radiusDp));
        drawable.setStroke(dp(context, 1), edgeColor);
        return drawable;
    }

    static GradientDrawable sheet(Context context) {
        float radius = dp(context, 28);
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xF2142136, 0xFA07101F});
        drawable.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
        return drawable;
    }

    static GradientDrawable glassTrack(Context context, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x1FFFFFFF, 0x0AFFFFFF});
        drawable.setCornerRadius(dp(context, radiusDp));
        drawable.setStroke(dp(context, 1), 0x2AFFFFFF);
        return drawable;
    }

    static GradientDrawable glassPill(Context context, int fillColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(dp(context, 999));
        drawable.setStroke(dp(context, 1), EDGE_SOFT);
        return drawable;
    }

    static GradientDrawable input(Context context, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x1AFFFFFF, 0x0DFFFFFF});
        drawable.setCornerRadius(dp(context, radiusDp));
        drawable.setStroke(dp(context, 1), 0x33FFFFFF);
        return drawable;
    }

    static void card(MaterialCardView card, Context context) {
        card(card, context, 26, GLASS, EDGE);
    }

    static void card(MaterialCardView card, Context context, float radiusDp, int fillColor, int edgeColor) {
        card.setCardBackgroundColor(fillColor);
        card.setStrokeColor(edgeColor);
        card.setStrokeWidth(dp(context, 1));
        card.setRadius(dp(context, radiusDp));
        card.setCardElevation(dp(context, 2));
        card.setOutlineAmbientShadowColor(0x55000000);
        card.setOutlineSpotShadowColor(0x66000000);
        card.setClipToPadding(false);
    }

    static void primaryButton(MaterialButton button, Context context) {
        button.setTextColor(TEXT);
        button.setCornerRadius(dp(context, 18));
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(BLUE));
        button.setStateListAnimator(null);
        button.setElevation(dp(context, 1));
    }

    static void secondaryButton(MaterialButton button, Context context) {
        button.setTextColor(TEXT);
        button.setCornerRadius(dp(context, 18));
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GLASS_TRACK));
        button.setStrokeColor(android.content.res.ColorStateList.valueOf(EDGE_SOFT));
        button.setStrokeWidth(dp(context, 1));
        button.setStateListAnimator(null);
        button.setElevation(0);
    }

    static void segment(MaterialButton button, Context context, boolean selected) {
        button.setAllCaps(false);
        button.setCornerRadius(dp(context, 14));
        button.setTextColor(selected ? TEXT : MUTED);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                selected ? 0x33FFFFFF : Color.TRANSPARENT));
        button.setStrokeWidth(selected ? dp(context, 1) : 0);
        if (selected) button.setStrokeColor(android.content.res.ColorStateList.valueOf(0x40FFFFFF));
        button.setStateListAnimator(null);
        button.setElevation(0);
    }

    static void input(TextInputLayout layout, Context context) {
        layout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        layout.setBoxBackgroundColor(0x12FFFFFF);
        layout.setBoxCornerRadii(dp(context, 18), dp(context, 18), dp(context, 18), dp(context, 18));
        layout.setBoxStrokeWidth(dp(context, 1));
        layout.setBoxStrokeWidthFocused(dp(context, 2));
        layout.setBoxStrokeColor(BLUE);
        layout.setHintTextColor(new android.content.res.ColorStateList(
                new int[][]{new int[]{android.R.attr.state_focused}, new int[]{}},
                new int[]{BLUE, MUTED}));
    }

    static void statusDot(View dot, Context context, int color) {
        if (dot == null) return;
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        drawable.setStroke(dp(context, 1), 0x66FFFFFF);
        dot.setBackground(drawable);
        dot.setElevation(dp(context, 2));
    }

    static GradientDrawable glow(Context context, int color) {
        int transparent = Color.argb(0, Color.red(color), Color.green(color), Color.blue(color));
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        drawable.setGradientRadius(dp(context, 120));
        drawable.setColors(new int[]{color, transparent});
        drawable.setGradientCenter(0.5f, 0.5f);
        return drawable;
    }

    private static final class BackdropDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        @Override public void draw(Canvas canvas) {
            int width = getBounds().width();
            int height = getBounds().height();
            if (width <= 0 || height <= 0) return;

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF0B1A32, 0xFF07111F, 0xFF030811},
                    new float[]{0f, .56f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(getBounds(), paint);

            glow(canvas, width * .16f, height * .13f, width * .9f, 0x663B82F6);
            glow(canvas, width * .92f, height * .34f, width * .68f, 0x5530D158);
            glow(canvas, width * .72f, height * .88f, width * .8f, 0x4438BDF8);
            glow(canvas, width * .08f, height * .78f, width * .62f, 0x332A6BFF);
            paint.setShader(null);
        }

        private void glow(Canvas canvas, float cx, float cy, float radius, int color) {
            int transparent = Color.argb(0, Color.red(color), Color.green(color), Color.blue(color));
            paint.setShader(new RadialGradient(cx, cy, Math.max(1f, radius),
                    new int[]{color, transparent}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setShader(null);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter colorFilter) { paint.setColorFilter(colorFilter); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
    }
}
