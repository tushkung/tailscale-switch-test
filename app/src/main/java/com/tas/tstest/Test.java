package com.tas.tstest;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.PowerManager;
import android.os.SystemClock;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** One round: disconnect if connected, connect and time it, reach the address if one was given, put things back. */
final class Test {
    static final String TAILSCALE = "com.tailscale.ipn";
    static volatile boolean running;
    static volatile Runnable onChange;

    private Test() { }

    static SharedPreferences prefs(Context c) { return c.getApplicationContext().getSharedPreferences("test", Context.MODE_PRIVATE); }
    static String log(Context c) { return prefs(c).getString("log", ""); }

    static synchronized void say(Context c, String line) {
        String at = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        prefs(c).edit().putString("log", log(c) + at + "  " + line + "\n").commit();
        Runnable r = onChange;
        if (r != null) r.run();
    }

    static boolean installed(Context c) {
        try { c.getPackageManager().getPackageInfo(TAILSCALE, 0); return true; } catch (Exception e) { return false; }
    }

    /** Does this app, which does not go through the tunnel, see that a VPN is up? A bank app sees the same. */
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

    /** Milliseconds until the VPN is as wanted, or -1 if it is not within the time. */
    private static long until(Context c, boolean wanted, long most) {
        long from = SystemClock.elapsedRealtime();
        while (vpn(c) != wanted && SystemClock.elapsedRealtime() - from < most) SystemClock.sleep(50);
        return vpn(c) == wanted ? SystemClock.elapsedRealtime() - from : -1;
    }

    static void round(Context context, String how) {
        Context c = context.getApplicationContext();
        if (running) return;
        running = true;
        try {
            PowerManager p = c.getSystemService(PowerManager.class);
            boolean was = vpn(c);
            say(c, "== " + how + " | จอ" + (p != null && p.isInteractive() ? "เปิด" : "ปิด") + " | Tailscale " + (installed(c) ? "ติดตั้งแล้ว" : "ไม่พบ") + " | VPN ตอนเริ่ม: " + (was ? "เปิด" : "ปิด"));
            if (was) {
                ask(c, false);
                long t = until(c, false, 15000);
                say(c, t < 0 ? "สั่งปิด: VPN ไม่ปิดใน 15 วินาที" : "สั่งปิด: VPN ปิดใน " + t + " ms");
                if (t < 0) return;
                SystemClock.sleep(1500);
            }
            long from = SystemClock.elapsedRealtime();
            ask(c, true);
            long up = until(c, true, 20000);
            say(c, up < 0 ? "สั่งเปิด: VPN ไม่ขึ้นใน 20 วินาที (เครื่องอาจไม่ยอมให้แอปอื่นปลุก Tailscale)" : "สั่งเปิด: VPN ขึ้นใน " + up + " ms");
            String where = prefs(c).getString("where", "").trim();
            if (up >= 0 && where.contains(":")) {
                String host = where.substring(0, where.lastIndexOf(':'));
                int port = Integer.parseInt(where.substring(where.lastIndexOf(':') + 1).trim());
                String got = null, last = "";
                while (got == null && SystemClock.elapsedRealtime() - from < 30000) {
                    try (Socket s = new Socket()) {
                        s.connect(new InetSocketAddress(host, port), 1500);
                        got = "ต่อถึงปลายทางได้หลังสั่งเปิด " + (SystemClock.elapsedRealtime() - from) + " ms";
                    } catch (Exception e) {
                        last = e.getClass().getSimpleName();
                        SystemClock.sleep(200);
                    }
                }
                say(c, got != null ? got : "ต่อปลายทางไม่ได้ใน 30 วินาที (" + last + ") แอปนี้อยู่ในรายการ App split tunneling ของ Tailscale หรือยัง");
            }
            if (up >= 0 && !was) {
                SystemClock.sleep(1500);
                ask(c, false);
                long t = until(c, false, 15000);
                say(c, t < 0 ? "สั่งปิดคืน: VPN ไม่ปิดใน 15 วินาที" : "สั่งปิดคืน: VPN ปิดใน " + t + " ms");
            }
        } catch (RuntimeException e) {
            say(c, "ผิดพลาด: " + e);
        } finally {
            running = false;
            say(c, "จบรอบ | VPN ตอนนี้: " + (vpn(c) ? "เปิด" : "ปิด"));
        }
    }
}
