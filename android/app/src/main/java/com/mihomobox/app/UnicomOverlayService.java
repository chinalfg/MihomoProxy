package com.mihomobox.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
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
 * Update logic follows lidapao1/2TS-Flow-Monitor: this service owns a
 * polling loop (seconds interval, presets 5/15/30/60 + custom, default
 * 30, effective minimum 5); each tick queries only the selected carrier
 * via the Go backend (POST /api/unicom/overlay/query, force=true) and
 * renders the result. Screen-off slowdown (max(interval*4,120)s),
 * optional screen-off pause, offline pause, unlock/network-back
 * debounced refresh (8s), and auth-expired backoff (>=2 consecutive
 * login failures wait at least 300s) all match 2TS. Settings come back
 * in every payload; an interval change restarts the wait, not an
 * immediate query.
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
    // ---- 2TS 轮询状态（主线程访问，设置随 payload 更新）----
    private int intervalSec = 30;
    private boolean screenOffSlowPoll = true;
    private boolean energySavingHideScreenOff = false;
    private boolean networkAutoPause = true;
    private int consecutiveAuthExpired = 0;
    private boolean pendingQuery = false; // 查询在途时合并触发（conflated）
    private long lastTriggerRefreshMs = 0L;
    private BroadcastReceiver screenReceiver;
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback networkCallback;
    private volatile int generation = 0; // 停/重启后旧刷新结果作废

    private final Runnable pollTask = this::doPoll;

    private boolean isInteractive() {
        try {
            PowerManager pm = getSystemService(PowerManager.class);
            return pm == null || pm.isInteractive();
        } catch (Throwable t) {
            return true;
        }
    }

    /** 2TS computeEffectivePollIntervalSec + 登录失效退避。 */
    private long effectiveWaitMs() {
        int sec = Math.max(5, intervalSec);
        if (!isInteractive() && screenOffSlowPoll) {
            sec = Math.max(sec * 4, 120);
        }
        if (consecutiveAuthExpired >= 2) {
            sec = Math.max(sec, 300);
        }
        return sec * 1000L;
    }

    private void scheduleNextPoll() {
        handler.removeCallbacks(pollTask);
        if (running) {
            handler.postDelayed(pollTask, effectiveWaitMs());
        }
    }

    private boolean hasNetwork() {
        try {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            return cm != null && cm.getActiveNetwork() != null;
        } catch (Throwable t) {
            return true;
        }
    }

    /** 一轮轮询：息屏暂停/无网暂停只排下一轮，不查运营商。 */
    private void doPoll() {
        if (!running) return;
        if (energySavingHideScreenOff && !isInteractive()) {
            scheduleNextPoll();
            return;
        }
        if (networkAutoPause && !hasNetwork()) {
            scheduleNextPoll();
            return;
        }
        refresh(true, true);
    }

    /** 立即查一轮；在途时合并成一轮补查（2TS refreshChannel）。 */
    private void requestQueryNow() {
        if (!running) return;
        if (refreshing.get()) {
            pendingQuery = true;
            return;
        }
        handler.removeCallbacks(pollTask);
        doPoll();
    }

    /** 解锁/网络恢复触发，8 秒防抖（2TS triggerDebouncedRefresh）。 */
    private void triggerDebouncedRefresh() {
        long now = System.currentTimeMillis();
        if (now - lastTriggerRefreshMs >= 8000L) {
            lastTriggerRefreshMs = now;
            requestQueryNow();
        }
    }

    private void registerSystemRefreshTriggers() {
        if (screenReceiver != null) return;
        try {
            BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    String action = intent == null ? null : intent.getAction();
                    if (Intent.ACTION_USER_PRESENT.equals(action)) {
                        triggerDebouncedRefresh();
                    } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                        if (energySavingHideScreenOff) {
                            triggerDebouncedRefresh();
                        }
                    }
                }
            };
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_USER_PRESENT);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(receiver, filter);
            }
            screenReceiver = receiver;
        } catch (Throwable ignored) {
        }
        try {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            if (cm != null) {
                ConnectivityManager.NetworkCallback cb =
                        new ConnectivityManager.NetworkCallback() {
                            @Override
                            public void onAvailable(Network network) {
                                handler.post(() -> triggerDebouncedRefresh());
                            }
                        };
                try {
                    NetworkRequest req = new NetworkRequest.Builder()
                            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                            .build();
                    cm.registerNetworkCallback(req, cb);
                } catch (Throwable t) {
                    cm.registerDefaultNetworkCallback(cb);
                }
                connectivityManager = cm;
                networkCallback = cb;
            }
        } catch (Throwable ignored) {
        }
    }

    private void unregisterSystemRefreshTriggers() {
        if (screenReceiver != null) {
            try {
                unregisterReceiver(screenReceiver);
            } catch (Throwable ignored) {
            }
            screenReceiver = null;
        }
        if (connectivityManager != null && networkCallback != null) {
            try {
                connectivityManager.unregisterNetworkCallback(networkCallback);
            } catch (Throwable ignored) {
            }
        }
        connectivityManager = null;
        networkCallback = null;
    }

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

    private void pushTextToNotifications(String text) {
        lastText = text == null ? "" : text;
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
            // 设置保存后立即套用新模板与轮询设置；
            // 不查运营商（force=false），只重读后端配置渲染。
            // 间隔变了照 2TS 重启等待（不立即查）。
            if (!running) {
                stopSelf();
                return START_NOT_STICKY;
            }
            refresh(false, false);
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
        pendingQuery = false;
        consecutiveAuthExpired = 0;
        lastTriggerRefreshMs = System.currentTimeMillis();
        registerSystemRefreshTriggers();
        handler.removeCallbacks(pollTask);
        handler.post(pollTask); // 2TS：启动立即查一轮
        log("info", "流量通知已启动");
        return START_STICKY;
    }

    /**
     * force=true 查运营商（轮询一轮），force=false 只重渲染。
     * fromPoll 的一轮结束后排下一轮（间隔从本轮结束起算，照 2TS
     * 循环：等待 -> 查询 -> 再等待）；在途合并触发则立即补查一轮。
     */
    private void refresh(boolean force, boolean fromPoll) {
        if (!refreshing.compareAndSet(false, true)) {
            if (fromPoll) pendingQuery = true;
            return;
        }
        final int gen = generation;
        new Thread(() -> {
            PowerManager.WakeLock wakeLock = null;
            if (force) {
                try {
                    PowerManager pm = getSystemService(PowerManager.class);
                    if (pm != null) {
                        wakeLock = pm.newWakeLock(
                                PowerManager.PARTIAL_WAKE_LOCK, "MihomoProxy::PollingWakeLock");
                        wakeLock.setReferenceCounted(false);
                        wakeLock.acquire(38000L); // 2TS 同款 38 秒
                    }
                } catch (Throwable ignored) {
                    wakeLock = null;
                }
            }
            JSONObject out = null;
            try {
                long port = Mobilebox.port();
                out = postQuery(port, force);
            } catch (Throwable t) {
                Log.w(MihomoBoxApp.TAG, "overlay refresh failed: " + t.getMessage());
            } finally {
                if (wakeLock != null) {
                    try {
                        if (wakeLock.isHeld()) wakeLock.release();
                    } catch (Throwable ignored) {
                    }
                }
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
                    int prevInterval = intervalSec;
                    intervalSec = Math.max(5, payload.optInt("interval_sec", intervalSec));
                    screenOffSlowPoll = payload.optBoolean(
                            "screen_off_slow_poll", screenOffSlowPoll);
                    energySavingHideScreenOff = payload.optBoolean(
                            "energy_saving_hide_screen_off", energySavingHideScreenOff);
                    networkAutoPause = payload.optBoolean(
                            "network_auto_pause", networkAutoPause);
                    consecutiveAuthExpired = payload.optInt(
                            "consecutive_auth_expired", 0);
                    pushTextToNotifications(payload.optString("text", "暂无数据"));
                    if (!fromPoll && intervalSec != prevInterval) {
                        scheduleNextPoll(); // 间隔变更重启等待（2TS）
                        return;
                    }
                }
                if (fromPoll) {
                    if (pendingQuery) {
                        pendingQuery = false;
                        doPoll();
                    } else {
                        scheduleNextPoll();
                    }
                }
            });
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
        running = false;
        generation++;
        pendingQuery = false;
        handler.removeCallbacks(pollTask);
        unregisterSystemRefreshTriggers();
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
        pendingQuery = false;
        handler.removeCallbacks(pollTask);
        unregisterSystemRefreshTriggers();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
