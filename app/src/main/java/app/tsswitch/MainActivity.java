package app.tsswitch;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The one page: the switch, what is happening now, the apps to choose, and the last things that happened. */
public class MainActivity extends Activity {
    private TextView state, log;
    private Button grant, again;
    private LinearLayout list, banks;
    private boolean listed;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(pad, pad, pad, pad);

        page.addView(text("TS Switch", 24, true));
        page.addView(text("เปิด Tailscale เฉพาะตอนใช้แอปที่เลือก ออกจากแอปแล้วปิดให้", 14, false));

        Switch on = new Switch(this);
        on.setText("ทำงาน");
        on.setTextSize(18);
        on.setPadding(0, pad, 0, pad / 2);
        on.setChecked(Core.on(this));
        on.setOnCheckedChangeListener((v, checked) -> {
            Core.prefs(this).edit().putBoolean("on", checked).commit();
            if (checked || WatchService.seen != null || Core.ours(this)) Core.start(this);
            show();
        });
        page.addView(on);

        Switch charging = new Switch(this);
        charging.setText("เปิดตอนจอปิดและเสียบชาร์จด้วย (ให้สำรองรูปตอนกลางคืนได้)");
        charging.setPadding(0, pad / 2, 0, pad / 2);
        charging.setChecked(Core.whileCharging(this));
        charging.setOnCheckedChangeListener((v, checked) -> {
            Core.prefs(this).edit().putBoolean("charging", checked).commit();
            if (Core.on(this)) Core.start(this);
        });
        page.addView(charging);

        grant = new Button(this);
        grant.setText("ให้สิทธิ์ดูว่าแอปไหนอยู่บนจอ (ต้องทำ 1 ครั้ง)");
        grant.setAllCaps(false);
        grant.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        page.addView(grant);

        state = text("", 15, false);
        state.setPadding(0, pad / 2, 0, pad);
        page.addView(state);

        again = new Button(this);
        again.setText("Tailscale ใช้ได้แล้ว ลองใหม่");
        again.setAllCaps(false);
        again.setOnClickListener(v -> { WatchService.again = true; if (Core.on(this)) Core.start(this); });
        page.addView(again);

        TextView head = text("ที่เกิดขึ้นล่าสุด", 16, true);
        head.setPadding(0, 0, 0, 0);
        page.addView(head);
        Button clear = new Button(this);
        clear.setText("ล้าง");
        clear.setAllCaps(false);
        clear.setOnClickListener(v -> { Core.prefs(this).edit().remove("log").apply(); show(); });
        page.addView(clear);
        log = text("", 13, false);
        log.setTextIsSelectable(true);
        log.setPadding(0, 0, 0, pad);
        page.addView(log);

        page.addView(text("แอปที่ใช้กับ VPN ไม่ได้: เข้าแล้วปิด Tailscale เสมอ", 16, true));
        page.addView(text("ปิดให้แม้คุณเปิด Tailscale เอง แตะ \"แก้รายการ\" เพื่อเพิ่มหรือลด", 13, false));
        banks = new LinearLayout(this);
        banks.setOrientation(LinearLayout.VERTICAL);
        page.addView(banks);

        TextView follow = text("แอปที่เปิดแล้วให้ Tailscale เปิดตาม", 16, true);
        follow.setPadding(0, pad, 0, 0);
        page.addView(follow);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        page.addView(list);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            Insets bars = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(scroll);
        int light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
        if (getWindow().getInsetsController() != null) getWindow().getInsetsController().setSystemBarsAppearance(light, light);
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] { android.Manifest.permission.POST_NOTIFICATIONS }, 1);
    }

    private TextView text(String words, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(words);
        t.setTextSize(size);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** Every app with an icon on the home screen: the chosen first, then Synology's, then the rest by name. */
    private void apps() {
        if (listed) return;
        listed = true;
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            List<ResolveInfo> found = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
            List<String[]> rows = new ArrayList<>();
            Set<String> had = new HashSet<>();
            for (ResolveInfo r : found) {
                String pkg = r.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || pkg.equals(Core.TAILSCALE) || !had.add(pkg)) continue;
                rows.add(new String[] { pkg, String.valueOf(r.loadLabel(pm)) });
            }
            if (!Core.chosenOnce(this)) {
                Set<String> first = new HashSet<>();
                for (String[] r : rows) {
                    String name = r[1].toLowerCase();
                    if (r[0].startsWith("com.synology.") && (name.contains("photos") || name.contains("drive"))) first.add(r[0]);
                }
                Core.apps(this, first);
            }
            if (!Core.barredOnce(this)) {
                Set<String> first = new HashSet<>();
                for (String[] r : rows) if (Core.BANKS.contains(r[1].trim().toLowerCase(java.util.Locale.US))) first.add(r[0]);
                Core.barred(this, first);
            }
            Set<String> barred = Core.barred(this);
            List<String[]> forBanks = new ArrayList<>(rows);
            forBanks.sort((a, b) -> {
                boolean x = barred.contains(a[0]), y = barred.contains(b[0]);
                return x != y ? (x ? -1 : 1) : a[1].compareToIgnoreCase(b[1]);
            });
            Set<String> chosen = Core.apps(this);
            rows.sort((a, b) -> {
                int x = rank(a[0], chosen), y = rank(b[0], chosen);
                return x != y ? x - y : a[1].compareToIgnoreCase(b[1]);
            });
            runOnUiThread(() -> {
                banks.removeAllViews();
                // The chosen ones; the rest only when asked for, or the page would be all apps twice.
                LinearLayout more = new LinearLayout(this);
                more.setOrientation(LinearLayout.VERTICAL);
                more.setVisibility(View.GONE);
                for (String[] r : forBanks) {
                    CheckBox box = new CheckBox(this);
                    box.setText(r[1]);
                    box.setChecked(barred.contains(r[0]));
                    box.setOnCheckedChangeListener((v, checked) -> {
                        Set<String> now = Core.barred(this);
                        if (checked) now.add(r[0]); else now.remove(r[0]);
                        Core.barred(this, now);
                        place(box, checked ? banks : more, checked ? r[1] + " ย้ายขึ้นไปอยู่ด้านบนแล้ว" : r[1] + " เอาออกแล้ว");
                    });
                    (barred.contains(r[0]) ? banks : more).addView(box);
                }
                Button edit = new Button(this);
                edit.setText("แก้รายการ");
                edit.setAllCaps(false);
                edit.setOnClickListener(v -> more.setVisibility(more.getVisibility() == View.GONE ? View.VISIBLE : View.GONE));
                banks.addView(edit);
                banks.addView(more);
                list.removeAllViews();
                LinearLayout top = new LinearLayout(this), rest = new LinearLayout(this);
                top.setOrientation(LinearLayout.VERTICAL);
                rest.setOrientation(LinearLayout.VERTICAL);
                list.addView(top);
                list.addView(rest);
                for (String[] r : rows) {
                    CheckBox box = new CheckBox(this);
                    box.setText(r[1]);
                    box.setChecked(chosen.contains(r[0]));
                    box.setOnCheckedChangeListener((v, checked) -> {
                        Set<String> now = Core.apps(this);
                        if (checked) now.add(r[0]); else now.remove(r[0]);
                        Core.apps(this, now);
                        place(box, checked ? top : rest, checked ? r[1] + " ย้ายขึ้นไปอยู่ด้านบนแล้ว" : r[1] + " เอาออกแล้ว");
                    });
                    (chosen.contains(r[0]) ? top : rest).addView(box);
                }
            });
        }).start();
    }

    /** Moves a box to its place by name among the boxes of its new list, and says so, since it leaves the finger. */
    private void place(CheckBox box, LinearLayout to, String words) {
        ((LinearLayout) box.getParent()).removeView(box);
        int at = 0;
        while (at < to.getChildCount() && to.getChildAt(at) instanceof CheckBox
                && ((CheckBox) to.getChildAt(at)).getText().toString().compareToIgnoreCase(box.getText().toString()) < 0) at++;
        to.addView(box, at);
        android.widget.Toast.makeText(this, words, android.widget.Toast.LENGTH_SHORT).show();
    }

    private static int rank(String pkg, Set<String> chosen) {
        return chosen.contains(pkg) ? 0 : pkg.startsWith("com.synology.") ? 1 : 2;
    }

    private void show() {
        boolean watch = Core.mayWatch(this), up = Core.vpn(this);
        grant.setVisibility(watch ? View.GONE : View.VISIBLE);
        StringBuilder s = new StringBuilder();
        if (!Core.installed(this)) s.append("ไม่พบแอป Tailscale ในเครื่อง\n");
        if (!watch) s.append("ยังไม่ได้ให้สิทธิ์ จึงยังไม่รู้ว่าแอปไหนอยู่บนจอ\n");
        s.append("VPN ตอนนี้: ").append(up ? (Core.ours(this) ? "เปิดอยู่ (เปิดจากที่นี่)" : "เปิดอยู่ (เปิดเอง ที่นี่จะไม่ปิดให้)") : "ปิดอยู่");
        if (Core.on(this) && watch && WatchService.seen != null) s.append("\nแอปล่าสุดที่อยู่บนจอ: ").append(Core.name(this, WatchService.seen));
        if (Core.stuck(this)) s.append("\nTailscale ไม่ตอบครั้งล่าสุด จึงหยุดสั่งไว้ เปิดแอป Tailscale ดูก่อน");
        state.setText(s);
        boolean stuck = Core.stuck(this);
        again.setVisibility(stuck && Core.on(this) ? View.VISIBLE : View.GONE);
        // The last lines only: the apps are below.
        String[] lines = Core.log(this).split("\n");
        log.setText(String.join("\n", java.util.Arrays.copyOf(lines, Math.min(lines.length, 12))));
    }

    @Override protected void onResume() {
        super.onResume();
        Core.onChange = () -> runOnUiThread(this::show);
        if (Core.on(this)) Core.start(this);
        apps();
        show();
        state.removeCallbacks(again1s);
        state.postDelayed(again1s, 1000);
    }

    private final Runnable again1s = new Runnable() {
        @Override public void run() { show(); state.postDelayed(this, 1000); }
    };

    @Override protected void onPause() { Core.onChange = null; state.removeCallbacks(again1s); super.onPause(); }
}
