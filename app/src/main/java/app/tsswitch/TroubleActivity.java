package app.tsswitch;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

/** The problems by kind: how often, what they have in common, what helped, and a report to pass on. */
public class TroubleActivity extends Activity {
    private Look look;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        look = new Look(this);
        LinearLayout page = look.open("ปัญหาที่พบ", "จำไว้ 90 วัน ในเครื่องนี้เท่านั้น", false);

        LinearLayout help = look.card(page);
        help.addView(look.text("ส่งรายงานให้คนช่วยดู", 16, look.text, true));
        help.addView(look.text("ซ่อนชื่อแอปให้แล้ว ไม่มีชื่อ Wi-Fi หรือบัญชี ปุ่ม Claude จะให้อ่านรายงานก่อนส่ง", 14, look.sub, false), look.below(2));
        LinearLayout r = look.row();
        LinearLayout.LayoutParams left = Look.rest(), right = Look.rest();
        right.leftMargin = look.dp(8);
        r.addView(look.button("คัดลอก", false, this::copy), left);
        r.addView(look.button("ให้ Claude ช่วย", true, this::claude), right);
        help.addView(r, look.below(12));

        Map<String, List<JSONObject>> groups = Trouble.groups(this);
        if (groups.isEmpty()) {
            look.card(page).addView(look.line(look.badge("tick", Look.MINT, 40), "ยังไม่พบปัญหา", "พบเมื่อไหร่จะจดไว้ที่นี่ให้เอง", null));
            return;
        }
        for (Map.Entry<String, List<JSONObject>> e : groups.entrySet()) group(page, e.getKey(), e.getValue());
        page.addView(look.button("ล้างประวัติปัญหา", false, () -> look.ask("ล้างประวัติปัญหา?", "วิธีที่เคยได้ผลจะหายไปด้วย เอากลับมาไม่ได้", "ล้าง", () -> { Trouble.clear(this); recreate(); })), look.below(20));
    }

    private void group(LinearLayout page, String kind, List<JSONObject> l) {
        boolean on = Trouble.goesOn(l);
        LinearLayout c = look.card(page);
        c.addView(look.line(look.badge("warn", on ? Look.CRIMSON : look.grey, 40), Trouble.name(kind), (on ? "ยังไม่หาย · " : "") + l.size() + " ครั้ง · ล่าสุด " + Trouble.when(Trouble.last(l)), null));
        String helped = Trouble.helped(l), pattern = Trouble.pattern(l);
        part(c, helped == null ? "ลองทำ" : "เคยกลับมาใช้ได้หลังจาก", helped == null ? Trouble.advice(kind) : helped);
        if (pattern != null) part(c, "มักเกิด", pattern);

        JSONObject asked = Trouble.asked(l);
        if (asked != null) {
            long which = asked.optLong("start");
            c.addView(look.text("ครั้ง " + Trouble.when(which) + " ก่อนกลับมาใช้ได้ คุณทำอะไร?", 16, look.text, true), look.below(14));
            c.addView(look.button("เลือกคำตอบ", true, () -> {
                String[] choices = java.util.Arrays.copyOf(Trouble.FIXES, Trouble.FIXES.length + 1);
                choices[choices.length - 1] = "ไม่แน่ใจ";
                look.choose("ก่อนกลับมาใช้ได้ คุณทำอะไร?", choices, i -> { Trouble.answered(this, kind, which, i < Trouble.FIXES.length ? choices[i] : null); recreate(); });
            }), look.below(8));
        }
        TextView more = look.text("", 14, look.sub, false);
        StringBuilder s = new StringBuilder();
        for (int i = l.size() - 1; i >= Math.max(0, l.size() - 5); i--) s.append(s.length() == 0 ? "" : "\n\n").append(Trouble.line(l.get(i)));
        more.setText(s);
        more.setVisibility(android.view.View.GONE);
        TextView[] b = new TextView[1];
        b[0] = look.button("ดูรายละเอียด", false, () -> {
            boolean show = more.getVisibility() == android.view.View.GONE;
            more.setVisibility(show ? android.view.View.VISIBLE : android.view.View.GONE);
            b[0].setText(show ? "ซ่อนรายละเอียด" : "ดูรายละเอียด");
        });
        c.addView(b[0], look.below(14));
        c.addView(more, look.below(10));
    }

    private void part(LinearLayout c, String name, String words) {
        c.addView(look.text(name, 14, look.accent, true), look.below(12));
        c.addView(look.text(words, 16, look.text, false));
    }

    private void copy() {
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("TS Switch", Trouble.report(this, true)));
        look.buzz(getWindow().getDecorView());
        // Android 13 and later show by themselves that something was copied.
    }

    private void claude() { startActivity(new Intent(this, ReportActivity.class)); }
}
