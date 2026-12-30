package com.tas.tstest;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Three buttons and what came of them. Nothing here leaves the phone except the optional try to reach the address typed in. */
public class MainActivity extends Activity {
    private TextView state, log;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(pad, pad, pad, pad);
        state = new TextView(this);
        state.setTextSize(18);
        page.addView(state);

        EditText where = new EditText(this);
        where.setHint("ไม่บังคับ: ชื่อเครื่อง:พอร์ต ที่จะลองต่อ");
        where.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        where.setText(Test.prefs(this).getString("where", ""));
        page.addView(where);

        Runnable keep = () -> Test.prefs(this).edit().putString("where", where.getText().toString()).apply();
        page.addView(button("1. ทดสอบตอนนี้ (แอปอยู่บนจอ)", () -> { keep.run(); new Thread(() -> Test.round(this, "แอปอยู่บนจอ")).start(); }));
        page.addView(button("2. ทดสอบเบื้องหลัง: กดแล้วกลับหน้าโฮมใน 15 วินาที", () -> { keep.run(); startForegroundService(new Intent(this, TestService.class).putExtra("wait", 15)); }));
        page.addView(button("3. ทดสอบจอปิด: กดแล้วปิดจอใน 15 วินาที รอ 1 นาที", () -> { keep.run(); startForegroundService(new Intent(this, TestService.class).putExtra("wait", 15)); }));
        page.addView(button("สั่งเปิด Tailscale", () -> Test.ask(this, true)));
        page.addView(button("สั่งปิด Tailscale", () -> Test.ask(this, false)));
        page.addView(button("ล้างผล", () -> { Test.prefs(this).edit().remove("log").apply(); show(); }));

        log = new TextView(this);
        log.setTextSize(13);
        log.setTextIsSelectable(true);
        page.addView(log);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        scroll.setFitsSystemWindows(true);
        setContentView(scroll);
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] { android.Manifest.permission.POST_NOTIFICATIONS }, 1);
    }

    private Button button(String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void show() {
        state.setText("แอปนี้เห็น VPN: " + (Test.vpn(this) ? "เปิดอยู่" : "ปิดอยู่") + (Test.installed(this) ? "" : "\nไม่พบแอป Tailscale"));
        log.setText(Test.log(this));
    }

    @Override protected void onResume() {
        super.onResume();
        Test.onChange = () -> runOnUiThread(this::show);
        show();
        state.postDelayed(new Runnable() {
            @Override public void run() { if (Test.onChange != null) { show(); state.postDelayed(this, 1000); } }
        }, 1000);
    }

    @Override protected void onPause() { Test.onChange = null; super.onPause(); }
}
