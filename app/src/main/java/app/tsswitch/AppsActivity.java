package app.tsswitch;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** One of the two lists: the chosen apps above, all others below, and a box to look for one. */
public class AppsActivity extends Activity {
    private Look look;
    private boolean barred;
    private final List<String[]> all = new ArrayList<>();
    private final List<String[]> rows = new ArrayList<>(); // { package, name }, or { null, heading }
    private final Map<String, Drawable> icons = new HashMap<>();
    private String wanted = "";
    private Adapter adapter;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        look = new Look(this);
        barred = getIntent().getBooleanExtra("barred", false);
        LinearLayout page = look.column();
        LinearLayout top = look.column();
        top.setPadding(look.dp(16), look.dp(8), look.dp(16), look.dp(8));
        top.addView(look.head(barred ? "แอปที่ปิด VPN เสมอ" : "แอปที่เปิด VPN", barred ? "เข้าแล้วปิด VPN แม้คุณเปิดเอง" : "เข้าแล้วเปิด VPN ออกแล้วปิดให้", false));
        EditText find = new EditText(this);
        find.setHint("ค้นหาแอป");
        find.setTextSize(16);
        find.setTextColor(look.text);
        find.setHintTextColor(look.sub);
        find.setSingleLine(true);
        find.setInputType(InputType.TYPE_CLASS_TEXT);
        find.setBackground(look.round(look.soft, 16));
        find.setPadding(look.dp(16), 0, look.dp(16), 0);
        find.setMinHeight(look.dp(48));
        find.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { wanted = s.toString().trim().toLowerCase(Locale.ROOT); sort(); }
        });
        top.addView(find, look.below(8));
        page.addView(top);
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setPadding(look.dp(16), 0, look.dp(16), look.dp(24));
        list.setClipToPadding(false);
        adapter = new Adapter();
        list.setAdapter(adapter);
        page.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        look.show(page);
        find.clearFocus();
        page.setFocusableInTouchMode(true);
        page.requestFocus();
        Thread t = new Thread(() -> {
            List<String[]> found = Core.launchable(this);
            runOnUiThread(() -> { all.addAll(found); sort(); });
            // The pictures come after the names: a phone has a hundred of them.
            for (String[] r : found) {
                try {
                    Drawable d = getPackageManager().getApplicationIcon(r[0]);
                    runOnUiThread(() -> icons.put(r[0], d));
                } catch (PackageManager.NameNotFoundException gone) { /* no picture */ }
            }
            runOnUiThread(adapter::notifyDataSetChanged);
        });
        t.start();
    }

    private Set<String> chosen() { return barred ? Core.barred(this) : Core.apps(this); }
    private void keep(Set<String> s, boolean inBarred) { if (inBarred) Core.barred(this, s); else Core.apps(this, s); }

    void sort() {
        Set<String> chosen = chosen();
        List<String[]> yes = new ArrayList<>(), no = new ArrayList<>();
        for (String[] r : all) if (wanted.isEmpty() || r[1].toLowerCase(Locale.ROOT).contains(wanted)) (chosen.contains(r[0]) ? yes : no).add(r);
        rows.clear();
        if (!yes.isEmpty()) { rows.add(new String[] { null, "เลือกแล้ว " + yes.size() + " แอป" }); rows.addAll(yes); }
        if (!no.isEmpty()) { rows.add(new String[] { null, "แอปอื่น" }); rows.addAll(no); }
        if (rows.isEmpty() && !all.isEmpty()) rows.add(new String[] { null, "ไม่พบแอปชื่อนี้" });
        adapter.notifyDataSetChanged();
    }

    private void turn(View v, String[] r) {
        boolean elsewhere = !chosen().contains(r[0]) && (barred ? Core.apps(this) : Core.barred(this)).contains(r[0]);
        if (!elsewhere) { change(v, r); return; }
        // The same app cannot both open and close the VPN: moving it changes the other rule, so it is asked.
        look.ask("ย้าย " + r[1] + "?", barred ? r[1] + " อยู่ในรายการเปิด VPN ถ้าย้ายมา จะปิด VPN ทุกครั้งที่เข้าแอปนี้"
                : r[1] + " อยู่ในรายการปิด VPN เสมอ ถ้าย้ายมา จะเปิด VPN ทุกครั้งที่เข้าแอปนี้", "ย้าย", () -> change(v, r));
    }

    private void change(View v, String[] r) {
        look.buzz(v);
        Set<String> now = chosen();
        boolean add = !now.contains(r[0]);
        String words = add ? "เลือก " + r[1] + " แล้ว" : "เอา " + r[1] + " ออกแล้ว";
        if (add) now.add(r[0]); else now.remove(r[0]);
        keep(now, barred);
        Set<String> other = barred ? Core.apps(this) : Core.barred(this);
        if (add && other.remove(r[0])) { keep(other, !barred); words += " และเอาออกจากอีกรายการ"; }
        Toast.makeText(this, words, Toast.LENGTH_SHORT).show();
        sort();
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return rows.get(i)[0] == null ? 0 : 1; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return false; } // the rows are pressed themselves

        @Override public View getView(int i, View old, ViewGroup parent) {
            String[] r = rows.get(i);
            if (r[0] == null) {
                TextView t = old instanceof TextView ? (TextView) old : look.text("", 14, look.sub, true);
                t.setText(r[1]);
                t.setPadding(look.dp(4), look.dp(16), 0, look.dp(8));
                return t;
            }
            LinearLayout line = (LinearLayout) old;
            if (line == null) {
                line = look.row();
                line.setPadding(look.dp(12), look.dp(8), look.dp(12), look.dp(8));
                ImageView icon = new ImageView(AppsActivity.this);
                line.addView(icon, look.size(36, 36));
                TextView name = look.text("", 16, look.text, false);
                name.setPadding(look.dp(14), 0, look.dp(8), 0);
                line.addView(name, Look.rest());
                line.addView(new FrameLayout(AppsActivity.this), look.size(26, 26));
            }
            boolean on = chosen().contains(r[0]);
            ((ImageView) line.getChildAt(0)).setImageDrawable(icons.get(r[0]));
            boolean elsewhere = (barred ? Core.apps(AppsActivity.this) : Core.barred(AppsActivity.this)).contains(r[0]);
            ((TextView) line.getChildAt(1)).setText(elsewhere ? r[1] + (barred ? "\nอยู่ในรายการเปิด VPN" : "\nอยู่ในรายการปิด VPN เสมอ") : r[1]);
            FrameLayout tick = (FrameLayout) line.getChildAt(2);
            tick.removeAllViews();
            if (on) tick.addView(look.badge("tick", look.accent, 26), new FrameLayout.LayoutParams(look.dp(26), look.dp(26)));
            else {
                android.graphics.drawable.GradientDrawable ring = look.round(0, 26 / 3f);
                ring.setStroke(look.dp(2), look.grey);
                View empty = new View(AppsActivity.this);
                empty.setBackground(ring);
                tick.addView(empty, new FrameLayout.LayoutParams(look.dp(26), look.dp(26)));
            }
            line.setContentDescription(r[1]);
            line.setStateDescription(on ? "เลือกแล้ว" : "ไม่ได้เลือก");
            look.press(line, 14, () -> { });
            line.setOnClickListener(v -> turn(v, r));
            return line;
        }
    }
}
