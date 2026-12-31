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
    private long frontAt, since, offAt, unknownAt, dueAt, silentAt, aliveAt;
    private String said = "", silentApp, silentIn;
    /** The incidents that go on, by when they began; 0 for none. */
    private long noAnswer, notClosed, silence;
    private boolean retried;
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
        noAnswer = goesOn(Trouble.NO_ANSWER);
        notClosed = goesOn(Trouble.NOT_CLOSED);
        silence = goesOn(Trouble.SILENT);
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
        if (!started) { started = true; Core.say(this, "เริ่มเฝ้าดู"); h.post(this::wasStopped); }
        soon(0);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        unregisterReceiver(events);
        // Ended in an orderly way: not "stopped in the middle".
        Core.prefs(this).edit().putLong("alive", 0).commit();
        thread.quitSafely();
        super.onDestroy();
    }

    /** Was this ended in the middle, not by a restart of the phone, an update or the switch? */
    private void wasStopped() {
        long alive = Core.prefs(this).getLong("alive", 0), now = System.currentTimeMillis(), gone = now - alive;
        boolean same = Trouble.version(this, getPackageName()).equals(Core.prefs(this).getString("ran", ""));
        if (Core.on(this) && alive > 0 && same && gone > 120000 && gone < SystemClock.elapsedRealtime())
            Trouble.past(this, Trouble.STOPPED, null, "หยุดไประหว่าง " + Trouble.when(alive) + " ถึง " + Trouble.when(now) + " โดยไม่ได้รีสตาร์ตเครื่องหรืออัปเดต", Trouble.LIKELY, plugged(), alive);
        Core.prefs(this).edit().putString("ran", Trouble.version(this, getPackageName())).apply();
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

    /** What helped before, or else what is worth trying. */
    private String advice(String kind) {
        java.util.List<org.json.JSONObject> l = Trouble.groups(this).get(kind);
        String helped = l == null ? null : Trouble.helped(l);
        return helped == null ? Trouble.advice(kind) : "เคยกลับมาใช้ได้หลังจาก: " + helped;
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

    private long goesOn(String kind) {
        org.json.JSONObject o = Trouble.open(this, kind);
        return o == null ? 0 : o.optLong("start");
    }

    /**
     * Ends the incidents that go on, by what is there now and not by a change having been seen: it may have changed
     * while this was not running, or while nobody could tell whose VPN it was.
     */
    private void settle(int tunnel, boolean screen) {
        if (noAnswer != 0 && tunnel == Core.TAILSCALE_VPN) {
            // Late but by itself; or the person did something in between that cannot be seen from here.
            if (rule.event == Rule.UP) Trouble.end(this, Trouble.NO_ANSWER, noAnswer, retried ? "กดลองใหม่แล้ว Tailscale ตอบ" : "Tailscale ตอบช้า", Trouble.LIKELY);
            else Trouble.end(this, Trouble.NO_ANSWER, noAnswer, "", Trouble.ASK);
            noAnswer = 0;
        }
        if (notClosed != 0 && tunnel == Core.NO_VPN) {
            Trouble.end(this, Trouble.NOT_CLOSED, notClosed, rule.event == Rule.DOWN ? "Tailscale ปิดช้า" : "ปิดเองหรือ Tailscale ปิดช้า", Trouble.LIKELY);
            notClosed = 0;
        }
        // This one belongs to one visit to one app: a VPN that comes up later, for another, says nothing about it.
        if (silence != 0 && (!screen || silentApp == null || front != null && !front.equals(silentApp))) {
            Trouble.end(this, Trouble.SILENT, silence, "", Trouble.LEFT);
            silence = 0;
        } else if (silence != 0 && tunnel == Core.TAILSCALE_VPN) {
            Trouble.end(this, Trouble.SILENT, silence, rule.event == Rule.UP ? "สั่งเปิดได้หลังอ่านสถานะใหม่" : "VPN ถูกเปิดจากที่อื่น", Trouble.LIKELY);
            silence = 0;
        }
    }

    private void tick() {
        long now = SystemClock.elapsedRealtime();
        // Asked to look again within half a second, and it was much longer: the phone held this app still meanwhile.
        if (dueAt > 0 && now - dueAt > 5000) {
            Core.say(this, "TS Switch ทำงานช้าไป " + (now - dueAt) / 1000 + " วินาที");
            if (now - dueAt > 15000) Trouble.past(this, Trouble.HELD, null, "ตั้งเวลาไว้ไม่ถึง 1 วินาที แต่ได้ทำงานอีกทีหลัง " + Trouble.span((now - dueAt) / 1000) + " อาจเพราะเครื่องพักแอปไว้", Trouble.LIKELY, plugged(), System.currentTimeMillis() - (now - dueAt));
        }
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
            if (left <= 0) retried = true;
            if (left > 0) Core.say(this, "คำสั่งเดิมอาจยังค้างอยู่ รออีก " + (left / 1000 + 1) + " วินาทีแล้วกดใหม่");
        }

        int act = rule.step(now, want, tunnel == Core.TAILSCALE_VPN, screen && Core.TAILSCALE.equals(front), barred);
        // A chosen app is in front, the VPN is down, and nothing is asked: say why, once for each reason.
        String why = "";
        if (on && screen && act != Rule.CONNECT && rule.sent == Rule.NONE && tunnel != Core.TAILSCALE_VPN && front != null && Core.apps(this).contains(front))
            why = locks.isKeyguardLocked() ? "" : barred ? "อยู่ในรายการปิด VPN ด้วย" : Core.pausedUntil(this) > System.currentTimeMillis() ? "พักอยู่" : tunnel == Core.OTHER_VPN ? "มี VPN อื่น หรือยังไม่รู้ว่าเป็นของใคร"
                    : rule.stuck ? "ครั้งก่อน Tailscale ไม่ตอบ" : !Core.installed(this) ? "ไม่พบแอป Tailscale" : rule.wasAsked() ? "VPN เพิ่งถูกปิดระหว่างใช้แอปนี้" : "";
        if (!why.isEmpty() && !why.equals(said)) Core.say(this, Core.marked(this, front) + " อยู่บนจอแต่ไม่สั่งเปิด: " + why);
        said = why;
        // Kept before the command goes out, so that a tunnel asked for is known as ours even if this is stopped now.
        if (rule.ours != ours || rule.stuck != stuck || rule.sent != due) Core.keep(this, rule.ours, rule.stuck, rule.sent);
        if (act != Rule.NONE) Core.ask(this, act == Rule.CONNECT);

        String at = screen ? front : null;
        settle(tunnel, screen);
        if (rule.event == Rule.DOWN || rule.event == Rule.DOWN_NOT_OURS) Core.prefs(this).edit().putLong("lastUp", System.currentTimeMillis()).apply();
        if (rule.event == Rule.NO_ANSWER) { retried = false; noAnswer = Trouble.begin(this, Trouble.NO_ANSWER, at, "สั่งเปิดแล้ว รอ 20 วินาที VPN ไม่ขึ้น", Trouble.UNKNOWN, plugged()); }
        if (rule.event == Rule.NOT_CLOSED) notClosed = Trouble.begin(this, Trouble.NOT_CLOSED, at, "สั่งปิดแล้ว รอ 10 วินาที VPN ยังอยู่", Trouble.UNKNOWN, plugged());

        // A chosen app is in front, and for ten seconds nothing was asked and nothing explains it.
        boolean silent = chosen && on && screen && act == Rule.NONE && rule.sent == Rule.NONE && !rule.stuck && tunnel == Core.NO_VPN && Core.installed(this) && !barred
                && Core.pausedUntil(this) <= System.currentTimeMillis() && !rule.wasAsked();
        if (!silent || !front.equals(silentIn)) silentAt = 0; // the ten seconds are of one app
        silentIn = front;
        if (!silent) { /* nothing to time */ }
        else if (silentAt == 0) silentAt = now;
        else if (now - silentAt > 10000) {
            silentAt = Long.MAX_VALUE / 2; // once for each visit
            String cause = "ไม่มีเงื่อนไขไหนขวาง แต่ไม่ได้สั่ง";
            Core.say(this, Core.marked(this, at) + " อยู่บนจอ 10 วินาทีแล้วไม่ได้สั่งเปิด: " + cause);
            silentApp = at;
            silence = Trouble.begin(this, Trouble.SILENT, at, cause, Trouble.UNKNOWN, plugged());
            rule.lookAgain();
            front = null; frontAt = 0; since = System.currentTimeMillis() - 3600 * 1000L; // read anew which app is in front
        }
        if (!screen) { if (aliveAt != 0) { aliveAt = 0; Core.prefs(this).edit().putLong("alive", 0).apply(); } }
        else if (System.currentTimeMillis() - aliveAt > 60000) { aliveAt = System.currentTimeMillis(); Core.prefs(this).edit().putLong("alive", aliveAt).apply(); }

        switch (rule.event) {
            case Rule.UP: Core.say(this, "VPN ขึ้นใน " + rule.took + " ms"); break;
            case Rule.UP_NOT_OURS: Core.say(this, "VPN ขึ้น (เปิดเอง ที่นี่จะไม่ปิดให้)"); break;
            case Rule.DOWN: Core.say(this, "VPN ปิดใน " + rule.took + " ms"); break;
            case Rule.DOWN_NOT_OURS: Core.say(this, "VPN ปิด (ไม่ได้สั่งจากที่นี่)"); break;
            case Rule.NO_ANSWER:
                Core.say(this, "Tailscale ไม่ตอบใน 20 วินาที หยุดสั่งแล้ว");
                trouble("Tailscale ไม่ตอบ", advice(Trouble.NO_ANSWER) + " จะไม่สั่งซ้ำจนกว่า VPN จะขึ้นอีกครั้ง");
                break;
            case Rule.NOT_CLOSED:
                Core.say(this, "VPN ไม่ปิดใน 10 วินาที");
                trouble("Tailscale ยังไม่ปิด", advice(Trouble.NOT_CLOSED));
                break;
            default: break;
        }
        if (rule.event == Rule.UP || rule.event == Rule.UP_NOT_OURS || rule.event == Rule.DOWN || rule.event == Rule.DOWN_NOT_OURS)
            getSystemService(NotificationManager.class).cancel(2);
        if (act == Rule.CONNECT) Core.say(this, "สั่งเปิด: " + (screen ? Core.marked(this, front) + " อยู่บนจอ" : "จอปิดและเสียบชาร์จอยู่"));
        if (act == Rule.DISCONNECT) Core.say(this, "สั่งปิด: " + (!on ? "ปิดสวิตช์แล้ว" : barred ? Core.marked(this, front) + " ใช้กับ VPN ไม่ได้" : screen ? "ไม่ได้ใช้แอปที่เลือก (" + Core.marked(this, front) + ")" : "จอปิด"));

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
