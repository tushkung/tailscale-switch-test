package app.tsswitch;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What went wrong, kept for 90 days on this phone, so that what comes back can be seen as the same thing: how often,
 * in what circumstances, and what helped. It says how sure it is, and changes nothing by itself.
 * No network name, address, account or anything on the screen is kept.
 */
final class Trouble {
    static final String NO_ANSWER = "no_answer", NOT_CLOSED = "not_closed", SILENT = "silent", HELD = "held", STOPPED = "stopped";
    /** How sure the reason or the remedy is. */
    static final int UNKNOWN = 0, LIKELY = 1, SURE = 2, ASK = 3, SAID = 4, LEFT = 5;
    static final String[] FIXES = { "เปิด Tailscale เอง", "ออกจากระบบ Tailscale แล้วเข้าใหม่", "Force stop Tailscale", "รีสตาร์ตเครื่อง", "หายเอง ไม่ได้ทำอะไร" };
    private static final long DAY = 86400000L, KEEP = 90 * DAY;
    private static final int MOST = 300;

    private Trouble() { }

    static String name(String kind) {
        switch (kind) {
            case NO_ANSWER: return "Tailscale ไม่ตอบ";
            case NOT_CLOSED: return "ปิด VPN ไม่ลง";
            case SILENT: return "เข้าแอปแล้วไม่เปิด VPN ให้";
            case HELD: return "TS Switch ทำงานล่าช้า";
            default: return "TS Switch ถูกปิดกลางคัน";
        }
    }

    /** What to try when nothing is known to have helped before. */
    static String advice(String kind) {
        switch (kind) {
            case NO_ANSWER: return "เปิดแอป Tailscale ถ้าค้างที่ Starting ให้ออกจากระบบแล้วเข้าใหม่";
            case NOT_CLOSED: return "เปิดแอป Tailscale แล้วปิดเองก่อนเข้าแอปธนาคาร";
            case SILENT: return "เปิดแอปนั้นใหม่ ถ้ายังไม่ได้ให้เปิด Tailscale เอง";
            default: return "Battery usage ของ TS Switch ต้องเป็น Allow background activity และล็อกไว้ในหน้าแอปล่าสุด";
        }
    }

    static synchronized List<JSONObject> all(Context c) {
        List<JSONObject> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Core.prefs(c).getString("trouble", "[]"));
            long old = System.currentTimeMillis() - KEEP;
            for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optLong("start") >= old) l.add(a.getJSONObject(i));
        } catch (JSONException broken) { /* start again with nothing */ }
        return l;
    }

    private static void keep(Context c, List<JSONObject> l) {
        long old = System.currentTimeMillis() - KEEP;
        JSONArray a = new JSONArray();
        for (int i = Math.max(0, l.size() - MOST); i < l.size(); i++) if (l.get(i).optLong("start") >= old) a.put(l.get(i));
        Core.prefs(c).edit().putString("trouble", a.toString()).commit();
        Runnable r = Core.onChange;
        if (r != null) r.run();
    }

    static void clear(Context c) { Core.prefs(c).edit().remove("trouble").commit(); }

    static synchronized JSONObject open(Context c, String kind) {
        for (JSONObject o : all(c)) if (kind.equals(o.optString("kind")) && o.optLong("end") == 0) return o;
        return null;
    }

    static int unsolved(Context c) {
        int n = 0;
        for (JSONObject o : all(c)) if (o.optLong("end") == 0) n++;
        return n;
    }

    /** One thing that goes on is one incident, however often it is noticed. Returns when it began, by which it is known. */
    static synchronized long begin(Context c, String kind, String app, String reason, int sure, boolean plugged) {
        List<JSONObject> l = all(c);
        for (JSONObject o : l) if (kind.equals(o.optString("kind")) && o.optLong("end") == 0) return o.optLong("start");
        long start = System.currentTimeMillis();
        for (JSONObject o : l) if (kind.equals(o.optString("kind"))) start = Math.max(start, o.optLong("start") + 1);
        l.add(make(c, kind, app, reason, sure, plugged, start));
        keep(c, l);
        return start;
    }

    /** Something that was over by the time it could be noticed. */
    static synchronized void past(Context c, String kind, String app, String reason, int sure, boolean plugged, long start) {
        List<JSONObject> l = all(c);
        JSONObject o = make(c, kind, app, reason, sure, plugged, start);
        try { o.put("end", System.currentTimeMillis()).put("fix", "กลับมาทำงานเอง").put("fixSure", LIKELY); } catch (JSONException never) { /* plain values */ }
        l.add(o);
        keep(c, l);
    }

    private static JSONObject make(Context c, String kind, String app, String reason, int sure, boolean plugged, long start) {
        long used = Core.prefs(c).getLong("lastUp", 0);
        JSONObject o = new JSONObject();
        try {
            o.put("kind", kind).put("start", start).put("end", 0).put("app", app == null ? "" : Core.name(c, app)).put("list", app == null ? 0 : Core.list(c, app)).put("why", reason).put("sure", sure)
                    .put("idle", used == 0 ? -1 : Math.max(0, (start - used) / 60000)).put("net", net(c)).put("plugged", plugged).put("version", version(c, c.getPackageName()));
        } catch (JSONException never) { /* plain values */ }
        return o;
    }

    /** That one incident is over. With ASK the person is asked on the page what helped, because it cannot be seen from here. */
    static synchronized void end(Context c, String kind, long start, String fix, int sure) {
        List<JSONObject> l = all(c);
        boolean found = false;
        for (JSONObject o : l) if (kind.equals(o.optString("kind")) && o.optLong("start") == start && o.optLong("end") == 0) {
            try { o.put("end", System.currentTimeMillis()).put("fix", fix).put("fixSure", sure); } catch (JSONException never) { /* plain values */ }
            found = true;
        }
        if (found) keep(c, l);
    }

    /** The person's answer to "what did you do before it worked again?", for that one incident, known by when it began. */
    static synchronized void answered(Context c, String kind, long start, String fix) {
        List<JSONObject> l = all(c);
        for (int i = l.size() - 1; i >= 0; i--) {
            JSONObject o = l.get(i);
            if (!kind.equals(o.optString("kind")) || o.optLong("start") != start || o.optInt("fixSure") != ASK) continue;
            try { o.put("fix", fix == null ? "ไม่ทราบ" : fix).put("fixSure", fix == null ? UNKNOWN : SAID); } catch (JSONException never) { /* plain values */ }
            break;
        }
        keep(c, l);
    }

    static JSONObject asked(List<JSONObject> group) {
        for (int i = group.size() - 1; i >= 0; i--) if (group.get(i).optInt("fixSure") == ASK) return group.get(i);
        return null;
    }

    /** By kind: those not solved first, then the latest. */
    static Map<String, List<JSONObject>> groups(Context c) {
        Map<String, List<JSONObject>> m = new HashMap<>();
        for (JSONObject o : all(c)) m.computeIfAbsent(o.optString("kind"), k -> new ArrayList<>()).add(o);
        List<String> kinds = new ArrayList<>(m.keySet());
        kinds.sort((x, y) -> {
            boolean a = goesOn(m.get(x)), b = goesOn(m.get(y));
            return a != b ? (a ? -1 : 1) : Long.compare(last(m.get(y)), last(m.get(x)));
        });
        Map<String, List<JSONObject>> sorted = new LinkedHashMap<>();
        for (String k : kinds) sorted.put(k, m.get(k));
        return sorted;
    }

    static boolean goesOn(List<JSONObject> g) { for (JSONObject o : g) if (o.optLong("end") == 0) return true; return false; }
    static long last(List<JSONObject> g) { long t = 0; for (JSONObject o : g) t = Math.max(t, o.optLong("start")); return t; }

    /** What the person most often did before it worked again. That it came after is known; that it was the reason is not. */
    static String helped(List<JSONObject> g) {
        Map<String, Integer> n = new HashMap<>();
        for (JSONObject o : g) {
            String f = o.optString("fix");
            if (o.optInt("fixSure") == SAID && !f.isEmpty() && !f.equals(FIXES[4])) n.merge(f, 1, Integer::sum);
        }
        String best = null;
        for (Map.Entry<String, Integer> e : n.entrySet()) if (best == null || e.getValue() > n.get(best)) best = e.getKey();
        return best == null ? null : best + " (" + n.get(best) + " ครั้ง)";
    }

    /** What most of them have in common, from three on; it is called a pattern, not a cause. */
    static String pattern(List<JSONObject> g) { return pattern(g, false); }

    private static String pattern(List<JSONObject> g, boolean hide) {
        int all = g.size();
        if (all < 3) return null;
        int idle = 0, plugged = 0;
        Map<String, Integer> apps = new HashMap<>(), nets = new HashMap<>();
        for (JSONObject o : g) {
            if (o.optLong("idle", -1) >= 10) idle++;
            if (o.optBoolean("plugged")) plugged++;
            if (!o.optString("app").isEmpty()) apps.merge(app(o, hide), 1, Integer::sum);
            nets.merge(o.optString("net"), 1, Integer::sum);
        }
        List<String> said = new ArrayList<>();
        if (idle * 4 >= all * 3) said.add("หลังไม่ได้ใช้ VPN เกิน 10 นาที " + idle + " จาก " + all + " ครั้ง");
        if (plugged * 4 >= all * 3) said.add("ตอนเสียบชาร์จ " + plugged + " จาก " + all + " ครั้ง");
        for (Map.Entry<String, Integer> e : apps.entrySet()) if (e.getValue() * 4 >= all * 3) said.add("ตอนใช้ " + e.getKey() + " " + e.getValue() + " จาก " + all + " ครั้ง");
        for (Map.Entry<String, Integer> e : nets.entrySet()) if (e.getValue() * 4 >= all * 3) said.add("บน " + e.getKey() + " " + e.getValue() + " จาก " + all + " ครั้ง");
        return said.isEmpty() ? null : String.join("\n", said);
    }

    static String when(long t) { return new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date(t)); }

    static String line(JSONObject o) { return line(o, false); }

    private static String app(JSONObject o, boolean hide) { return hide ? Core.LISTS[o.optInt("list")] : o.optString("app"); }

    private static String line(JSONObject o, boolean hide) {
        StringBuilder s = new StringBuilder(when(o.optLong("start")));
        if (!o.optString("app").isEmpty()) s.append(" · ").append(app(o, hide));
        s.append(" · ").append(o.optString("net"));
        long idle = o.optLong("idle", -1), end = o.optLong("end");
        if (idle >= 0) s.append(" · ไม่ได้ใช้ VPN มา ").append(span(idle * 60));
        s.append("\n").append(o.optInt("sure") == SURE ? "สาเหตุ: " : o.optInt("sure") == LIKELY ? "น่าจะเพราะ: " : "ยังไม่ทราบสาเหตุ: ").append(o.optString("why"));
        if (end == 0) s.append("\nยังไม่หาย");
        else if (o.optInt("fixSure") == LEFT) s.append("\nออกจากแอปนั้นไปก่อน จึงไม่รู้ว่าหายไหม");
        else s.append("\nกลับมาใช้ได้ใน ").append(span((end - o.optLong("start")) / 1000)).append(o.optInt("fixSure") == ASK ? " · ยังไม่ได้บอกว่าทำอะไรก่อนหาย"
                : o.optInt("fixSure") == SAID ? " · คุณบอกว่า: " + o.optString("fix")
                : o.optInt("fixSure") == LIKELY ? " · น่าจะ: " + o.optString("fix") : " · " + o.optString("fix"));
        return s.toString();
    }

    static String span(long seconds) {
        return seconds < 60 ? seconds + " วินาที" : seconds < 3600 ? seconds / 60 + " นาที" : seconds < 86400 ? seconds / 3600 + " ชม. " + seconds % 3600 / 60 + " นาที" : seconds / 86400 + " วัน";
    }

    /** Everything needed to look into it, as plain text. The person reads it before it goes anywhere. With hide no app is named. */
    static String report(Context c, boolean hide) {
        StringBuilder s = new StringBuilder("รายงานปัญหา TS Switch · ").append(when(System.currentTimeMillis())).append("\n");
        s.append("TS Switch ").append(version(c, c.getPackageName())).append(" · Tailscale ").append(version(c, Core.TAILSCALE)).append(" · Android ").append(android.os.Build.VERSION.RELEASE).append(" · ").append(android.os.Build.MODEL).append("\n");
        int tunnel = Core.tunnel(c);
        s.append("อัตโนมัติ ").append(Core.on(c) ? "เปิด" : "ปิด").append(" · สิทธิ์ดูแอป ").append(Core.mayWatch(c) ? "มี" : "ไม่มี").append(" · VPN ").append(tunnel == Core.TAILSCALE_VPN ? "เปิด" : tunnel == Core.NO_VPN ? "ปิด" : tunnel == Core.OTHER_VPN ? "เป็นของแอปอื่น" : "ยังไม่รู้").append(" · เปิดตอนชาร์จ ").append(Core.whileCharging(c) ? "เปิด" : "ปิด").append(" · ").append(net(c)).append("\n");
        java.util.Set<String> open = Core.apps(c);
        s.append("รายการเปิด VPN ").append(open.size()).append(" แอป · รายการปิด VPN เสมอ ").append(Core.barred(c).size()).append(" แอป\n");
        Map<String, List<JSONObject>> g = groups(c);
        if (g.isEmpty()) s.append("\nยังไม่พบปัญหา\n");
        for (Map.Entry<String, List<JSONObject>> e : g.entrySet()) {
            List<JSONObject> l = e.getValue();
            s.append("\n## ").append(name(e.getKey())).append(" · ").append(l.size()).append(" ครั้ง").append(goesOn(l) ? " · ยังไม่หาย" : "").append("\n");
            if (pattern(l, hide) != null) s.append("รูปแบบ: ").append(pattern(l, hide).replace("\n", "; ")).append("\n");
            if (helped(l) != null) s.append("เคยกลับมาใช้ได้หลังจาก: ").append(helped(l)).append("\n");
            for (int i = l.size() - 1; i >= Math.max(0, l.size() - 8); i--) s.append("- ").append(line(l.get(i), hide).replace("\n", " | ")).append("\n");
        }
        s.append("\n## กิจกรรมล่าสุด\n");
        String[] lines = (hide ? Core.logWithoutNames(c, 40) : Core.log(c)).split("\n");
        for (int i = 0; i < lines.length && i < 41; i++) s.append(lines[i]).append("\n");
        return s.toString();
    }

    static String version(Context c, String pkg) {
        try { return c.getPackageManager().getPackageInfo(pkg, 0).versionName; } catch (Exception e) { return "?"; }
    }

    /** Only the kind of network, never its name. */
    @SuppressWarnings("deprecation")
    static String net(Context c) {
        ConnectivityManager m = c.getSystemService(ConnectivityManager.class);
        boolean mobile = false;
        if (m != null) for (Network n : m.getAllNetworks()) {
            NetworkCapabilities k = m.getNetworkCapabilities(n);
            if (k == null || k.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
            if (k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
            if (k.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) mobile = true;
        }
        return mobile ? "เน็ตมือถือ" : "ไม่มีเน็ต";
    }
}
