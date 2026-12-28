package com.mihomobox.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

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
 * Floating-window service for the Unicom flow monitor. It runs in the
 * foreground, shows a draggable overlay and periodically asks the Go backend
 * (POST /api/unicom/overlay/query) for the rendered text and style.
 */
public class UnicomOverlayService extends Service {
    public static final String ACTION_START = "com.mihomobox.app.OVERLAY_START";
    public static final String ACTION_STOP = "com.mihomobox.app.OVERLAY_STOP";
    private static final String CHANNEL_ID = "mihomobox_overlay";
    private static final int NOTIFY_ID = 2001;
    private static final long REFRESH_MS = 15000L;

    private static volatile boolean running = false;
    private static volatile UnicomOverlayService instance;

    private WindowManager windowManager;
    private LinearLayout root;
    private TextView textView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean firstRefresh = true;
    private final AtomicBoolean refreshing = new AtomicBoolean(false);
    private WindowManager.LayoutParams overlayParams;
    private volatile int generation = 0; // 停/重启后旧刷新结果作废

    private int bgColor = Color.parseColor("#0B1B3A");
    private int fgColor = Color.parseColor("#35D07F");
    private float fontSizeSp = 8f;
    private float paddingDp = 5f;
    private float radiusDp = 5f;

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
                    CHANNEL_ID, "流量悬浮窗", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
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
            builder.setContentTitle("流量悬浮窗");
            builder.setContentText("点击回到 Mihomo Proxy");
        } else if (t != null && !t.trim().isEmpty()) {
            // VPN 没运行时才由本通知显示流量内容（折叠一行、展开多行）
            builder.setContentTitle(t.trim().replace("\n", " · "));
            builder.setStyle(new Notification.BigTextStyle().bigText(t.trim()));
        } else {
            builder.setContentTitle("流量悬浮窗");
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
        if (!Settings.canDrawOverlays(this)) {
            log("warning", "悬浮窗权限未授予，无法启动");
            Toast.makeText(this, "请先授予悬浮窗权限", Toast.LENGTH_SHORT).show();
            shutdown();
            return START_NOT_STICKY;
        }
        if (root == null && !createOverlay()) {
            log("warning", "悬浮窗窗口创建失败");
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        firstRefresh = true;
        handler.removeCallbacks(refreshTask);
        handler.post(refreshTask);
        log("info", "流量悬浮窗已启动");
        return START_STICKY;
    }

    private boolean createOverlay() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        textView = new TextView(this);
        textView.setGravity(Gravity.START);
        textView.setText("查询中…");
        root.addView(textView);
        applyStyle();

        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        SharedPreferences pos = getSharedPreferences("overlay_pos", MODE_PRIVATE);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        // 恢复上次拖到的位置；没存过放右上。旧版固定 width-76dp，
        // 文字比 76dp 宽时右边一截直接出屏。
        params.x = pos.getInt("x", Math.max(0, width - dp(120)));
        params.y = pos.getInt("y", dp(150));
        try {
            windowManager.addView(root, params);
        } catch (Throwable t) {
            Log.e(MihomoBoxApp.TAG, "addView failed", t);
            root = null;
            textView = null;
            return false;
        }
        overlayParams = params;
        attachTouch(params);
        // 量出真实宽高后夹回屏幕内（恢复的位置可能已出屏，如转屏/换字体大小）
        root.post(() -> clampToScreen(params, width, height));
        return true;
    }

    private void clampToScreen(WindowManager.LayoutParams params, int width, int height) {
        if (root == null) {
            return;
        }
        int maxX = Math.max(0, width - root.getWidth());
        int maxY = Math.max(0, height - root.getHeight());
        int nx = Math.min(Math.max(0, params.x), maxX);
        int ny = Math.min(Math.max(0, params.y), maxY);
        if (nx != params.x || ny != params.y) {
            params.x = nx;
            params.y = ny;
            try {
                windowManager.updateViewLayout(root, params);
            } catch (Throwable ignored) {
            }
        }
    }

    private void attachTouch(final WindowManager.LayoutParams params) {
        final int[] down = new int[]{0, 0};
        final int[] start = new int[]{params.x, params.y};
        final int touchSlop = (int) (android.view.ViewConfiguration.get(this).getScaledTouchSlop());
        root.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        down[0] = (int) event.getRawX();
                        down[1] = (int) event.getRawY();
                        start[0] = params.x;
                        start[1] = params.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) event.getRawX() - down[0];
                        int dy = (int) event.getRawY() - down[1];
                        int w = getResources().getDisplayMetrics().widthPixels;
                        int h = getResources().getDisplayMetrics().heightPixels;
                        params.x = Math.min(Math.max(0, start[0] + dx),
                                Math.max(0, w - root.getWidth()));
                        params.y = Math.min(Math.max(0, start[1] + dy),
                                Math.max(0, h - root.getHeight()));
                        try {
                            windowManager.updateViewLayout(root, params);
                        } catch (Throwable ignored) {
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        int ux = (int) event.getRawX() - down[0];
                        int uy = (int) event.getRawY() - down[1];
                        if (Math.abs(ux) < touchSlop && Math.abs(uy) < touchSlop) {
                            openMain();
                        } else {
                            getSharedPreferences("overlay_pos", MODE_PRIVATE)
                                    .edit().putInt("x", params.x).putInt("y", params.y).apply();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void openMain() {
        try {
            Intent open = new Intent(this, MainActivity.class);
                open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(open);
        } catch (Throwable ignored) {
        }
    }

    private void applyStyle() {
        if (root == null) {
            return;
        }
        int pad = dp(paddingDp);
        int rad = dp(radiusDp);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(rad);
        root.setBackground(bg);
        root.setPadding(pad, pad, pad, pad);
        textView.setTextColor(fgColor);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp);
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (root != null && overlayParams != null) {
            int w = getResources().getDisplayMetrics().widthPixels;
            int h = getResources().getDisplayMetrics().heightPixels;
            root.post(() -> clampToScreen(overlayParams, w, h));
        }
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
                    handler.post(() -> {
                        if (textView != null && "查询中…".equals(textView.getText().toString())) {
                            textView.setText("查询失败，稍后重试");
                        }
                    });
                    return;
                }
                final String text = out.optString("text", "暂无数据");
                final boolean enabled = out.optBoolean("enabled", true);
                int bg = safeColor(out.optString("bg_color", ""), bgColor);
                int fg = safeColor(out.optString("fg_color", ""), fgColor);
                float fs = (float) out.optDouble("font_size", fontSizeSp);
                float pad = (float) out.optDouble("padding", paddingDp);
                float rad = (float) out.optDouble("radius", radiusDp);
                handler.post(() -> {
                    if (gen != generation || !running) return;
                    if (!enabled) {
                        shutdown();
                        return;
                    }
                    bgColor = bg;
                    fgColor = fg;
                    fontSizeSp = fs > 0 ? Math.min(40f, Math.max(4f, fs)) : fontSizeSp;
                    paddingDp = pad >= 0 ? Math.min(60f, pad) : paddingDp;
                    radiusDp = rad >= 0 ? Math.min(60f, rad) : radiusDp;
                    if (textView != null) {
                        textView.setText(text);
                    }
                    pushTextToNotifications(text);
                    applyStyle();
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

    private static int safeColor(String hex, int fallback) {
        if (hex == null || hex.isEmpty()) {
            return fallback;
        }
        try {
            return Color.parseColor(hex);
        } catch (Throwable t) {
            return fallback;
        }
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void shutdown() {
        MihomoVpnService.updateOverlayText("");
        running = false;
        generation++;
        handler.removeCallbacks(refreshTask);
        if (root != null && windowManager != null) {
            try {
                windowManager.removeView(root);
            } catch (Throwable ignored) {
            }
        }
        root = null;
        textView = null;
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Throwable ignored) {
        }
        stopSelf();
        log("info", "流量悬浮窗已停止");
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        running = false;
        generation++;
        handler.removeCallbacks(refreshTask);
        if (root != null && windowManager != null) {
            try {
                windowManager.removeView(root);
            } catch (Throwable ignored) {
            }
        }
        root = null;
        textView = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
