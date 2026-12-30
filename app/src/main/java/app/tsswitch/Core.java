package app.tsswitch;

import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Process;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** What is kept on the phone (the switch, the chosen apps, the last lines of what happened) and the two commands. */
final class Core {
    static final String TAILSCALE = "com.tailscale.ipn";
    private static final int LINES = 60;
    static volatile Runnable onChange;

    private Core() { }

    static SharedPreferences prefs(Context c) { return c.getApplicationContext().getSharedPreferences("switch", Context.MODE_PRIVATE); }
    static boolean on(Context c) { return prefs(c).getBoolean("on", false); }
    static boolean whileCharging(Context c) { return prefs(c).getBoolean("charging", true); }
    static boolean chosenOnce(Context c) { return prefs(c).contains("apps"); }
    static Set<String> apps(Context c) { return new HashSet<>(prefs(c).getStringSet("apps", new HashSet<>())); }
    static void apps(Context c, Set<String> apps) { prefs(c).edit().putStringSet("apps", new HashSet<>(apps)).apply(); }
    static boolean ours(Context c) { return prefs(c).getBoolean("ours", false); }
    /** Tailscale did not answer the last time it was asked. */
    static boolean stuck(Context c) { return prefs(c).getBoolean("stuck", false); }
    static void keep(Context c, boolean ours, boolean stuck) { prefs(c).edit().putBoolean("ours", ours).putBoolean("stuck", stuck).commit(); }
    static String log(Context c) { return prefs(c).getString("log", ""); }

    static synchronized void say(Context c, String line) {
        String at = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(new Date());
        String[] old = log(c).split("\n");
        StringBuilder all = new StringBuilder(at).append("  ").append(line).append('\n');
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

    /** Is a VPN up? This app is not sent through the tunnel, so it sees what any other app on the phone sees. */
    @SuppressWarnings("deprecation")
    static boolean vpn(Context c) {
        ConnectivityManager m = c.getSystemService(ConnectivityManager.class);
        if (m == null) return false;
        for (Network n : m.getAllNetworks()) {
            NetworkCapabilities caps = m.getNetworkCapabilities(n);
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
        }
        return false;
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
