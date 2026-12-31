package app.tsswitch;

import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import java.io.File;
import java.io.FileOutputStream;
import java.util.HashSet;
import java.util.Set;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Every page opens, in each state, and is drawn so that it can be looked at. The apps here are made up. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "w412dp-h915dp-420dpi")
public class PagesTest {
    private Context c;

    @Before public void phone() {
        c = RuntimeEnvironment.getApplication();
        String[] names = { "Photos", "Drive", "Notes", "Bank A", "Bank B", "Bank C", "Bank D", "Bank E", "Bank F", "Bank G", "Bank H", "Camera", "Maps", "Music" };
        for (String n : names) app("demo." + n.toLowerCase().replace(" ", ""), n);
        app(Core.TAILSCALE, "Tailscale");
        Set<String> open = new HashSet<>(), close = new HashSet<>();
        for (String n : names) if (n.startsWith("Bank")) close.add("demo." + n.toLowerCase().replace(" ", "")); 
        open.add("demo.photos"); open.add("demo.drive"); open.add("demo.notes");
        Core.apps(c, open);
        Core.barred(c, close);
        shadowOf(c.getSystemService(AppOpsManager.class)).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.getPackageName(), AppOpsManager.MODE_ALLOWED);
        for (String s : new String[] { "เริ่มเฝ้าดู", "สั่งเปิด: " + Core.marked(c, "demo.photos") + " อยู่บนจอ", "VPN ขึ้นใน 409 ms", "สั่งปิด: ไม่ได้ใช้แอปที่เลือก (" + Core.marked(c, "gone.app") + ")", "VPN ปิดใน 212 ms" }) Core.say(c, s);
        set("on", true);
    }

    private void app(String pkg, String name) {
        ApplicationInfo a = new ApplicationInfo();
        a.packageName = pkg;
        a.nonLocalizedLabel = name;
        a.flags = ApplicationInfo.FLAG_INSTALLED;
        PackageInfo p = new PackageInfo();
        p.packageName = pkg;
        p.applicationInfo = a;
        shadowOf(c.getPackageManager()).installPackage(p);
        int color = 0xFF000000 | (pkg.hashCode() * 31 & 0xFFFFFF);
        shadowOf(c.getPackageManager()).setApplicationIcon(pkg, new android.graphics.drawable.ColorDrawable(color));
        ResolveInfo r = new ResolveInfo();
        r.activityInfo = new ActivityInfo();
        r.activityInfo.packageName = pkg;
        r.activityInfo.name = pkg + ".Main";
        r.activityInfo.applicationInfo = a;
        r.nonLocalizedLabel = name;
        shadowOf(c.getPackageManager()).addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), r);
    }

    private void set(String key, boolean v) { Core.prefs(c).edit().putBoolean(key, v).commit(); }

    @Test public void first() throws Exception {
        draw(MainActivity.class, null, "1-main-light");
        Core.prefs(c).edit().putInt("theme", 2).commit();
        draw(MainActivity.class, null, "1-main-dark");
    }
    @Test public void pausedPage() throws Exception {
        Core.prefs(c).edit().putLong("pause", System.currentTimeMillis() + 1800000).commit();
        draw(MainActivity.class, null, "2-paused");
    }
    @Test public void stuckPage() throws Exception { set("stuck", true); draw(MainActivity.class, null, "3-stuck"); }
    @Test public void waiting() throws Exception { Core.prefs(c).edit().putInt("due", Rule.CONNECT).commit(); draw(MainActivity.class, null, "4-waiting"); }
    @Test public void switchedOff() throws Exception { set("on", false); draw(MainActivity.class, null, "5-off"); }
    @Test public void banks() throws Exception { draw(AppsActivity.class, new Intent().putExtra("barred", true), "6-banks"); }
    @Test public void history() throws Exception { draw(LogActivity.class, null, "7-log"); }
    @Test public void settings() throws Exception {
        draw(SettingsActivity.class, null, "8-settings");
        Core.prefs(c).edit().putInt("theme", 2).commit();
        draw(SettingsActivity.class, null, "8-settings-dark");
    }

    @Test public void problems() throws Exception {
        long now = System.currentTimeMillis(), hour = 3600000L;
        for (int i = 4; i > 0; i--) {
            Core.prefs(c).edit().putLong("lastUp", now - i * 26 * hour - hour / 2).commit();
            Trouble.past(c, Trouble.HELD, null, "ตั้งเวลาไว้ไม่ถึง 1 วินาที แต่ได้ทำงานอีกทีหลัง 2 นาที", Trouble.SURE, false, now - i * 26 * hour);
        }
        long began = Trouble.begin(c, Trouble.NO_ANSWER, "demo.photos", "สั่งเปิดแล้ว รอ 20 วินาที VPN ไม่ขึ้น", Trouble.UNKNOWN, false);
        Trouble.begin(c, Trouble.NO_ANSWER, "demo.photos", "again", Trouble.UNKNOWN, false);
        Assert.assertEquals("one thing that goes on is one incident", 1, Trouble.unsolved(c));
        Trouble.end(c, Trouble.NO_ANSWER, began - 1, "", Trouble.LIKELY);
        Assert.assertEquals("another incident's end does not end this one", 1, Trouble.unsolved(c));
        Trouble.end(c, Trouble.NO_ANSWER, began, "", Trouble.ASK);
        Assert.assertNull("not known before it is answered", Trouble.helped(Trouble.groups(c).get(Trouble.NO_ANSWER)));
        draw(TroubleActivity.class, null, "9-problems-ask");
        long which = Trouble.asked(Trouble.groups(c).get(Trouble.NO_ANSWER)).optLong("start");
        Trouble.answered(c, Trouble.NO_ANSWER, which + 1, Trouble.FIXES[0]);
        Assert.assertNull("an answer about another time changes nothing", Trouble.helped(Trouble.groups(c).get(Trouble.NO_ANSWER)));
        Trouble.answered(c, Trouble.NO_ANSWER, which, Trouble.FIXES[1]);
        Assert.assertEquals(Trouble.FIXES[1] + " (1 ครั้ง)", Trouble.helped(Trouble.groups(c).get(Trouble.NO_ANSWER)));
        Trouble.begin(c, Trouble.NO_ANSWER, "demo.drive", "สั่งเปิดแล้ว รอ 20 วินาที VPN ไม่ขึ้น", Trouble.UNKNOWN, false);
        Assert.assertTrue(Trouble.pattern(Trouble.groups(c).get(Trouble.HELD)).contains("4 จาก 4"));
        Assert.assertNull("two are no pattern", Trouble.pattern(Trouble.groups(c).get(Trouble.NO_ANSWER)));
        Core.prefs(c).edit().putString("log", Core.prefs(c).getString("log", "") + "30/12 10:00:00  สั่งเปิด: Old Secret อยู่บนจอ\n").commit();
        shadowOf(c.getPackageManager()).removePackage("demo.photos"); // since uninstalled
        String report = Trouble.report(c, true);
        Assert.assertFalse("also not one that is gone, or from an old line", report.contains("gone.app") || report.contains("demo.") || report.contains("Old Secret"));
        Assert.assertTrue(Core.log(c).contains("สั่งเปิด: Photos อยู่บนจอ") && !Core.log(c).matches("(?s).*[\\uE000-\\uE002].*"));
        Assert.assertFalse("no app is named", report.contains("Photos") || report.contains("Drive"));
        Assert.assertTrue(report.contains("[แอปที่เปิด VPN]") && Trouble.report(c, false).contains("Photos"));
        draw(ReportActivity.class, null, "9-report");
        Assert.assertTrue(report.contains("Tailscale ไม่ตอบ · 2 ครั้ง · ยังไม่หาย") && report.contains("## กิจกรรมล่าสุด"));
        Core.prefs(c).edit().putInt("theme", 2).commit();
        draw(TroubleActivity.class, null, "9-problems-dark");
        draw(MainActivity.class, null, "9-main-dark");
        Trouble.past(c, Trouble.STOPPED, null, "old", Trouble.LIKELY, false, now - 91 * 24 * hour);
        Assert.assertNull("gone after 90 days", Trouble.groups(c).get(Trouble.STOPPED));
    }
    @Test public void noProblems() throws Exception { draw(TroubleActivity.class, null, "9-problems-none"); }

    @Test public void anAppIsInOneListOnly() throws Exception {
        AppsActivity a = Robolectric.buildActivity(AppsActivity.class, new Intent().putExtra("barred", true)).setup().get();
        settle();
        View all = layout(a);
        View row = byDescription(all, "Drive");
        Assert.assertNotNull(row);
        row.performClick();
        Assert.assertTrue("nothing moves before it is agreed", Core.apps(c).contains("demo.drive"));
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
        settle();
        Assert.assertTrue(Core.barred(c).contains("demo.drive"));
        Assert.assertFalse(Core.apps(c).contains("demo.drive"));
    }

    private static void settle() throws Exception { for (int i = 0; i < 10; i++) { Thread.sleep(50); shadowOf(Looper.getMainLooper()).idle(); } }

    private static View byDescription(View v, String words) {
        if (words.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) {
            View f = byDescription(((android.view.ViewGroup) v).getChildAt(i), words);
            if (f != null) return f;
        }
        return null;
    }

    private static View layout(Activity a) {
        View page = ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        boolean scrolls = page instanceof android.widget.ScrollView;
        View v = scrolls ? ((android.widget.ScrollView) page).getChildAt(0) : page;
        v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), scrolls ? View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED) : View.MeasureSpec.makeMeasureSpec(2376, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, 1080, v.getMeasuredHeight());
        return v;
    }

    private <T extends Activity> void draw(Class<T> type, Intent with, String name) throws Exception {
        T a = Robolectric.buildActivity(type, with).setup().get();
        settle();
        View v = layout(a);
        Bitmap b = Bitmap.createBitmap(1080, v.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        canvas.drawColor(new Look(a).page);
        v.draw(canvas);
        File dir = new File("build/frames");
        dir.mkdirs();
        try (FileOutputStream f = new FileOutputStream(new File(dir, name + ".jpg"))) {
            Bitmap.createScaledBitmap(b, 540, b.getHeight() / 2, true).compress(Bitmap.CompressFormat.JPEG, 88, f);
        }
    }
}
