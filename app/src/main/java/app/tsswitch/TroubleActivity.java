package app.tsswitch;

import android.app.Activity;
import android.content.ActivityNotFoundException;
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
    static final String CLAUDE = "com.anthropic.claude";
    private Look look;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        look = new Look(this);
        LinearLayout page = look.open("ปัญหาที่พบ", "จำไว้ 90 วัน ในเครื่องนี้เท่านั้น", false);

        LinearLayout help = look.card(page);
        help.addView(look.text("ส่งรายงานให้คนช่วยดู", 16, look.text, true));
        help.addView(look.text("มีรุ่นแอป ปัญหา และชื่อแอปในกิจกรรมล่าสุด ไม่มีชื่อ Wi-Fi หรือบัญชี คุณได้อ่านก่อนส่งเสมอ", 14, look.sub, false), look.below(2));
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
        part(c, helped == null ? "ลองทำ" : "เคยหายด้วย", helped == null ? Trouble.advice(kind) : helped);
        if (pattern != null) part(c, "มักเกิด", pattern);

        JSONObject asked = Trouble.asked(l);
        if (asked != null) {
            c.addView(look.text("ครั้งวันที่ " + Trouble.when(asked.optLong("start")) + " หายเพราะอะไร?", 16, look.text, true), look.below(14));
            for (String f : Trouble.FIXES) c.addView(look.button(f, false, () -> { Trouble.answered(this, kind, f); recreate(); }), look.below(6));
            c.addView(look.button("ไม่แน่ใจ", false, () -> { Trouble.answered(this, kind, null); recreate(); }), look.below(6));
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
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("TS Switch", Trouble.report(this)));
        look.buzz(getWindow().getDecorView());
        // Android 13 and later show by themselves that something was copied.
    }

    /** Hands the report to the Claude app on this phone. Nothing is sent until the person presses send there. */
    private void claude() {
        String words = "ช่วยวิเคราะห์ปัญหาของแอป TS Switch จากรายงานนี้ แยกสิ่งที่ยืนยันได้ออกจากสิ่งที่คาดเดา แล้วบอกว่าควรลองทำอะไรก่อน ตอบเป็นภาษาไทยสั้นๆ\n\n" + Trouble.report(this);
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words);
        try {
            startActivity(new Intent(send).setPackage(CLAUDE));
        } catch (ActivityNotFoundException none) {
            startActivity(Intent.createChooser(send, "ส่งรายงานไปที่"));
        }
    }
}
