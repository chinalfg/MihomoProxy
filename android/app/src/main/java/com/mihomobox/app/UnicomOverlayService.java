package com.mihomobox.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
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

import mobilebox.Mobilebox;
import com.mihomobox.app.nativeui.NativeActivity;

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

    private WindowManager windowManager;
    private LinearLayout root;
    private TextView textView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean firstRefresh = true;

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
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "流量悬浮窗", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, NativeActivity.class);
        open.putExtra("open_page", "traffic");
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("联通流量悬浮窗")
                .setContentText("点击回到 Mihomo Proxy")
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
        if (!Settings.canDrawOverlays(this)) {
            log("warning", "悬浮窗权限未授予，无法启动");
            Toast.makeText(this, "请先授予悬浮窗权限", Toast.LENGTH_SHORT).show();
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFY_ID, buildNotification(),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIFY_ID, buildNotification());
            }
        } catch (Throwable t) {
            Log.e(MihomoBoxApp.TAG, "startForeground failed", t);
        }
        if (root == null) {
            createOverlay();
        }
        running = true;
        firstRefresh = true;
        handler.removeCallbacks(refreshTask);
        handler.post(refreshTask);
        log("info", "流量悬浮窗已启动");
        return START_STICKY;
    }

    private void createOverlay() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        textView = new TextView(this);
        textView.setGravity(Gravity.START);
        textView.setText("查询中…");
        root.addView(textView);
        applyStyle();

        int width = getResources().getDisplayMetrics().widthPixels;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = Math.max(0, width - dp(76));
        params.y = dp(150);
        try {
            windowManager.addView(root, params);
        } catch (Throwable t) {
            Log.e(MihomoBoxApp.TAG, "addView failed", t);
            return;
        }
        attachTouch(params);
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
                        params.x = start[0] + dx;
                        params.y = start[1] + dy;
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
            Intent open = new Intent(this, NativeActivity.class);
            open.putExtra("open_page", "traffic");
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

    private void refresh(boolean force) {
        new Thread(() -> {
            try {
                long port = Mobilebox.port();
                JSONObject out = postQuery(port, force);
                if (out == null) {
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
                    if (!enabled) {
                        shutdown();
                        return;
                    }
                    bgColor = bg;
                    fgColor = fg;
                    fontSizeSp = fs > 0 ? fs : fontSizeSp;
                    paddingDp = pad >= 0 ? pad : paddingDp;
                    radiusDp = rad >= 0 ? rad : radiusDp;
                    if (textView != null) {
                        textView.setText(text);
                    }
                    applyStyle();
                });
            } catch (Throwable t) {
                Log.w(MihomoBoxApp.TAG, "overlay refresh failed: " + t.getMessage());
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
        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.getBytes(StandardCharsets.UTF_8));
        }
        int code = conn.getResponseCode();
        if (code >= 400) {
            conn.disconnect();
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
        conn.disconnect();
        return new JSONObject(sb.toString());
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
        running = false;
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
        running = false;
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
