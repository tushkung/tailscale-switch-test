package app.tsswitch;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The first page: is the VPN up and why, the main switch, and one line for each thing that can be set. */
public class MainActivity extends Activity {
    private Look look;
    private LinearLayout status, actions, pause;
    private FrameLayout mark;
    private TextView title, why, opens, closes, recent, troubles;
    private LinearLayout troubleCard;
    private boolean troubleOn;
    private LinearLayout openIcons, closeIcons;
    private String shown = "";
    private int fill;
    private int theme;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        look = new Look(this);
        theme = Core.theme(this);
        LinearLayout page = look.open("TS Switch", "เปิด VPN เฉพาะตอนที่ต้องใช้", true);

        status = look.card(page);
        LinearLayout top = look.row();
        mark = new FrameLayout(this);
        top.addView(mark, look.size(56, 56));
        LinearLayout words = look.column();
        words.setPadding(look.dp(14), 0, 0, 0);
        title = look.text("", 22, look.text, true);
        why = look.text("", 14, look.sub, false);
        words.addView(title);
        words.addView(why);
        words.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        top.addView(words, Look.rest());
        status.addView(top);
        actions = look.row();
        status.addView(actions, look.below(12));
        View rule = new View(this);
        rule.setBackgroundColor(look.line);
        LinearLayout.LayoutParams thin = look.below(14);
        thin.height = look.dp(1);
        status.addView(rule, thin);
        status.addView(look.line(null, "จัดการ VPN อัตโนมัติ", null, look.toggle(Core.on(this), "จัดการ VPN อัตโนมัติ", on -> {
            Core.prefs(this).edit().putBoolean("on", on).putLong("pause", 0).commit();
            Core.start(this);
            show();
        })), look.below(6));
        pause = look.column();
        status.addView(pause, look.below(4));

        LinearLayout a = look.card(page);
        opens = look.text("", 14, look.sub, false);
        openIcons = look.row();
        section(a, "link", Look.SKY, "แอปที่เปิด VPN", opens, openIcons, () -> startActivity(new Intent(this, AppsActivity.class)));

        LinearLayout b = look.card(page);
        closes = look.text("", 14, look.sub, false);
        closeIcons = look.row();
        section(b, "shield", Look.AMBER, "แอปที่ปิด VPN เสมอ", closes, closeIcons, () -> startActivity(new Intent(this, AppsActivity.class).putExtra("barred", true)));

        LinearLayout c = look.card(page);
        c.addView(look.line(look.badge("plug", Look.MINT, 40), "เชื่อมต่อขณะชาร์จ", "เปิด VPN ตอนปิดจอ ให้สำรองรูปได้",
                look.toggle(Core.whileCharging(this), "เชื่อมต่อขณะชาร์จ", on -> {
                    Core.prefs(this).edit().putBoolean("charging", on).commit();
                    if (Core.on(this)) Core.start(this);
                })));

        LinearLayout e = look.card(page);
        recent = look.text("", 14, look.sub, false);
        section(e, "clock", Look.VIOLET, "กิจกรรมล่าสุด", recent, null, () -> startActivity(new Intent(this, LogActivity.class)));

        troubleCard = look.card(page);
        troubles = look.text("", 14, look.sub, false);
        section(troubleCard, "warn", look.grey, "ปัญหาที่พบ", troubles, null, () -> startActivity(new Intent(this, TroubleActivity.class)));

        LinearLayout f = look.card(page);
        section(f, "tune", look.grey, "การตั้งค่าเพิ่มเติม", look.text("ธีม การแจ้งเตือน การสั่น และสิทธิ์", 14, look.sub, false), null,
                () -> startActivity(new Intent(this, SettingsActivity.class)));

        fill = look.card;
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] { android.Manifest.permission.POST_NOTIFICATIONS }, 1);
        show();
    }

    /** A whole card that opens another page. */
    private void section(LinearLayout card, String sign, int color, String name, TextView under, View icons, Runnable open) {
        LinearLayout r = look.line(look.badge(sign, color, 40), name, null, look.sign("next", look.grey, 20));
        LinearLayout middle = (LinearLayout) r.getChildAt(1);
        middle.addView(under);
        if (icons != null) middle.addView(icons, look.below(8));
        card.addView(r);
        look.press(card, 20, open);
    }

    private void show() {
        long until = Core.pausedUntil(this);
        boolean on = Core.on(this), watch = Core.mayWatch(this), paused = on && until > System.currentTimeMillis();
        int tunnel = Core.tunnel(this);
        boolean up = tunnel == Core.TAILSCALE_VPN, ours = Core.ours(this), stuck = Core.stuck(this);
        String state, head, words;
        int color;
        if (!Core.installed(this)) { state = "none"; color = Look.CRIMSON; head = "ไม่พบแอป Tailscale"; words = "ติดตั้ง Tailscale และล็อกอินก่อน"; }
        else if (!watch) { state = "right"; color = Look.AMBER; head = "ยังขาดสิทธิ์ 1 อย่าง"; words = "ต้องให้ดูได้ว่าแอปไหนอยู่บนจอ ไม่มีอะไรถูกส่งออกจากเครื่อง"; }
        else if (stuck) { state = "stuck"; color = Look.CRIMSON; head = "Tailscale ไม่ตอบ"; words = "หยุดสั่งไว้แล้ว เปิด Tailscale ดู ถ้าค้างที่ Starting ให้ออกจากระบบแล้วเข้าใหม่"; }
        else if (Core.due(this) == Rule.CONNECT) { state = "wait"; color = Look.SKY; head = "กำลังเปิด VPN"; words = "รอ Tailscale ตอบ"; }
        else if (Core.due(this) == Rule.DISCONNECT) { state = "closing"; color = Look.SKY; head = "กำลังปิด VPN"; words = "รอ Tailscale ปิด"; }
        else if (tunnel == Core.UNKNOWN_VPN) { state = "unknown"; color = look.grey; head = "กำลังตรวจสอบ VPN"; words = "ยังไม่รู้ว่าเป็น VPN ของแอปไหน"; }
        else if (tunnel == Core.OTHER_VPN) { state = "other"; color = Look.AMBER; head = "มี VPN อื่นเปิดอยู่"; words = "จะไม่สั่ง Tailscale จนกว่า VPN นั้นจะปิด"; }
        else if (up) { state = "up" + ours + paused; color = Look.MINT; head = "VPN เปิดอยู่"; words = !on ? "ระบบอัตโนมัติปิดอยู่ จะไม่ปิดให้" : paused ? "พักอยู่ จะปิดให้เฉพาะตอนเข้าแอปธนาคาร" : ours ? "เปิดให้อัตโนมัติ เลิกใช้แล้วจะปิดให้" : "คุณเปิดเอง จะปิดให้เฉพาะตอนเข้าแอปธนาคาร"; }
        else if (paused) { state = "pause"; color = Look.VIOLET; head = "พักอยู่"; words = "VPN ปิดอยู่ ระหว่างพักจะไม่เปิดหรือปิดให้ ยกเว้นตอนเข้าแอปธนาคาร"; }
        else { state = "down" + on; color = look.grey; head = "VPN ปิดอยู่"; words = on ? "พร้อมเปิดเมื่อเข้าแอปที่เลือก" : "ระบบอัตโนมัติปิดอยู่"; }

        if (!state.equals(shown)) {
            boolean first = shown.isEmpty();
            shown = state;
            title.setText(head);
            why.setText(words);
            mark.removeAllViews();
            if (state.equals("wait") || state.equals("closing") || state.equals("unknown")) {
                ProgressBar turning = new ProgressBar(this);
                turning.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(color));
                mark.addView(turning, new FrameLayout.LayoutParams(look.dp(48), look.dp(48), android.view.Gravity.CENTER));
            } else {
                String sign = up ? "link" : state.equals("pause") ? "pause" : state.startsWith("down") ? "off" : "warn";
                mark.addView(look.badge(sign, color, 56), new FrameLayout.LayoutParams(look.dp(56), look.dp(56)));
            }
            actions();
            int to = state.startsWith("down") ? look.card : blend(look.card, color, look.dark ? 0.16f : 0.10f);
            if (first || !Look.moves()) paint(to);
            else {
                ValueAnimator v = ValueAnimator.ofObject(new ArgbEvaluator(), fill, to).setDuration(200);
                v.addUpdateListener(x -> paint((int) x.getAnimatedValue()));
                v.start();
                for (View w : new View[] { mark, title, why }) { w.setAlpha(0f); w.animate().alpha(1f).setDuration(200).setInterpolator(Look.OUT).start(); }
            }
        }
        pause(on, paused, until);
        int all = Trouble.all(this).size(), open = Trouble.unsolved(this);
        boolean ask = false;
        for (java.util.List<org.json.JSONObject> g : Trouble.groups(this).values()) ask |= Trouble.asked(g) != null;
        if (troubleOn != (open > 0)) {
            troubleOn = open > 0;
            LinearLayout r = (LinearLayout) troubleCard.getChildAt(0);
            r.removeViewAt(0);
            r.addView(look.badge("warn", troubleOn ? Look.CRIMSON : look.grey, 40), 0);
        }
        set(troubles, all == 0 ? "ยังไม่พบ · คัดลอกรายงานหรือให้ Claude ช่วยได้" : (open > 0 ? "ยังไม่หาย " + open + " เรื่อง · " : "") + "90 วันนี้ " + all + " ครั้ง" + (ask ? "\nมีคำถามสั้นๆ 1 ข้อ" : ""));
        fillLists();
        String[] lines = Core.log(this).split("\n");
        StringBuilder s = new StringBuilder();
        for (int i = 0, n = 0; i < lines.length && n < 3; i++) if (!lines[i].isEmpty()) { s.append(n++ == 0 ? "" : "\n").append(brief(lines[i])); }
        set(recent, s.length() == 0 ? "ยังไม่มี" : s.toString());
    }

    /** "31/12 08:09:12  words" without the seconds, and without the day when it is today. */
    private static String brief(String line) {
        if (line.length() < 16) return line;
        String day = line.substring(0, 5), today = new SimpleDateFormat("dd/MM", Locale.US).format(new Date());
        return (day.equals(today) ? "" : day + " ") + line.substring(6, 11) + "  " + line.substring(16).replaceAll(" \\([^)]*\\)$", "");
    }

    private void actions() {
        actions.removeAllViews();
        if (shown.equals("right")) actions.addView(look.button("ให้สิทธิ์", true, () -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))));
        if (shown.equals("stuck")) {
            actions.addView(look.button("เปิด Tailscale", true, () -> {
                Intent i = getPackageManager().getLaunchIntentForPackage(Core.TAILSCALE);
                if (i != null) startActivity(i);
            }));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.leftMargin = look.dp(8);
            actions.addView(look.button("ใช้ได้แล้ว ลองใหม่", false, () -> { WatchService.again = true; if (Core.on(this)) Core.start(this); }), p);
        }
        actions.setVisibility(actions.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    private String paused = "";
    private void pause(boolean on, boolean now, long until) {
        String key = on + "" + now + until;
        if (key.equals(paused)) return;
        paused = key;
        pause.removeAllViews();
        if (!on) return;
        if (now) {
            pause.addView(look.line(null, "พักถึง " + new SimpleDateFormat("HH:mm", Locale.US).format(new Date(until)) + " น.", null, look.button("ทำงานต่อ", true, () -> rest(0))));
            return;
        }
        pause.addView(look.text("พักชั่วคราว", 14, look.sub, false));
        LinearLayout r = look.row();
        int[] minutes = { 15, 30, 60 };
        for (int m : minutes) {
            LinearLayout.LayoutParams p = Look.rest();
            if (m != 15) p.leftMargin = look.dp(8);
            r.addView(look.button(m + " นาที", false, () -> rest(m)), p);
        }
        pause.addView(r, look.below(6));
    }

    private void rest(int minutes) {
        look.buzz(status);
        Core.prefs(this).edit().putLong("pause", minutes == 0 ? 0 : System.currentTimeMillis() + minutes * 60000L).commit();
        Core.say(this, minutes == 0 ? "ทำงานต่อ" : "พัก " + minutes + " นาที");
        Core.start(this);
        show();
    }

    private void paint(int color) {
        fill = color;
        GradientDrawable g = look.round(color, 20);
        g.setStroke(look.dp(1), look.line);
        status.setBackground(g);
    }

    static int blend(int a, int b, float part) { return (int) new ArgbEvaluator().evaluate(part, a, b | 0xFF000000); }
    private static void set(TextView t, String words) { if (!words.contentEquals(t.getText())) t.setText(words); }

    private String listed = "";
    private void fillLists() {
        Set<String> open = Core.apps(this), close = Core.barred(this);
        String key = open + "|" + close;
        if (key.equals(listed)) return;
        listed = key;
        set(opens, open.isEmpty() ? "ยังไม่ได้เลือก" : open.size() + " แอป · ออกแล้วปิดให้");
        set(closes, close.isEmpty() ? "ยังไม่ได้เลือก" : close.size() + " แอป · ปิดแม้คุณเปิดเอง");
        icons(openIcons, open);
        icons(closeIcons, close);
    }

    private void icons(LinearLayout into, Set<String> apps) {
        List<String> sorted = new ArrayList<>(apps);
        sorted.sort((x, y) -> Core.name(this, x).compareToIgnoreCase(Core.name(this, y)));
        into.removeAllViews();
        into.setVisibility(sorted.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < sorted.size() && i < 6; i++) {
            ImageView v = new ImageView(this);
            try { v.setImageDrawable(getPackageManager().getApplicationIcon(sorted.get(i))); } catch (PackageManager.NameNotFoundException e) { continue; }
            LinearLayout.LayoutParams p = look.size(28, 28);
            p.rightMargin = look.dp(6);
            into.addView(v, p);
        }
        if (sorted.size() > 6) into.addView(look.text("+" + (sorted.size() - 6), 14, look.sub, true));
    }

    /** The first choices, made once: Synology's two apps, and the banks by the names on the owner's home screen. */
    private void firstLists() {
        if (Core.chosenOnce(this) && Core.barredOnce(this)) return;
        new Thread(() -> {
            Core.firstLists(this);
            runOnUiThread(this::show);
        }).start();
    }

    @Override protected void onResume() {
        super.onResume();
        if (theme != Core.theme(this)) { recreate(); return; }
        Core.onChange = () -> runOnUiThread(this::show);
        if (Core.on(this)) Core.start(this);
        firstLists();
        show();
        status.removeCallbacks(eachSecond);
        status.postDelayed(eachSecond, 1000);
    }

    private final Runnable eachSecond = new Runnable() {
        @Override public void run() { show(); status.postDelayed(this, 1000); }
    };

    @Override protected void onPause() { Core.onChange = null; status.removeCallbacks(eachSecond); super.onPause(); }
}
