package app.tsswitch;

import android.app.KeyguardManager;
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

/**
 * Watches which app is in front while the screen is on, and asks Tailscale to connect or disconnect to match.
 * Everything here runs on one thread of its own.
 */
public class WatchService extends Service {
    private static final long LOOK_MS = 500, WAIT_MS = 200, IDLE_MS = 60000, OFF_MS = 60000;
    /** The person pressed "try again". */
    static volatile boolean again;

    private HandlerThread thread;
    private Handler h;
    private PowerManager power;
    private KeyguardManager locks;
    private UsageStatsManager usage;
    private BroadcastReceiver events;
    private final Runnable tick = this::tick;

    private String front;
    private long frontAt, since, offAt, unknownAt, dueAt;
    private String said = "";
    private Rule rule;
    private boolean started;
    private String shown = "";

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        power = getSystemService(PowerManager.class);
        locks = getSystemService(KeyguardManager.class);
        usage = getSystemService(UsageStatsManager.class);
        thread = new HandlerThread("watch");
        thread.start();
        h = new Handler(thread.getLooper());
        since = System.currentTimeMillis() - 3 * 3600 * 1000L;
        offAt = SystemClock.elapsedRealtime();
        rule = new Rule(Core.ours(this), Core.stuck(this), Core.due(this), SystemClock.elapsedRealtime());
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
        NotificationManager m = getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("watch", "กำลังเฝ้าดู", NotificationManager.IMPORTANCE_MIN));
        m.createNotificationChannel(new NotificationChannel("trouble", "Tailscale ไม่ตอบ", NotificationManager.IMPORTANCE_HIGH));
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
        return new Notification.Builder(this, "watch").setSmallIcon(R.drawable.ic_mark).setContentTitle("TS Switch").setContentText(text).setContentIntent(open).setOngoing(true).build();
    }

    private void soon(long ms) {
        dueAt = power.isInteractive() ? SystemClock.elapsedRealtime() + ms : 0;
        h.removeCallbacks(tick);
        h.postDelayed(tick, ms);
    }

    /** The last app that came to the front. System sheets that open over an app (a permission question, the share sheet) do not count. */
    private void look() {
        long now = System.currentTimeMillis();
        try {
            UsageEvents all = usage.queryEvents(since, now + 1000);
            if (all == null) { front = null; return; }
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
            // Nothing is known now: better no app than the last one.
            front = null;
        }
    }

    /** Plugged in, not "charging": a phone that rests at 80 % or is full is not charging, but is on its charger. */
    private boolean plugged() {
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    /** Says it where it is seen; a tap opens Tailscale. */
    private void trouble(String title, String text) {
        if (!Core.notifies(this)) return;
        Intent open = getPackageManager().getLaunchIntentForPackage(Core.TAILSCALE);
        if (open == null) open = new Intent(this, MainActivity.class);
        PendingIntent tap = PendingIntent.getActivity(this, 1, open, PendingIntent.FLAG_IMMUTABLE);
        getSystemService(NotificationManager.class).notify(2, new Notification.Builder(this, "trouble").setSmallIcon(R.drawable.ic_mark)
                .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(tap).setAutoCancel(true).build());
    }

    private void tick() {
        long now = SystemClock.elapsedRealtime();
        // Asked to look again within half a second, and it was much longer: the phone held this app still meanwhile.
        if (dueAt > 0 && now - dueAt > 5000) Core.say(this, "เครื่องหยุด TS Switch ไว้ " + (now - dueAt) / 1000 + " วินาที");
        dueAt = 0;
        int tunnel = Core.tunnel(this);
        // A VPN that is just coming up has no address yet: wait to see whose it is, but not for ever.
        if (tunnel != Core.UNKNOWN_VPN) unknownAt = 0;
        else if (unknownAt == 0) unknownAt = now;
        if (tunnel == Core.UNKNOWN_VPN) {
            if (now - unknownAt < 5000) { soon(WAIT_MS); return; }
            tunnel = Core.OTHER_VPN;
        }
        boolean on = Core.on(this), screen = power.isInteractive(), watch = Core.mayWatch(this);
        if (screen && watch) look();
        seen = front;
        boolean chosen = watch && front != null && !locks.isKeyguardLocked() && Core.apps(this).contains(front);
        boolean night = Core.whileCharging(this), plugged = night && plugged(), rested = !screen && now - offAt >= OFF_MS;
        boolean want = Rule.want(on, screen, chosen, night, plugged, rested) && Core.installed(this) && tunnel != Core.OTHER_VPN;
        // Paused: whatever is there stays as it is, up or down.
        if (on && Core.pausedUntil(this) > System.currentTimeMillis()) want = tunnel == Core.TAILSCALE_VPN;
        boolean ours = rule.ours, stuck = rule.stuck;
        int due = rule.sent;
        boolean barred = on && watch && screen && !locks.isKeyguardLocked() && front != null && Core.barred(this).contains(front);
        if (again) {
            again = false;
            long left = rule.retry(now);
            if (left > 0) Core.say(this, "คำสั่งเดิมอาจยังค้างอยู่ รออีก " + (left / 1000 + 1) + " วินาทีแล้วกดใหม่");
        }

        int act = rule.step(now, want, tunnel == Core.TAILSCALE_VPN, screen && Core.TAILSCALE.equals(front), barred);
        // A chosen app is in front, the VPN is down, and nothing is asked: say why, once for each reason.
        String why = "";
        if (on && screen && act != Rule.CONNECT && rule.sent == Rule.NONE && tunnel != Core.TAILSCALE_VPN && front != null && Core.apps(this).contains(front))
            why = locks.isKeyguardLocked() ? "" : barred ? "อยู่ในรายการปิด VPN ด้วย" : Core.pausedUntil(this) > System.currentTimeMillis() ? "พักอยู่" : tunnel == Core.OTHER_VPN ? "มี VPN อื่น หรือยังไม่รู้ว่าเป็นของใคร"
                    : rule.stuck ? "ครั้งก่อน Tailscale ไม่ตอบ" : !Core.installed(this) ? "ไม่พบแอป Tailscale" : rule.wasAsked() ? "VPN เพิ่งถูกปิดระหว่างใช้แอปนี้" : "";
        if (!why.isEmpty() && !why.equals(said)) Core.say(this, Core.name(this, front) + " อยู่บนจอแต่ไม่สั่งเปิด: " + why);
        said = why;
        // Kept before the command goes out, so that a tunnel asked for is known as ours even if this is stopped now.
        if (rule.ours != ours || rule.stuck != stuck || rule.sent != due) Core.keep(this, rule.ours, rule.stuck, rule.sent);
        if (act != Rule.NONE) Core.ask(this, act == Rule.CONNECT);

        switch (rule.event) {
            case Rule.UP: Core.say(this, "VPN ขึ้นใน " + rule.took + " ms"); break;
            case Rule.UP_NOT_OURS: Core.say(this, "VPN ขึ้น (เปิดเอง ที่นี่จะไม่ปิดให้)"); break;
            case Rule.DOWN: Core.say(this, "VPN ปิดใน " + rule.took + " ms"); break;
            case Rule.DOWN_NOT_OURS: Core.say(this, "VPN ปิด (ไม่ได้สั่งจากที่นี่)"); break;
            case Rule.NO_ANSWER:
                Core.say(this, "Tailscale ไม่ตอบใน 20 วินาที หยุดสั่งแล้ว");
                trouble("Tailscale ไม่ตอบ", "แตะเพื่อเปิด Tailscale ถ้าค้างที่ Starting ให้ออกจากระบบแล้วเข้าใหม่ TS Switch จะไม่สั่งซ้ำจนกว่า VPN จะขึ้นอีกครั้ง");
                break;
            case Rule.NOT_CLOSED:
                Core.say(this, "VPN ไม่ปิดใน 10 วินาที");
                trouble("Tailscale ยังไม่ปิด", "แตะเพื่อเปิด Tailscale แล้วปิดเองก่อนเข้าแอปธนาคาร");
                break;
            default: break;
        }
        if (rule.event == Rule.UP || rule.event == Rule.UP_NOT_OURS || rule.event == Rule.DOWN || rule.event == Rule.DOWN_NOT_OURS)
            getSystemService(NotificationManager.class).cancel(2);
        if (act == Rule.CONNECT) Core.say(this, "สั่งเปิด: " + (screen ? Core.name(this, front) + " อยู่บนจอ" : "จอปิดและเสียบชาร์จอยู่"));
        if (act == Rule.DISCONNECT) Core.say(this, "สั่งปิด: " + (!on ? "ปิดสวิตช์แล้ว" : barred ? Core.name(this, front) + " ใช้กับ VPN ไม่ได้" : screen ? "ไม่ได้ใช้แอปที่เลือก (" + Core.name(this, front) + ")" : "จอปิด"));

        if (rule.event == Rule.DOWN && barred)
            new android.os.Handler(getMainLooper()).post(() -> android.widget.Toast.makeText(this, "ปิด Tailscale แล้ว ถ้าแอปยังเตือนเรื่อง VPN ให้ปิดแอปแล้วเปิดใหม่", android.widget.Toast.LENGTH_LONG).show());
        boolean up = tunnel == Core.TAILSCALE_VPN;
        String text = !watch ? "ยังไม่ได้ให้สิทธิ์ดูแอปที่อยู่บนจอ" : rule.stuck ? "Tailscale ไม่ตอบ หยุดสั่งไว้" : up ? (rule.ours ? "VPN เปิดอยู่ (เปิดจากที่นี่)" : "VPN เปิดอยู่ (เปิดเอง)") : "VPN ปิดอยู่";
        if (!text.equals(shown)) {
            shown = text;
            getSystemService(NotificationManager.class).notify(1, note(text));
            Runnable r = Core.onChange;
            if (r != null) r.run();
        }

        if (!on && !rule.busy()) {
            Core.say(this, "หยุดเฝ้าดู");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return;
        }
        if (rule.sent != Rule.NONE) soon(WAIT_MS);
        // Also at night, when the tunnel just went down by itself: is it only blinking?
        else if (screen || rule.busy() && (!want || !up)) soon(up ? WAIT_MS : LOOK_MS);
        // The rest ends with the screen off: look then, or the VPN would stay up until the screen comes on.
        else if (on && up && Core.pausedUntil(this) > System.currentTimeMillis()) soon(Math.min(IDLE_MS, Core.pausedUntil(this) - System.currentTimeMillis() + 500));
        else if (night && plugged) soon(rested ? IDLE_MS : OFF_MS - (now - offAt) + 100);
        // Otherwise nothing is due until the screen comes on or the charger changes; those wake this up.
    }

    /** For the page: which app this service last saw in front. */
    static volatile String seen;
}
