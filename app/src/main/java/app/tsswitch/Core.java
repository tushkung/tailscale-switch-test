package app.tsswitch;

import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Process;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** What is kept on the phone (the switch, the chosen apps, the last lines of what happened) and the two commands. */
final class Core {
    static final String TAILSCALE = "com.tailscale.ipn";
    private static final int LINES = 300;
    static volatile Runnable onChange;

    private Core() { }

    static SharedPreferences prefs(Context c) { return c.getApplicationContext().getSharedPreferences("switch", Context.MODE_PRIVATE); }
    static boolean on(Context c) { return prefs(c).getBoolean("on", false); }
    static boolean whileCharging(Context c) { return prefs(c).getBoolean("charging", true); }
    /** 0 as the phone, 1 light, 2 dark. */
    static int theme(Context c) { return prefs(c).getInt("theme", 0); }
    static boolean notifies(Context c) { return prefs(c).getBoolean("notify", true); }
    static boolean buzzes(Context c) { return prefs(c).getBoolean("buzz", true); }
    /** Until when, by the clock on the wall, nothing is opened or closed (but for the apps that refuse a VPN). */
    static long pausedUntil(Context c) { return prefs(c).getLong("pause", 0); }

    /** Every app with an icon on the home screen but this one and Tailscale, by name: { package, name }. */
    static List<String[]> launchable(Context c) {
        PackageManager pm = c.getPackageManager();
        List<String[]> rows = new ArrayList<>();
        Set<String> had = new HashSet<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(c.getPackageName()) || pkg.equals(TAILSCALE) || !had.add(pkg)) continue;
            rows.add(new String[] { pkg, String.valueOf(r.loadLabel(pm)).trim() });
        }
        rows.sort((a, b) -> a[1].compareToIgnoreCase(b[1]));
        return rows;
    }

    static void firstLists(Context c) {
        Set<String> open = new HashSet<>(), close = new HashSet<>();
        for (String[] r : launchable(c)) {
            String name = r[1].toLowerCase(Locale.ROOT);
            if (r[0].startsWith("com.synology.") && (name.contains("photos") || name.contains("drive"))) open.add(r[0]);
            if (BANKS.contains(name)) close.add(r[0]);
        }
        if (!chosenOnce(c)) apps(c, open);
        if (!barredOnce(c)) barred(c, close);
    }

    static boolean chosenOnce(Context c) { return prefs(c).contains("apps"); }
    static Set<String> apps(Context c) { return new HashSet<>(prefs(c).getStringSet("apps", new HashSet<>())); }
    static void apps(Context c, Set<String> apps) { prefs(c).edit().putStringSet("apps", new HashSet<>(apps)).apply(); }
    static boolean barredOnce(Context c) { return prefs(c).contains("barred"); }
    static Set<String> barred(Context c) { return new HashSet<>(prefs(c).getStringSet("barred", new HashSet<>())); }
    static void barred(Context c, Set<String> apps) { prefs(c).edit().putStringSet("barred", new HashSet<>(apps)).apply(); }
    /** The names, as on the owner's home screen, of the apps first chosen for that list. */
    static final Set<String> BANKS = Set.of("scb easy", "uob tmrw th", "bangkok bank", "krungsri", "kkp better", "cimb thai", "next", "k plus", "baac mobile");
    static boolean ours(Context c) { return prefs(c).getBoolean("ours", false); }
    /** Tailscale did not answer the last time it was asked. */
    static boolean stuck(Context c) { return prefs(c).getBoolean("stuck", false); }
    /** The command that was sent and not answered yet. */
    static int due(Context c) { return prefs(c).getInt("due", Rule.NONE); }
    static void keep(Context c, boolean ours, boolean stuck, int due) {
        prefs(c).edit().putBoolean("ours", ours).putBoolean("stuck", stuck).putInt("due", due).commit();
    }
    static String log(Context c) { return raw(c).replaceAll(APP + ".|[" + APP_END + CLEAN + "]", ""); }
    private static String raw(Context c) { return prefs(c).getString("log", ""); }

    // In what is kept, the name of an app stands between marks, with the list it was in, so that it can be left out later
    // whatever has happened to the app since. Lines from before there were marks do not end in CLEAN.
    private static final String APP = "\uE000", APP_END = "\uE001", CLEAN = "\uE002";
    static final String[] LISTS = { "[แอปอื่น]", "[แอปที่เปิด VPN]", "[แอปที่ปิด VPN]" };
    static int list(Context c, String pkg) { return barred(c).contains(pkg) ? 2 : apps(c).contains(pkg) ? 1 : 0; }

    /** The name of an app, for a line of the log. */
    static String marked(Context c, String pkg) { return pkg == null ? name(c, null) : APP + list(c, pkg) + name(c, pkg).replace('\n', ' ') + APP_END; }

    /** The newest lines with no app named. Older lines that cannot be told apart are left out. */
    static String logWithoutNames(Context c, int most) {
        StringBuilder s = new StringBuilder();
        int left = 0, n = 0;
        for (String l : raw(c).split("\n")) {
            if (l.isEmpty() || n++ >= most) continue;
            if (!l.endsWith(CLEAN)) { left++; continue; }
            for (int i = 0; i < LISTS.length; i++) l = l.replaceAll(APP + i + "[^" + APP_END + "]*" + APP_END, java.util.regex.Matcher.quoteReplacement(LISTS[i]));
            s.append(l.replace(CLEAN, "")).append('\n');
        }
        if (left > 0) s.append("(ไม่แสดง ").append(left).append(" บรรทัดจากรุ่นเก่า เพราะอาจมีชื่อแอป)\n");
        return s.toString();
    }

    static synchronized void say(Context c, String line) {
        String at = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(new Date());
        String[] old = raw(c).split("\n");
        StringBuilder all = new StringBuilder(at).append("  ").append(line).append(CLEAN).append('\n');
        for (int i = 0; i < old.length && i < LINES - 1; i++) if (!old[i].isEmpty()) all.append(old[i]).append('\n');
        prefs(c).edit().putString("log", all.toString()).commit();
        Runnable r = onChange;
        if (r != null) r.run();
    }

    static boolean installed(Context c) {
        try { c.getPackageManager().getPackageInfo(TAILSCALE, 0); return true; } catch (Exception e) { return false; }
    }

    /** May this app see which app is in front? */
    static boolean mayWatch(Context c) {
        AppOpsManager ops = c.getSystemService(AppOpsManager.class);
        return ops != null && ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    static final int NO_VPN = 0, TAILSCALE_VPN = 1, OTHER_VPN = 2, UNKNOWN_VPN = 3;

    static boolean vpn(Context c) { return tunnel(c) == TAILSCALE_VPN; }

    /** Whose VPN is up? Tailscale's is the one with an address of 100.64.0.0/10. One without an address yet is not known. */
    @SuppressWarnings("deprecation")
    static int tunnel(Context c) {
        ConnectivityManager m = c.getSystemService(ConnectivityManager.class);
        if (m == null) return UNKNOWN_VPN;
        int found = NO_VPN;
        for (Network n : m.getAllNetworks()) {
            NetworkCapabilities caps = m.getNetworkCapabilities(n);
            if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
            LinkProperties link = m.getLinkProperties(n);
            if (link == null || link.getLinkAddresses().isEmpty()) { if (found == NO_VPN) found = UNKNOWN_VPN; continue; }
            for (LinkAddress a : link.getLinkAddresses()) {
                byte[] b = a.getAddress().getAddress();
                if (b.length == 4 && (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64) return TAILSCALE_VPN;
            }
            found = OTHER_VPN;
        }
        return found;
    }

    static void ask(Context c, boolean connect) {
        c.sendBroadcast(new Intent(TAILSCALE + (connect ? ".CONNECT_VPN" : ".DISCONNECT_VPN")).setClassName(TAILSCALE, TAILSCALE + ".IPNReceiver"));
    }

    static String name(Context c, String pkg) {
        if (pkg == null) return "ยังไม่รู้";
        try { return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0)).toString(); } catch (Exception e) { return pkg; }
    }

    static void start(Context c) { c.startForegroundService(new Intent(c, WatchService.class)); }
}
