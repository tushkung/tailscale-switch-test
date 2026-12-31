package app.tsswitch;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.function.Consumer;

/** Colours, cards, rows and movement, the same on every page (concept by ChatGPT, 31/12/2569). */
final class Look {
    static final PathInterpolator OUT = new PathInterpolator(0.2f, 0f, 0f, 1f);
    static final int MINT = 0xFF00BFA0, SKY = 0xFF2B7FFF, AMBER = 0xFFFFC21A, CRIMSON = 0xFFFF3B4E, VIOLET = 0xFF7A3CF0, INK = 0xFF161325;

    final Activity a;
    final boolean dark;
    final float d;
    final int page, card, text, sub, line, accent, onAccent, soft, grey;

    Look(Activity activity) {
        a = activity;
        d = a.getResources().getDisplayMetrics().density;
        int theme = Core.theme(a);
        dark = theme == 2 || theme == 0 && (a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        page = dark ? 0xFF101017 : 0xFFF5F5F9;
        card = dark ? 0xFF1B1B25 : 0xFFFFFFFF;
        text = dark ? 0xFFF5F4FC : 0xFF202039;
        sub = dark ? 0xFFB2AFC4 : 0xFF5F6074;
        line = dark ? 0xFF383746 : 0xFFE1E2EB;
        accent = dark ? 0xFFB29AFF : 0xFF6F35E8;
        onAccent = dark ? 0xFF201338 : 0xFFFFFFFF;
        soft = dark ? 0xFF2B2938 : 0xFFEEEDF5;
        grey = dark ? 0xFF8E8BA3 : 0xFF77788C;
    }

    int dp(float v) { return Math.round(v * d); }
    static int tint(int color, int alpha) { return (color & 0x00FFFFFF) | (alpha << 24); }

    GradientDrawable round(int fill, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        return g;
    }

    TextView text(String words, float sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(words);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setLineSpacing(dp(2), 1f);
        return t;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(a);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams rest() { return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f); }

    LinearLayout.LayoutParams below(float gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(gap);
        return p;
    }

    LinearLayout.LayoutParams size(float w, float h) { return new LinearLayout.LayoutParams(dp(w), dp(h)); }

    LinearLayout card(LinearLayout into) {
        LinearLayout c = column();
        GradientDrawable back = round(card, 20);
        back.setStroke(dp(1), line);
        c.setBackground(back);
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        into.addView(c, below(12));
        return c;
    }

    /** A view that can be pressed: the colour spreads inside its shape, and a screen reader calls it a button. */
    <T extends View> T press(T v, float radius, Runnable act) {
        GradientDrawable mask = round(0xFFFFFFFF, radius);
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(tint(accent, 0x33)), null, mask));
        v.setMinimumHeight(dp(48));
        v.setOnClickListener(x -> act.run());
        return v;
    }

    TextView button(String words, boolean strong, Runnable act) {
        TextView t = text(words, 15, strong ? onAccent : text, true);
        t.setBackground(round(strong ? accent : soft, 22));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(18), dp(10), dp(18), dp(10));
        return press(t, 22, act);
    }

    /** A round badge with one of the drawn signs. */
    ImageView badge(String sign, int color, float size) {
        ImageView v = new ImageView(a);
        v.setBackground(round(color, size / 3f));
        v.setImageDrawable(new Sign(sign, on(color)));
        int pad = dp(size * 0.24f);
        v.setPadding(pad, pad, pad, pad);
        v.setLayoutParams(size(size, size));
        return v;
    }

    ImageView sign(String sign, int color, float size) {
        ImageView v = new ImageView(a);
        v.setImageDrawable(new Sign(sign, color));
        v.setLayoutParams(size(size, size));
        return v;
    }

    /** White where it can be seen, else ink. */
    static int on(int color) {
        double[] c = new double[3];
        for (int i = 0; i < 3; i++) {
            double x = ((color >> (16 - 8 * i)) & 0xff) / 255.0;
            c[i] = x <= 0.03928 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4);
        }
        return 1.05 / (0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2] + 0.05) >= 3 ? 0xFFFFFFFF : INK;
    }

    Switch toggle(boolean checked, String says, Consumer<Boolean> act) {
        Switch s = new Switch(a);
        s.setChecked(checked);
        s.setContentDescription(says);
        int[][] states = { { android.R.attr.state_checked }, { } };
        s.setThumbTintList(new ColorStateList(states, new int[] { accent, dark ? 0xFFB2AFC4 : 0xFFFFFFFF }));
        // The phone's own track is mostly see-through; this one is drawn whole.
        s.setTrackTintList(null);
        s.setTrackDrawable(track());
        s.setMinHeight(dp(48));
        s.setOnCheckedChangeListener((v, now) -> { buzz(v); act.accept(now); });
        return s;
    }

    private Drawable track() {
        android.graphics.drawable.StateListDrawable both = new android.graphics.drawable.StateListDrawable();
        int[] colors = { dark ? 0xFF6A55B0 : 0xFFBFA5F7, dark ? 0xFF4A485A : 0xFFB9BAC8 };
        for (int i = 0; i < 2; i++) {
            GradientDrawable g = round(colors[i], 12);
            g.setSize(dp(44), dp(20));
            both.addState(i == 0 ? new int[] { android.R.attr.state_checked } : new int[0], new android.graphics.drawable.InsetDrawable(g, dp(2), dp(4), dp(2), dp(4)));
        }
        return both;
    }

    /** Sign, title and explanation at the left, and whatever is given at the right. */
    LinearLayout line(View left, String title, String words, View right) {
        LinearLayout r = row();
        r.setMinimumHeight(dp(48));
        if (left != null) r.addView(left);
        LinearLayout middle = column();
        middle.setPadding(left == null ? 0 : dp(12), 0, dp(8), 0);
        middle.addView(text(title, 16, text, true));
        if (words != null) middle.addView(text(words, 14, sub, false));
        r.addView(middle, rest());
        if (right != null) r.addView(right);
        return r;
    }

    void choose(String title, String[] choices, java.util.function.IntConsumer act) {
        new android.app.AlertDialog.Builder(a, dark ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle(title).setItems(choices, (d, i) -> act.accept(i)).setNegativeButton("ไว้ก่อน", null).show();
    }

    /** Asks before something that would be a surprise. */
    void ask(String title, String words, String yes, Runnable act) {
        new android.app.AlertDialog.Builder(a, dark ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle(title).setMessage(words).setPositiveButton(yes, (d, w) -> act.run()).setNegativeButton("ยกเลิก", null).show();
    }

    void buzz(View v) { if (Core.buzzes(a)) v.performHapticFeedback(HapticFeedbackConstants.CONFIRM); }

    /** A page with a way back (unless it is the first), a title, and room for cards. */
    LinearLayout open(String title, String under, boolean first) {
        LinearLayout body = column();
        body.setPadding(dp(16), dp(8), dp(16), dp(32));
        body.addView(head(title, under, first));
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.addView(body);
        show(scroll);
        return body;
    }

    LinearLayout head(String title, String under, boolean first) {
        LinearLayout head = row();
        head.setPadding(0, dp(8), 0, dp(4));
        if (first) head.addView(badge("switch", VIOLET, 48));
        else {
            ImageView back = sign("back", text, 48);
            back.setPadding(dp(12), dp(12), dp(12), dp(12));
            back.setContentDescription("กลับ");
            head.addView(press(back, 24, a::finish));
        }
        LinearLayout names = column();
        names.setPadding(dp(first ? 12 : 4), 0, 0, 0);
        TextView big = text(title, 24, text, true);
        big.setAccessibilityHeading(true);
        names.addView(big);
        if (under != null) names.addView(text(under, 14, sub, false));
        head.addView(names, rest());
        return head;
    }

    /** Puts the page on the screen, clear of the bars, and lets it come up a little. */
    void show(View content) {
        content.setBackgroundColor(page);
        content.setOnApplyWindowInsetsListener((v, in) -> {
            Insets b = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(b.left, b.top, b.right, b.bottom);
            return WindowInsets.CONSUMED;
        });
        a.setContentView(content);
        a.getWindow().getDecorView().setBackgroundColor(page);
        WindowInsetsController bars = a.getWindow().getInsetsController();
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        if (bars != null) bars.setSystemBarsAppearance(dark ? 0 : light, light);
        if (!moves()) return;
        content.setAlpha(0f);
        content.setTranslationY(dp(8));
        content.animate().alpha(1f).translationY(0).setDuration(200).setInterpolator(OUT).start();
    }

    /** Not when the phone has movement turned off, and not in the tests that draw the pages. */
    static boolean moves() { return ValueAnimator.areAnimatorsEnabled() && !android.os.Build.FINGERPRINT.contains("robolectric"); }

    /** Simple signs drawn here, all with the same line. */
    static final class Sign extends Drawable {
        private final String what;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Sign(String what, int color) {
            this.what = what;
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override public void draw(Canvas c) {
            int save = c.save();
            c.translate(getBounds().left, getBounds().top);
            c.scale(getBounds().width() / 24f, getBounds().height() / 24f);
            p.setStrokeWidth(2f);
            Path s = new Path();
            switch (what) {
                case "switch": s.addRoundRect(2, 6.5f, 22, 17.5f, 5.5f, 5.5f, Path.Direction.CW); s.addCircle(16.3f, 12, 2.6f, Path.Direction.CW); break;
                case "link": s.addCircle(5, 12, 2.6f, Path.Direction.CW); s.addCircle(19, 12, 2.6f, Path.Direction.CW); s.moveTo(7.6f, 12); s.lineTo(16.4f, 12); break;
                case "off": s.addCircle(5, 12, 2.6f, Path.Direction.CW); s.addCircle(19, 12, 2.6f, Path.Direction.CW); s.moveTo(7.6f, 12); s.lineTo(9.6f, 12); s.moveTo(14.4f, 12); s.lineTo(16.4f, 12); break;
                case "warn": s.moveTo(12, 3.5f); s.lineTo(22, 20.5f); s.lineTo(2, 20.5f); s.close(); s.moveTo(12, 10); s.lineTo(12, 14.2f); s.moveTo(12, 17.3f); s.lineTo(12, 17.4f); break;
                case "pause": s.moveTo(8.5f, 5); s.lineTo(8.5f, 19); s.moveTo(15.5f, 5); s.lineTo(15.5f, 19); break;
                case "shield": s.moveTo(12, 2.5f); s.lineTo(20, 5.5f); s.lineTo(20, 11.5f); s.cubicTo(20, 16.5f, 16.5f, 20, 12, 21.5f); s.cubicTo(7.5f, 20, 4, 16.5f, 4, 11.5f); s.lineTo(4, 5.5f); s.close(); break;
                case "plug": s.moveTo(8.5f, 2.5f); s.lineTo(8.5f, 7.5f); s.moveTo(15.5f, 2.5f); s.lineTo(15.5f, 7.5f); s.moveTo(5.5f, 7.5f); s.lineTo(18.5f, 7.5f); s.lineTo(18.5f, 11); s.cubicTo(18.5f, 18, 5.5f, 18, 5.5f, 11); s.close(); s.moveTo(12, 16.3f); s.lineTo(12, 21.5f); break;
                case "clock": s.addCircle(12, 12, 9.5f, Path.Direction.CW); s.moveTo(12, 6.5f); s.lineTo(12, 12); s.lineTo(15.8f, 14.2f); break;
                case "tune": s.moveTo(3, 7.5f); s.lineTo(12, 7.5f); s.moveTo(18, 7.5f); s.lineTo(21, 7.5f); s.addCircle(15, 7.5f, 2.6f, Path.Direction.CW); s.moveTo(3, 16.5f); s.lineTo(6, 16.5f); s.moveTo(12, 16.5f); s.lineTo(21, 16.5f); s.addCircle(9, 16.5f, 2.6f, Path.Direction.CW); break;
                case "next": s.moveTo(9, 5); s.lineTo(16, 12); s.lineTo(9, 19); break;
                case "back": s.moveTo(15, 5); s.lineTo(8, 12); s.lineTo(15, 19); break;
                case "tick": s.moveTo(4.5f, 12.5f); s.lineTo(9.8f, 17.8f); s.lineTo(19.5f, 7); break;
                default: break;
            }
            c.drawPath(s, p);
            c.restoreToCount(save);
        }
        @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
