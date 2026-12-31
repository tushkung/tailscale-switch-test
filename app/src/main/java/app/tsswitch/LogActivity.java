package app.tsswitch;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Everything that was noted, newest first, by day. */
public class LogActivity extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Look look = new Look(this);
        LinearLayout page = look.open("กิจกรรมล่าสุด", "เก็บไว้ในเครื่องนี้เท่านั้น", false);
        String day = "";
        LinearLayout card = null;
        for (String line : Core.log(this).split("\n")) {
            if (line.length() < 16) continue;
            if (!line.startsWith(day) || day.isEmpty()) {
                day = line.substring(0, 5);
                page.addView(look.text(day, 14, look.sub, true), look.below(16));
                card = look.card(page);
            }
            String words = line.substring(16);
            LinearLayout r = look.row();
            r.setPadding(0, look.dp(4), 0, look.dp(4));
            android.view.View dot = new android.view.View(this);
            dot.setBackground(look.round(color(look, words), 4));
            r.addView(dot, look.size(8, 8));
            TextView at = look.text(line.substring(6, 14), 14, look.sub, false);
            at.setPadding(look.dp(10), 0, look.dp(10), 0);
            r.addView(at);
            TextView what = look.text(words, 14, look.text, false);
            what.setTextIsSelectable(true);
            r.addView(what, Look.rest());
            card.addView(r);
        }
        if (card == null) { look.card(page).addView(look.text("ยังไม่มีกิจกรรม", 16, look.sub, false)); return; }
        page.addView(look.button("ล้างประวัติ", false, () -> look.ask("ล้างประวัติ?", "บันทึกทั้งหมดในหน้านี้จะหายไป เอากลับมาไม่ได้", "ล้าง", () -> { Core.prefs(this).edit().remove("log").commit(); recreate(); })), look.below(20));
    }

    private static int color(Look look, String w) {
        if (w.contains("ไม่ตอบ") || w.contains("ไม่ปิดใน") || w.contains("ไม่พบ")) return Look.CRIMSON;
        if (w.startsWith("VPN ขึ้น")) return Look.MINT;
        if (w.startsWith("สั่ง")) return Look.SKY;
        if (w.startsWith("พัก") || w.startsWith("ทำงานต่อ")) return look.accent;
        return look.grey;
    }
}
