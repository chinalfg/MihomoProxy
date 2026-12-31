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
 * Flow-monitor notification service. No floating window: the only
 * display is the single 「流量通知」notification (shared channel+ID
 * with the VPN service's foreground notification, so the shade never
 * shows a separate 「Mihomo Proxy 运行中」entry).
 * Update logic: this service refreshes the notification text once
 * per minute, aligned just after the minute boundary (the template's
 * t2 clock only changes per minute, carrier data re-queries are
 * minute-granular too), via POST /api/unicom/overlay/query; the Go
 * backend re-queries carrier data only when the configured interval
 * (minutes, default 5) has elapsed, on restart, or 60 seconds after
 * a failure. Unchanged text does not re-post the notification.
 * Saving settings still applies immediately via ACTION_REFRESH.
 */
public class UnicomOverlayService extends Service {
    public static final String ACTION_START = "com.mihomobox.app.OVERLAY_START";
    public static final String ACTION_STOP = "com.mihomobox.app.OVERLAY_STOP";
    public static final String ACTION_REFRESH = "com.mihomobox.app.OVERLAY_REFRESH";
    private static final String CHANNEL_ID = "mihomobox_overlay";
    private static final int NOTIFY_ID = 2001;

    private static volatile boolean running = false;
    private static volatile UnicomOverlayService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean refreshing = new AtomicBoolean(false);
    private volatile int generation = 0; // 停/重启后旧刷新结果作废

    private final Runnable pollTask = () -> {
        if (!running) return;
        refresh();
        // 对齐到下一分钟边界后 1 秒：t2（HH:mm）刚翻页就刷，
        // 每分钟只唤醒一次（旧版 15 秒一次，文本没变也重发通知）。
        long now = System.currentTimeMillis();
        long delay = 60_000L - (now % 60_000L) + 1_000L;
        handler.postDelayed(this.pollTask, delay);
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
        Intent open = new Intent(this, com.mihomobox.app.nativeui.NativeActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        // 点击通知直达流量监控页（NativeActivity 读 open_page / onNewIntent 深链）
        open.putExtra("open_page", "traffic");
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher)
                .setShowWhen(false)
                .setContentIntent(pi)
                .setOngoing(true);
        // 与 VPN 前台服务共用同一条通知：标题恒为「流量通知」，
        // 正文是流量内容横排一行（模板换行变间隔符，折叠/展开都一样），
        // 没数据时回退提示。
        builder.setContentTitle("流量通知");
        String t = lastText;
        if (t != null && !t.trim().isEmpty()) {
            String line = t.trim().replaceAll("(\\s*\\r?\\n\\s*)+", " · ");
            builder.setContentText(line);
            builder.setStyle(new Notification.BigTextStyle().bigText(line));
        } else {
            builder.setContentText("点击查看流量监控");
        }
        // VPN 运行时把「停止」按钮带在这条唯一的通知上（设置可关）
        if (MihomoVpnService.isNotificationActive()
                && AppGeneralStore.get(this, AppGeneralStore.KEY_NOTIF_STOP)) {
            Intent stop = new Intent(this, MihomoVpnService.class);
            stop.setAction(MihomoVpnService.ACTION_STOP);
            PendingIntent stopPi = PendingIntent.getForegroundService(this, 1, stop,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_media_pause, "停止", stopPi).build());
        }
        return builder.build();
    }

    /** VPN 启停时调用：刷新共用通知（停止按钮随 VPN 状态出现/消失）。 */
    public static void refreshNotification() {
        UnicomOverlayService svc = instance;
        if (svc == null || !running) return;
        try {
            NotificationManager nm = svc.getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(NOTIFY_ID, svc.buildNotification());
        } catch (Throwable ignored) { }
    }

    private volatile boolean textPushed = false;

    private void pushTextToNotifications(String text) {
        String next = text == null ? "" : text;
        // 文本没变不重发通知（停止按钮随 VPN 启停走 refreshNotification，不受影响）
        if (textPushed && next.equals(lastText)) return;
        textPushed = true;
        lastText = next;
        // 同一条共用通知：VPN 在时由它刷新（带停止按钮），不在时自己刷新
        MihomoVpnService.updateOverlayText(lastText);
        if (!MihomoVpnService.isNotificationActive()) {
            try {
                NotificationManager nm = getSystemService(NotificationManager.class);
                if (nm != null) nm.notify(NOTIFY_ID, buildNotification());
            } catch (Throwable ignored) { }
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            shutdown();
            return START_NOT_STICKY;
        }
        if (ACTION_REFRESH.equals(action)) {
            // 设置保存后立即套用新模板；是否重查运营商由后端
            // 按查询间隔决定。
            if (!running) {
                stopSelf();
                return START_NOT_STICKY;
            }
            refresh();
            return START_STICKY;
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
        handler.removeCallbacks(pollTask);
        handler.post(pollTask); // 启动立即刷新一轮，之后每分钟对齐边界刷
        log("info", "流量通知已启动");
        return START_STICKY;
    }

    /** 刷新一轮：后端决定是否重查运营商，这里只渲染返回文本。 */
    private void refresh() {
        if (!refreshing.compareAndSet(false, true)) {
            return;
        }
        final int gen = generation;
        new Thread(() -> {
            JSONObject out = null;
            try {
                long port = Mobilebox.port();
                out = postQuery(port);
            } catch (Throwable t) {
                Log.w(MihomoBoxApp.TAG, "overlay refresh failed: " + t.getMessage());
            }
            final JSONObject payload = out;
            handler.post(() -> {
                refreshing.set(false);
                if (gen != generation || !running) return;
                if (payload != null) {
                    if (!payload.optBoolean("enabled", true)) {
                        shutdown();
                        return;
                    }
                    pushTextToNotifications(payload.optString("text", "暂无数据"));
                }
            });
        }).start();
    }

    private JSONObject postQuery(long port) throws Exception {
        String url = "http://127.0.0.1:" + port + "/api/unicom/overlay/query";
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(20000);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);
        String body = "{}";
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
        running = false;
        generation++;
        handler.removeCallbacks(pollTask);
        // VPN 还在时别把共用通知删掉：DETACH 后交回 VPN 续挂
        // （正文清掉流量、回退「点击回到 Mihomo Proxy」）；
        // VPN 不在时才 REMOVE，通知随本服务一起消失。
        boolean vpnActive = MihomoVpnService.isNotificationActive();
        try {
            stopForeground(vpnActive
                    ? STOP_FOREGROUND_DETACH : STOP_FOREGROUND_REMOVE);
        } catch (Throwable ignored) {
        }
        MihomoVpnService.updateOverlayText("");
        MihomoVpnService.refreshNotification();
        stopSelf();
        log("info", "流量通知已停止");
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        running = false;
        generation++;
        handler.removeCallbacks(pollTask);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
