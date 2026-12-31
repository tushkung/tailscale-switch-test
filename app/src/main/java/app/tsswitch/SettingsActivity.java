package app.tsswitch;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;

/** What is set once and then left alone. */
public class SettingsActivity extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Look look = new Look(this);
        LinearLayout page = look.open("การตั้งค่าเพิ่มเติม", null, false);

        LinearLayout a = look.card(page);
        a.addView(look.text("ธีมหน้าจอ", 16, look.text, true));
        LinearLayout r = look.row();
        String[] names = { "ตามเครื่อง", "สว่าง", "มืด" };
        for (int i = 0; i < 3; i++) {
            int which = i;
            LinearLayout.LayoutParams p = Look.rest();
            if (i > 0) p.leftMargin = look.dp(8);
            r.addView(look.button(names[i], Core.theme(this) == i, () -> { Core.prefs(this).edit().putInt("theme", which).commit(); look.buzz(r); recreate(); }), p);
        }
        a.addView(r, look.below(10));

        LinearLayout b = look.card(page);
        b.addView(look.line(null, "แจ้งเตือนเมื่อ Tailscale มีปัญหา", "ตอนไม่ตอบ หรือปิดไม่ลงก่อนเข้าแอปธนาคาร",
                look.toggle(Core.notifies(this), "แจ้งเตือนเมื่อ Tailscale มีปัญหา", on -> Core.prefs(this).edit().putBoolean("notify", on).commit())));
        b.addView(look.line(null, "สั่นเมื่อกด", "เฉพาะตอนคุณกดเอง ไม่สั่นตอน VPN เปิดหรือปิด",
                look.toggle(Core.buzzes(this), "สั่นเมื่อกด", on -> Core.prefs(this).edit().putBoolean("buzz", on).commit())), look.below(8));

        LinearLayout c = look.card(page);
        c.addView(look.line(null, "สิทธิ์ดูแอปบนจอ", Core.mayWatch(this) ? "ให้แล้ว" : "ยังไม่ได้ให้", look.sign("next", look.grey, 20)));
        look.press(c, 20, () -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));

        LinearLayout e = look.card(page);
        e.addView(look.line(null, "ข้อมูลแอปและแบตเตอรี่", "ให้เลือก Allow background activity ในหน้า Battery usage", look.sign("next", look.grey, 20)));
        look.press(e, 20, () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));

        String version = "";
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception unknown) { /* left out */ }
        page.addView(look.text("TS Switch " + version + " · ไม่มีสิทธิ์อินเทอร์เน็ต ข้อมูลอยู่ในเครื่องนี้เท่านั้น", 14, look.sub, false), look.below(20));
    }
}
