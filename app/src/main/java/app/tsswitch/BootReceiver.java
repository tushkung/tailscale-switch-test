package app.tsswitch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After a restart or an update the watching starts again by itself, if the switch was on. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        // No tunnel outlives a restart, so none that comes up now was opened from here.
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) Core.keep(c, false, Core.stuck(c), Rule.NONE);
        if (!Core.on(c)) return;
        try { Core.start(c); } catch (RuntimeException e) { Core.say(c, "เริ่มเองหลังเปิดเครื่องไม่ได้ เปิด TS Switch 1 ครั้ง"); }
    }
}
