package app.tsswitch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After a restart or an update the watching starts again by itself, if the switch was on. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        if (!Core.on(c)) return;
        try { Core.start(c); } catch (RuntimeException e) { Core.say(c, "เริ่มเองหลังเปิดเครื่องไม่ได้ เปิด TS Switch 1 ครั้ง"); }
    }
}
