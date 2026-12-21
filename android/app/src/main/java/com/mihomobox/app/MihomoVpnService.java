package com.mihomobox.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import mobilebox.Mobilebox;

public class MihomoVpnService extends VpnService {
    public static final String ACTION_START = "com.mihomobox.app.START";
    public static final String ACTION_STOP = "com.mihomobox.app.STOP";
    private static final String CHANNEL_ID = "mihomobox_vpn";
    private static final int NOTIFY_ID = 1001;

    private boolean started = false;

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Mihomo Box", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Mihomo Box 运行中")
                .setContentText("流量正在通过 Mihomo 内核")
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            shutdown();
            return START_NOT_STICKY;
        }
        try {
            startForeground(NOTIFY_ID, buildNotification());
        } catch (Throwable t) {
            Log.e(MihomoBoxApp.TAG, "startForeground failed", t);
        }
        if (!started) {
            try {
                startTunnel();
                started = true;
            } catch (Throwable t) {
                Log.e(MihomoBoxApp.TAG, "startTunnel failed", t);
                shutdown();
                return START_NOT_STICKY;
            }
        }
        return START_STICKY;
    }

    private void startTunnel() throws Exception {
        Builder builder = new Builder();
        builder.addAddress("198.18.0.1", 30);
        builder.addRoute("0.0.0.0", 0);
        builder.addDnsServer("198.18.0.2");
        builder.setMtu(9000);
        builder.setBlocking(false);
        builder.setSession("Mihomo Box");
        builder.setMetered(false);
        try {
            builder.addDisallowedApplication(getPackageName());
        } catch (Exception e) {
            Log.w(MihomoBoxApp.TAG, "addDisallowedApplication failed", e);
        }
        ParcelFileDescriptor pfd = builder.establish();
        if (pfd == null) {
            throw new IllegalStateException("VPN establishment was rejected");
        }
        int fd = pfd.detachFd();
        Mobilebox.coreStart((long) fd);
    }

    private void shutdown() {
        started = false;
        try {
            Mobilebox.coreStop();
        } catch (Throwable ignored) {
        }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Throwable ignored) {
        }
        stopSelf();
    }

    @Override
    public void onRevoke() {
        shutdown();
    }

    @Override
    public void onDestroy() {
        started = false;
        try {
            Mobilebox.coreStop();
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }
}
