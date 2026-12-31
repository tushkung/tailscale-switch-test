package app.tsswitch;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The report as it will be handed on, to be read first. */
public class ReportActivity extends Activity {
    static final String CLAUDE = "com.anthropic.claude";
    private Look look;
    private TextView words;
    private boolean hide = true;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        look = new Look(this);
        LinearLayout page = look.open("รายงาน", "อ่านก่อนส่ง", false);
        LinearLayout top = look.card(page);
        top.addView(look.line(null, "ซ่อนชื่อแอป", "แทนด้วยกลุ่ม เช่น [แอปที่เปิด VPN]", look.toggle(true, "ซ่อนชื่อแอป", on -> { hide = on; words.setText(Trouble.report(this, hide)); })));
        LinearLayout r = look.row();
        LinearLayout.LayoutParams right = Look.rest();
        right.leftMargin = look.dp(8);
        r.addView(look.button("คัดลอก", false, () -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("TS Switch", words.getText().toString()));
            look.buzz(r);
        }), Look.rest());
        r.addView(look.button("เปิดใน Claude", true, this::claude), right);
        top.addView(r, look.below(12));
        top.addView(look.text("ส่งต่อไปแอป Claude ในเครื่อง ถ้าคุณกดส่งในนั้น รายงานจะออกจากเครื่องไปที่ Claude", 14, look.sub, false), look.below(10));
        words = look.text(Trouble.report(this, true), 14, look.text, false);
        words.setTextIsSelectable(true);
        look.card(page).addView(words);
    }

    /** Hands the report to the Claude app on this phone. It leaves the phone only when the person sends it there. */
    private void claude() {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                "ช่วยวิเคราะห์ปัญหาของแอป TS Switch จากรายงานนี้ แยกสิ่งที่ยืนยันได้ออกจากสิ่งที่คาดเดา แล้วบอกว่าควรลองทำอะไรก่อน ตอบเป็นภาษาไทยสั้นๆ\n\n" + words.getText());
        try {
            startActivity(new Intent(send).setPackage(CLAUDE));
        } catch (ActivityNotFoundException none) {
            startActivity(Intent.createChooser(send, "ส่งรายงานไปที่"));
        }
    }
}
