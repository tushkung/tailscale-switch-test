package com.tas.tstest;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.os.SystemClock;

/** The round while the app is not on the screen, the way a key press reaches SKey: from a service, not from a page. */
public class TestService extends Service {
    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager m = getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("test", "TS Test", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "test").setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("TS Test กำลังทดสอบ").build();
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
        int wait = intent == null ? 15 : intent.getIntExtra("wait", 15);
        new Thread(() -> {
            SystemClock.sleep(wait * 1000L);
            Test.round(this, "เบื้องหลัง (รอ " + wait + " วินาที)");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }).start();
        return START_NOT_STICKY;
    }

    @Override public void onTimeout(int startId) { stopSelf(); }
}
