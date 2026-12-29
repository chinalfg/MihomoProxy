package com.mihomobox.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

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
 * Flow-monitor display service: notification + draggable floating window.
 * Update logic follows lidapao1/2TS-Flow-Monitor: this service owns a
 * polling loop (seconds interval, presets 5/15/30/60 + custom, default
 * 30, effective minimum 5); each tick queries only the selected carrier
 * via the Go backend (POST /api/unicom/overlay/query, force=true) and
 * renders the result. Screen-off slowdown (max(interval*4,120)s),
 * optional screen-off pause+hide, offline pause, unlock/network-back
 * debounced refresh (8s), and auth-expired backoff (>=2 consecutive
 * login failures wait at least 300s) all match 2TS. Settings come back
 * in every payload; an interval change restarts the wait, not an
 * immediate query. It shows the text in the notification shade. It shares channel+ID with the VPN service's
 * foreground notification, so the shade only ever shows this one
 * 「流量通知」entry — no separate 「Mihomo Proxy 运行中」.
 *
 * When the payload says floating_enabled and the overlay permission is
 * granted, the same refresh also shows/updates a WindowManager floating
 * window with the backend-rendered collapsed/expanded/capsule template
 * text (tap toggles collapsed/expanded, double-tap switches to the
 * capsule, drag moves it and snaps to the nearest edge). The notification
 * behavior is unchanged either way; an old backend without the new fields
 * simply never shows the floating window.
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

    // ---- 悬浮窗状态（只在主线程访问）----
    private static final String PREFS_OVERLAY = "overlay_window";
    private static final int STATE_COLLAPSED = 0;
    private static final int STATE_EXPANDED = 1;
    private static final int STATE_CAPSULE = 2;
    private static final long DOUBLE_TAP_MS = 280L;

    private WindowManager windowManager;
    private TextView floatingView;
    private WindowManager.LayoutParams floatingParams;
    private boolean floatingShowing = false;
    private boolean floatingBlockedLogged = false;
    private int overlayState = STATE_COLLAPSED;
    private int stateBeforeCapsule = STATE_COLLAPSED;
    private JSONObject lastPayload;
    private String lastAppliedKey;
    private ValueAnimator snapAnimator;
    private long lastTapUpTime = 0L;
    private float downRawX;
    private float downRawY;
    private int downParamX;
    private int downParamY;
    private boolean touchMoved = false;
    private final Runnable pendingSingleTap = this::handleSingleTap;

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
            removeFloatingWindow();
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
                            if (lastPayload != null) updateFloatingWindow(lastPayload);
                            triggerDebouncedRefresh();
                        }
                    } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                        if (energySavingHideScreenOff) {
                            removeFloatingWindow();
                        }
                    }
                }
            };
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_USER_PRESENT);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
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
        // 恢复悬浮窗上次的状态（位置在建窗时读）
        try {
            SharedPreferences sp = getSharedPreferences(PREFS_OVERLAY, MODE_PRIVATE);
            overlayState = clampState(sp.getInt("state", STATE_COLLAPSED));
            stateBeforeCapsule = clampState(sp.getInt("state_before_capsule", STATE_COLLAPSED));
            if (stateBeforeCapsule == STATE_CAPSULE) {
                stateBeforeCapsule = STATE_COLLAPSED;
            }
        } catch (Throwable ignored) {
        }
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
            // 工坊/预设/设置保存后立即套用新模板样式与轮询设置；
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
                    if (energySavingHideScreenOff && !isInteractive()) {
                        lastPayload = payload;
                        removeFloatingWindow();
                    } else {
                        updateFloatingWindow(payload);
                    }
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
        removeFloatingWindow();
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
        removeFloatingWindow();
        super.onDestroy();
    }

    // ================= 悬浮窗 =================

    private static int clampState(int state) {
        return (state == STATE_EXPANDED || state == STATE_CAPSULE)
                ? state : STATE_COLLAPSED;
    }

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static float clampFloat(float v, float min, float max) {
        if (Float.isNaN(v)) return min;
        return Math.max(min, Math.min(max, v));
    }

    private float density() {
        return getResources().getDisplayMetrics().density;
    }

    private int dp(float v) {
        return Math.round(v * density());
    }

    /** 每次 refresh 拿到 payload 后在主线程调用：决定悬浮窗显示/更新/移除。 */
    private void updateFloatingWindow(JSONObject payload) {
        try {
            if (payload == null || !payload.has("floating_enabled")) {
                // 旧后端没有新字段：不显示悬浮窗，通知照常
                lastPayload = null;
                removeFloatingWindow();
                return;
            }
            lastPayload = payload;
            if (!payload.optBoolean("floating_enabled", false)) {
                floatingBlockedLogged = false;
                removeFloatingWindow();
                return;
            }
            if (!Settings.canDrawOverlays(this)) {
                if (!floatingBlockedLogged) {
                    floatingBlockedLogged = true;
                    log("info", "悬浮窗已启用但缺少上层显示权限，未显示");
                }
                removeFloatingWindow();
                return;
            }
            floatingBlockedLogged = false;
            showOrUpdateFloatingWindow();
        } catch (Throwable t) {
            Log.w(MihomoBoxApp.TAG, "floating window update failed: " + t.getMessage());
        }
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v;
        }
        return "";
    }

    private String textForState(JSONObject p, int state) {
        String collapsed = p.optString("text_collapsed", "");
        String expanded = p.optString("text_expanded", "");
        String capsule = p.optString("text_capsule", "");
        String text = p.optString("text", "");
        switch (state) {
            case STATE_EXPANDED:
                return firstNonBlank(expanded, collapsed, text);
            case STATE_CAPSULE:
                return firstNonBlank(capsule, collapsed, text);
            default:
                return firstNonBlank(collapsed, text, expanded);
        }
    }

    /** 显示或原地更新悬浮窗（不重建窗口，只换文本/样式）。主线程调用。 */
    private void showOrUpdateFloatingWindow() {
        JSONObject p = lastPayload;
        if (p == null) return;
        String raw = textForState(p, overlayState);
        if (raw.trim().isEmpty()) {
            removeFloatingWindow();
            return;
        }
        float fontSize = clampFloat((float) p.optDouble("font_size", 13), 8f, 32f);
        float paddingDp = clampFloat((float) p.optDouble("padding", 10), 0f, 40f);
        float radiusDp = clampFloat((float) p.optDouble("radius", 12), 0f, 60f);
        int bg = OverlayTextStyle.parseColor(p.optString("bg_color", ""), 0xCC000000);
        int fg = OverlayTextStyle.parseColor(p.optString("fg_color", ""), Color.WHITE);
        float opacity = clampFloat((float) p.optDouble("opacity", 1.0), 0.2f, 1f);
        float lineSpacing = clampFloat((float) p.optDouble("line_spacing", 1.15), 0.8f, 2.5f);
        boolean border = p.optBoolean("border", false);

        ensureFloatingView();
        floatingView.setMaxWidth(
                (int) (getResources().getDisplayMetrics().widthPixels * 0.92f));

        String key = overlayState + "\n" + raw + "\n" + fontSize + "|" + paddingDp + "|"
                + radiusDp + "|" + bg + "|" + fg + "|" + opacity + "|" + lineSpacing
                + "|" + border;
        if (!key.equals(lastAppliedKey)) {
            lastAppliedKey = key;
            applyFloatingStyle(raw, fontSize, paddingDp, radiusDp, bg, fg,
                    opacity, lineSpacing, border);
        }

        if (!floatingShowing) {
            try {
                windowManager.addView(floatingView, floatingParams);
                floatingShowing = true;
            } catch (Throwable t) {
                // 权限刚被收回等竞态：这轮不显示，下轮 refresh 再试
                Log.w(MihomoBoxApp.TAG, "floating window addView failed: " + t.getMessage());
                floatingShowing = false;
                return;
            }
        } else {
            updateFloatingLayout();
        }
        floatingView.post(this::clampFloatingToScreen);
    }

    private void applyFloatingStyle(String raw, float fontSize, float paddingDp,
                                    float radiusDp, int bg, int fg, float opacity,
                                    float lineSpacing, boolean border) {
        TextView tv = floatingView;
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize);
        tv.setTextColor(fg);
        int pad = dp(paddingDp);
        tv.setPadding(pad, pad, pad, pad);
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(radiusDp * density());
        drawable.setColor(bg);
        if (border) {
            drawable.setStroke(Math.max(1, dp(1)), 0x66FFFFFF);
        }
        tv.setBackground(drawable);
        tv.setAlpha(opacity);
        tv.setLineSpacing(0f, lineSpacing);
        if (Color.alpha(bg) < 0x33) {
            // 无底浮字：深色阴影保可读
            tv.setShadowLayer(2f * density(), 0f, density(), 0xCC000000);
        } else {
            tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
        }
        // 字号先设好，解析器量制表符列宽要用当前 paint
        tv.setText(OverlayTextStyle.parse(raw, tv.getPaint()));
    }

    private void ensureFloatingView() {
        if (floatingView != null) return;
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        TextView tv = new TextView(this);
        tv.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        tv.setHighlightColor(Color.TRANSPARENT);
        tv.setContentDescription("流量悬浮窗");
        tv.setClickable(true);
        tv.setOnClickListener(v -> {
            // 实际交互走触摸监听；这里只为 performClick/无障碍语义
        });
        tv.setOnTouchListener(this::onFloatingTouch);
        floatingView = tv;

        int x = dp(12);
        int y = dp(96);
        try {
            SharedPreferences sp = getSharedPreferences(PREFS_OVERLAY, MODE_PRIVATE);
            x = sp.getInt("x", x);
            y = sp.getInt("y", y);
        } catch (Throwable ignored) {
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;
        floatingParams = lp;
    }

    private void removeFloatingWindow() {
        handler.removeCallbacks(pendingSingleTap);
        if (snapAnimator != null) {
            snapAnimator.cancel();
            snapAnimator = null;
        }
        if (floatingShowing && floatingView != null && windowManager != null) {
            try {
                windowManager.removeViewImmediate(floatingView);
            } catch (Throwable ignored) {
            }
        }
        floatingShowing = false;
    }

    private void updateFloatingLayout() {
        if (!floatingShowing || floatingView == null || windowManager == null) return;
        try {
            windowManager.updateViewLayout(floatingView, floatingParams);
        } catch (Throwable ignored) {
        }
    }

    private int maxFloatingX() {
        int w = floatingView == null ? 0 : floatingView.getWidth();
        return Math.max(0, getResources().getDisplayMetrics().widthPixels - w);
    }

    private int maxFloatingY() {
        int h = floatingView == null ? 0 : floatingView.getHeight();
        return Math.max(0, getResources().getDisplayMetrics().heightPixels - h);
    }

    /** 文本变大/旋转后把窗口拉回屏内。 */
    private void clampFloatingToScreen() {
        if (!floatingShowing || floatingView == null || floatingParams == null) return;
        if (floatingView.getWidth() == 0 || floatingView.getHeight() == 0) return;
        int nx = clampInt(floatingParams.x, 0, maxFloatingX());
        int ny = clampInt(floatingParams.y, 0, maxFloatingY());
        if (nx != floatingParams.x || ny != floatingParams.y) {
            floatingParams.x = nx;
            floatingParams.y = ny;
            updateFloatingLayout();
            saveOverlayPrefs();
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (floatingShowing && floatingView != null) {
            floatingView.setMaxWidth(
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.92f));
            floatingView.post(this::clampFloatingToScreen);
        }
    }

    private void saveOverlayPrefs() {
        try {
            SharedPreferences.Editor ed =
                    getSharedPreferences(PREFS_OVERLAY, MODE_PRIVATE).edit();
            if (floatingParams != null) {
                ed.putInt("x", floatingParams.x);
                ed.putInt("y", floatingParams.y);
            }
            ed.putInt("state", overlayState);
            ed.putInt("state_before_capsule", stateBeforeCapsule);
            ed.apply();
        } catch (Throwable ignored) {
        }
    }

    // ---- 交互：拖动 / 单击切换 / 双击微胶囊 / 贴边吸附 ----

    private boolean onFloatingTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (snapAnimator != null) {
                    snapAnimator.cancel();
                    snapAnimator = null;
                }
                // 按下即取消待定的单击动作，避免拖动途中状态先切换；
                // 若这次是快速第二击，UP 时按双击处理
                handler.removeCallbacks(pendingSingleTap);
                downRawX = e.getRawX();
                downRawY = e.getRawY();
                downParamX = floatingParams.x;
                downParamY = floatingParams.y;
                touchMoved = false;
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getRawX() - downRawX;
                float dy = e.getRawY() - downRawY;
                if (!touchMoved && Math.hypot(dx, dy) > dp(8)) {
                    touchMoved = true;
                }
                if (touchMoved) {
                    floatingParams.x = clampInt(
                            downParamX + Math.round(dx), 0, maxFloatingX());
                    floatingParams.y = clampInt(
                            downParamY + Math.round(dy), 0, maxFloatingY());
                    updateFloatingLayout();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (touchMoved) {
                    saveOverlayPrefs();
                    snapToEdge();
                } else {
                    v.performClick();
                    long now = e.getEventTime();
                    if (now - lastTapUpTime <= DOUBLE_TAP_MS) {
                        lastTapUpTime = 0L;
                        handler.removeCallbacks(pendingSingleTap);
                        handleDoubleTap();
                    } else {
                        lastTapUpTime = now;
                        handler.postDelayed(pendingSingleTap, DOUBLE_TAP_MS);
                    }
                }
                touchMoved = false;
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                if (touchMoved) {
                    saveOverlayPrefs();
                    snapToEdge();
                }
                touchMoved = false;
                return true;
            }
            default:
                return true;
        }
    }

    /** 单击：收起↔展开；微胶囊单击回进入胶囊前的状态。 */
    private void handleSingleTap() {
        if (!floatingShowing) return;
        if (overlayState == STATE_CAPSULE) {
            overlayState = stateBeforeCapsule;
        } else if (overlayState == STATE_EXPANDED) {
            overlayState = STATE_COLLAPSED;
        } else {
            overlayState = STATE_EXPANDED;
        }
        saveOverlayPrefs();
        showOrUpdateFloatingWindow();
    }

    /** 双击：切微胶囊（记住来路）；已在微胶囊时双击同样返回。 */
    private void handleDoubleTap() {
        if (!floatingShowing) return;
        if (overlayState == STATE_CAPSULE) {
            overlayState = stateBeforeCapsule;
        } else {
            stateBeforeCapsule = overlayState;
            overlayState = STATE_CAPSULE;
        }
        saveOverlayPrefs();
        showOrUpdateFloatingWindow();
    }

    /** 松手后横向吸附到最近的屏幕边缘（留 8dp 边距）。 */
    private void snapToEdge() {
        if (!floatingShowing || floatingView == null || floatingParams == null) return;
        int viewW = floatingView.getWidth();
        if (viewW <= 0) return;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int margin = dp(8);
        int targetX = (floatingParams.x + viewW / 2 < screenW / 2)
                ? margin
                : Math.max(margin, screenW - viewW - margin);
        int startX = floatingParams.x;
        if (startX == targetX) {
            saveOverlayPrefs();
            return;
        }
        if (snapAnimator != null) {
            snapAnimator.cancel();
        }
        ValueAnimator anim = ValueAnimator.ofInt(startX, targetX);
        anim.setDuration(180L);
        anim.addUpdateListener(a -> {
            if (!floatingShowing) return;
            floatingParams.x = (Integer) a.getAnimatedValue();
            updateFloatingLayout();
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                saveOverlayPrefs();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                saveOverlayPrefs();
            }
        });
        snapAnimator = anim;
        anim.start();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
