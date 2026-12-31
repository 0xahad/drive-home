package app.drivehome.launcher;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;

/** Sizes, colours and small view builders. One unit is 1/600 of the short side, so it fits any head unit whatever density it reports. */
final class Ui {
    static final int TEXT = 0xFFF2F5F8, MUTED = 0xFF8A929C, CARD = 0xFF0B0E12, CARD2 = 0xFF1A2028, WARN = 0xFFFFB454, BAD = 0xFFFF6B6B, GOOD = 0xFF58D68D;
    static final String[] THEME_NAMES = {"Electric blue", "Ember", "Racing red", "Mint", "Violet", "Gold"};
    static final int[] THEMES = {0xFF4C9DFF, 0xFFFF9248, 0xFFFF5A5F, 0xFF4FE0B0, 0xFFA78BFA, 0xFFF2C14E};

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("drive", 0); }
    static int accent(Context c) {
        int i = prefs(c).getInt("theme", 0);
        return THEMES[i < 0 || i >= THEMES.length ? 0 : i];
    }
    static float unit(Context c) {
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        float s = Math.min(m.widthPixels, m.heightPixels), l = Math.max(m.widthPixels, m.heightPixels);
        return Math.max(0.5f, Math.min(s / 600f, l / 1000f));
    }
    static boolean portrait(Context c) {
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        return m.heightPixels > m.widthPixels;
    }
    static int px(Context c, float u) { return Math.round(u * unit(c)); }

    static TextView text(Context c, CharSequence s, float size, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * unit(c));
        t.setTextColor(color);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }
    /** Large thin numerals and titles. */
    static TextView thin(Context c, CharSequence s, float size, int color) {
        TextView t = line(c, s, size, color, false);
        t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        return t;
    }
    /** A fine line, brightest at one end or in the middle. */
    static View glow(Context c, int color, boolean vertical, boolean middle) {
        View v = new View(c);
        int clear = color & 0xFFFFFF;
        v.setBackground(new GradientDrawable(vertical ? GradientDrawable.Orientation.TOP_BOTTOM : GradientDrawable.Orientation.LEFT_RIGHT,
                middle ? new int[]{clear, color, clear} : new int[]{color, clear}));
        return v;
    }
    static TextView line(Context c, CharSequence s, float size, int color, boolean bold) {
        TextView t = text(c, s, size, color, bold);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }
    static GradientDrawable round(Context c, int color, float r) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(px(c, r * .2f));
        return d;
    }
    static Drawable press(Context c, int color, float r) {
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(0x44FFFFFF), round(c, color, r), round(c, -1, r));
    }
    static ImageView icon(Context c, int res, int color, float pad) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setColorFilter(color);
        int p = px(c, pad);
        v.setPadding(p, p, p, p);
        return v;
    }
    static LinearLayout box(Context c, boolean vertical) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        return l;
    }
    /** Sizes in units; -1 and -2 keep their usual meaning. */
    static LinearLayout.LayoutParams lp(Context c, float w, float h, float weight, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w < 0 ? (int) w : px(c, w), h < 0 ? (int) h : px(c, h), weight);
        p.setMargins(px(c, l), px(c, t), px(c, r), px(c, b));
        return p;
    }
    static void pad(View v, float l, float t, float r, float b) {
        Context c = v.getContext();
        v.setPadding(px(c, l), px(c, t), px(c, r), px(c, b));
    }
    static TextView button(Context c, String s, boolean primary, View.OnClickListener l) {
        TextView t = text(c, s, 18, primary ? 0xFF0B0F14 : TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(press(c, primary ? accent(c) : CARD2, 16));
        pad(t, 24, 0, 24, 0);
        t.setMinHeight(px(c, 60));
        t.setFocusable(true);
        t.setOnClickListener(l);
        return t;
    }
    /** Full page with a back button and title; returns the content area. */
    static LinearLayout page(final Activity a, String title) {
        LinearLayout root = box(a, true);
        root.setBackground(background());
        pad(root, 20, 14, 20, 0);
        LinearLayout bar = box(a, false);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = icon(a, R.drawable.ic_back, TEXT, 16);
        back.setBackground(press(a, 0, 18));
        back.setContentDescription("Back");
        back.setFocusable(true);
        back.setOnClickListener(v -> a.finish());
        bar.addView(back, lp(a, 60, 60, 0, 0, 0, 18, 0));
        bar.addView(thin(a, title, 32, TEXT), lp(a, 0, -2, 1, 0, 0, 0, 0));
        root.addView(bar, lp(a, -1, -2, 0, 0, 0, 0, 6));
        root.addView(glow(a, accent(a), false, false), lp(a, -1, 2, 0, 0, 0, 0, 12));
        a.setContentView(root);
        immersive(a);
        return root;
    }
    static Drawable background() {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF0A0D12, 0xFF000000});
    }
    static void immersive(Activity a) {
        a.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    static void say(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_LONG).show(); }
    static boolean open(Context c, Intent i) {
        try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; } catch (Exception e) { return false; }
    }
    static int mix(int a, int b, float f) {
        return Color.argb(255, Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f), Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
    }
    static int fade(int c, float a) { return (c & 0xFFFFFF) | (Math.round(255 * Math.max(0, Math.min(1, a))) << 24); }
}
