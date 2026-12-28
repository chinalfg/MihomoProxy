package com.mihomobox.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

import mobilebox.Mobilebox;

/**
 * Notification-only service for the flow monitor. No draggable floating
 * window: it runs in the foreground, periodically asks the Go backend
 * (POST /api/unicom/overlay/query) for the rendered text and shows it in
 * the notification shade (VPN notification second line when VPN is on).
 */
public class UnicomOverlayService extends Service {
    public static final String ACTION_START = "com.mihomobox.app.OVERLAY_START";
    public static final String ACTION_STOP = "com.mihomobox.app.OVERLAY_STOP";
    private static final String CHANNEL_ID = "mihomobox_overlay";
    private static final int NOTIFY_ID = 2001;
    private static final long REFRESH_MS = 15000L;

    private static volatile boolean running = false;
    private static volatile UnicomOverlayService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean firstRefresh = true;
    private final AtomicBoolean refreshing = new AtomicBoolean(false);
    private volatile int generation = 0; // 停/重启后旧刷新结果作废

    private final Runnable refreshTask = new Runnable() {
        @Override
        public void run() {
            refresh(firstRefresh);
            firstRefresh = false;
            handler.postDelayed(this, REFRESH_MS);
        }
    };

    public static boolean isRunning() {
        return running;
    }

    private static void log(String level, String msg) {
        Log.i(MihomoBoxApp.TAG, msg);
        try {
            Mobilebox.logLine(level, msg);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "流量通知", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
    }

    private volatile String lastText = "";

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher)
                .setShowWhen(false)
                .setContentIntent(pi)
                .setOngoing(true);
        String t = lastText;
        if (MihomoVpnService.isNotificationActive()) {
            // 流量内容已显示在 VPN 通知第二行，这里不再重复一份
            builder.setContentTitle("流量通知");
            builder.setContentText("点击回到 Mihomo Proxy");
        } else if (t != null && !t.trim().isEmpty()) {
            // VPN 没运行时才由本通知显示流量内容（折叠一行、展开多行）
            builder.setContentTitle(t.trim().replace("\n", " · "));
            builder.setStyle(new Notification.BigTextStyle().bigText(t.trim()));
        } else {
            builder.setContentTitle("流量通知");
            builder.setContentText("点击回到 Mihomo Proxy");
        }
        return builder.build();
    }

    /** VPN 通知出现/消失时调用：流量内容在两条通知间交接，始终只显示一份。 */
    public static void refreshNotification() {
        UnicomOverlayService svc = instance;
        if (svc == null || !running) return;
        try {
            NotificationManager nm = svc.getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(NOTIFY_ID, svc.buildNotification());
        } catch (Throwable ignored) { }
    }

    private void pushTextToNotifications(String text) {
        lastText = text == null ? "" : text;
        // VPN 通知第二行同步显示（替代「流量正在通过 Mihomo 内核」）；
        // 本通知只在 VPN 没运行时才显示同一份内容，避免重复
        MihomoVpnService.updateOverlayText(lastText);
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(NOTIFY_ID, buildNotification());
        } catch (Throwable ignored) { }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            shutdown();
            return START_NOT_STICKY;
        }
        // 先 startForeground 再查权限：sticky 重启时直接 stopSelf 不补
        // startForeground 会被系统杀/抛 ForegroundServiceDidNotStartInTime
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFY_ID, buildNotification(),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIFY_ID, buildNotification());
            }
        } catch (Throwable t) {
            Log.e(MihomoBoxApp.TAG, "startForeground failed", t);
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        firstRefresh = true;
        handler.removeCallbacks(refreshTask);
        handler.post(refreshTask);
        log("info", "流量通知已启动");
        return START_STICKY;
    }

    private void refresh(boolean force) {
        if (!refreshing.compareAndSet(false, true)) {
            return;
        }
        final int gen = generation;
        new Thread(() -> {
            try {
                long port = Mobilebox.port();
                JSONObject out = postQuery(port, force);
                if (out == null) {
                    return; // 查询失败保留通知里上一份内容，下轮重试
                }
                final String text = out.optString("text", "暂无数据");
                final boolean enabled = out.optBoolean("enabled", true);
                handler.post(() -> {
                    if (gen != generation || !running) return;
                    if (!enabled) {
                        shutdown();
                        return;
                    }
                });
            } catch (Throwable t) {
                Log.w(MihomoBoxApp.TAG, "overlay refresh failed: " + t.getMessage());
            } finally {
                refreshing.set(false);
            }
        }).start();
    }

    private JSONObject postQuery(long port, boolean force) throws Exception {
        String url = "http://127.0.0.1:" + port + "/api/unicom/overlay/query";
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(20000);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);
        String body = force ? "{\"force\":true}" : "{}";
        try {
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if (code >= 400) {
                return null;
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line);
                }
            }
            return new JSONObject(sb.toString());
        } finally {
            conn.disconnect();
        }
    }

    private void shutdown() {
        MihomoVpnService.updateOverlayText("");
        running = false;
        generation++;
        handler.removeCallbacks(refreshTask);
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Throwable ignored) {
        }
        stopSelf();
        log("info", "流量通知已停止");
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        running = false;
        generation++;
        handler.removeCallbacks(refreshTask);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
