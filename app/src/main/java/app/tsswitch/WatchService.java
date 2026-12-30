package app.tsswitch;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.Set;

/**
 * Watches which app is in front while the screen is on, and asks Tailscale to connect or disconnect to match.
 * Everything here runs on one thread of its own.
 */
public class WatchService extends Service {
    private static final long LOOK_MS = 500, AGAIN_MS = 3000, IDLE_MS = 60000, REST_MS = 60000;
    private static final int TRIES = 6;

    private HandlerThread thread;
    private Handler h;
    private PowerManager power;
    private BatteryManager battery;
    private UsageStatsManager usage;
    private BroadcastReceiver events;
    private final Runnable tick = this::tick;

    private String front;
    private long frontAt, since, offAt, sentAt, askedAt;
    private int asked = Rule.NONE, tries;
    private Boolean wanted;
    private boolean up, started;
    private String shown = "";

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        power = getSystemService(PowerManager.class);
        battery = getSystemService(BatteryManager.class);
        usage = getSystemService(UsageStatsManager.class);
        thread = new HandlerThread("watch");
        thread.start();
        h = new Handler(thread.getLooper());
        since = System.currentTimeMillis() - 3 * 3600 * 1000L;
        offAt = SystemClock.elapsedRealtime();
        up = Core.vpn(this);
        events = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) offAt = SystemClock.elapsedRealtime();
                soon(0);
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        registerReceiver(events, f, null, h, Context.RECEIVER_NOT_EXPORTED);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("watch", "TS Switch", NotificationManager.IMPORTANCE_MIN));
        startForeground(1, note("กำลังเฝ้าดู"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        if (!started) { started = true; Core.say(this, "เริ่มเฝ้าดู"); }
        soon(0);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        unregisterReceiver(events);
        thread.quitSafely();
        super.onDestroy();
    }

    private Notification note(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "watch").setSmallIcon(android.R.drawable.stat_notify_sync_noanim).setContentTitle("TS Switch").setContentText(text).setContentIntent(open).setOngoing(true).build();
    }

    private void soon(long ms) {
        h.removeCallbacks(tick);
        h.postDelayed(tick, ms);
    }

    /** The last app that came to the front. System sheets that open over an app (a permission question, the share sheet) do not count. */
    private void look() {
        long now = System.currentTimeMillis();
        try {
            UsageEvents all = usage.queryEvents(since, now + 1000);
            if (all == null) return;
            UsageEvents.Event e = new UsageEvents.Event();
            while (all.hasNextEvent()) {
                all.getNextEvent(e);
                if (e.getEventType() != UsageEvents.Event.ACTIVITY_RESUMED || e.getTimeStamp() < frontAt) continue;
                String p = e.getPackageName();
                if (p == null || p.equals("android") || p.endsWith(".permissioncontroller") || p.endsWith(".intentresolver")) continue;
                front = p;
                frontAt = e.getTimeStamp();
            }
            since = now - 2000;
        } catch (RuntimeException e) {
            // Without the permission nothing is known: the tunnel is then left as it is wanted with no app in front.
        }
    }

    private void tick() {
        long now = SystemClock.elapsedRealtime();
        boolean on = Core.on(this), screen = power.isInteractive(), watch = Core.mayWatch(this);
        if (screen && watch) look();
        seen = front;
        Set<String> apps = Core.apps(this);
        boolean chosen = watch && front != null && apps.contains(front);
        boolean charging = battery.isCharging(), rested = !screen && now - offAt >= REST_MS;
        boolean want = Rule.want(on, screen, chosen, Core.whileCharging(this), charging, rested);

        boolean nowUp = Core.vpn(this);
        if (nowUp != up) {
            up = nowUp;
            if (asked == (up ? Rule.CONNECT : Rule.DISCONNECT)) Core.say(this, (up ? "VPN ขึ้นใน " : "VPN ปิดใน ") + (now - askedAt) + " ms");
            else Core.say(this, up ? "VPN ขึ้น (ไม่ได้สั่งจากที่นี่)" : "VPN ปิด (ไม่ได้สั่งจากที่นี่)");
        }
        boolean ours = Core.ours(this);
        int act = Rule.act(want, up, ours);
        boolean next = Rule.ours(want, up, ours);
        if (next != ours) Core.ours(this, next);

        if (wanted == null || wanted != want) {
            wanted = want;
            String why = want ? (screen ? Core.name(this, front) + " อยู่บนจอ" : "จอปิดและชาร์จอยู่")
                    : !on ? "ปิดสวิตช์แล้ว" : screen ? "ไม่ได้ใช้แอปที่เลือก (" + Core.name(this, front) + ")" : "จอปิดและไม่ได้ชาร์จ";
            if (act != Rule.NONE) Core.say(this, (want ? "สั่งเปิด: " : "สั่งปิด: ") + why);
            else if (!want && up) Core.say(this, "ไม่ปิด VPN เพราะไม่ได้เปิดจากที่นี่: " + why);
        }
        if (act == Rule.NONE) {
            asked = Rule.NONE;
            tries = 0;
        } else {
            if (act != asked) { asked = act; tries = 0; askedAt = now; sentAt = 0; }
            if (!Core.installed(this)) {
                if (tries++ == 0) Core.say(this, "ไม่พบแอป Tailscale");
            } else if (tries < TRIES && now - sentAt >= AGAIN_MS) {
                Core.ask(this, act == Rule.CONNECT);
                sentAt = now;
                if (++tries == TRIES) Core.say(this, "สั่งแล้ว " + TRIES + " ครั้ง VPN ยังไม่" + (act == Rule.CONNECT ? "ขึ้น" : "ปิด") + " ลองเปิดแอป Tailscale ดู");
            }
        }

        String text = !watch ? "ยังไม่ได้ให้สิทธิ์ดูแอปที่อยู่บนจอ" : up ? (next ? "VPN เปิดอยู่ (เปิดจากที่นี่)" : "VPN เปิดอยู่ (เปิดเอง)") : "VPN ปิดอยู่";
        if (!text.equals(shown)) {
            shown = text;
            getSystemService(NotificationManager.class).notify(1, note(text));
            Runnable r = Core.onChange;
            if (r != null) r.run();
        }

        if (!on && act == Rule.NONE) {
            Core.say(this, "หยุดเฝ้าดู");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return;
        }
        if (screen) soon(LOOK_MS);
        else if (act != Rule.NONE && tries < TRIES) soon(AGAIN_MS);
        else if (Core.whileCharging(this) && charging) soon(rested ? IDLE_MS : REST_MS - (now - offAt) + 100);
        // Otherwise nothing is due until the screen comes on or the charger changes; those wake this up.
    }

    /** For the page: which app this service last saw in front. */
    static volatile String seen;
}
