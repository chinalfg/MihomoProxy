package com.mihomobox.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.util.Log;

import mobilebox.Mobilebox;

public class MihomoVpnService extends VpnService {
    public static final String ACTION_START = "com.mihomobox.app.START";
    public static final String ACTION_STOP = "com.mihomobox.app.STOP";
    public static final String ACTION_REFRESH_NOTIFICATION = "com.mihomobox.app.REFRESH_NOTIFICATION";
    private static final String CHANNEL_ID = "mihomobox_vpn";
    private static final int NOTIFY_ID = 1001;

    private static volatile String lastError = "";

    private volatile boolean started = false;
    // coreStart 同步等 controller 就绪最长 30 秒，绝不能在主线程跑（ANR）
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    public static String getLastError() {
        return lastError;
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
                    CHANNEL_ID, "Mihomo Proxy", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Mihomo Proxy 运行中")
                .setContentText("流量正在通过 Mihomo 内核")
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true);
        // 设置 → 常规 → 通知栏显示停止按钮
        if (AppGeneralStore.get(this, AppGeneralStore.KEY_NOTIF_STOP)) {
            Intent stop = new Intent(this, MihomoVpnService.class);
            stop.setAction(ACTION_STOP);
            PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_media_pause, "停止", stopPi).build());
        }
        return builder.build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_REFRESH_NOTIFICATION.equals(action)) {
            if (started) {
                try { startForeground(NOTIFY_ID, buildNotification()); } catch (Throwable ignored) { }
            }
            return START_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            log("info", "VPN 服务收到停止指令");
            worker.execute(this::shutdown);
            return START_NOT_STICKY;
        }
        try {
            startForeground(NOTIFY_ID, buildNotification());
        } catch (Throwable t) {
            Log.e(MihomoBoxApp.TAG, "startForeground failed", t);
            lastError = "前台服务启动失败: " + t.getMessage();
            stopSelf();
            return START_NOT_STICKY;
        }
        // 内核自己死了 started 还可能是 true，必须结合真实运行状态判断，
        // 否则再点启动会被跳过、等满超时还报旧错误。
        boolean running = false;
        try { running = Mobilebox.running(); } catch (Throwable ignored) { }
        if (!started || !running) {
            // 必须同步占位：startTunnel 在 worker 里跑、started 原来等它跑完才置 true，
            // 启动期间再来启动指令会排队再建一个 TUN，替换掉正在用的那个、fd 还泄漏，
            // 流量进黑洞看起来像死机。
            started = true;
            lastError = "";
            worker.execute(() -> {
                try {
                    startTunnel();
                    lastError = "";
                } catch (Throwable t) {
                    Log.e(MihomoBoxApp.TAG, "startTunnel failed", t);
                    lastError = String.valueOf(t.getMessage());
                    log("error", "建立 TUN 失败: " + t);
                    shutdown();
                }
            });
        }
        return START_STICKY;
    }

    private void startTunnel() throws Exception {
        String mode = TakeoverModeStore.getMode(this);
        if (!TakeoverModeStore.MODE_TUN.equals(mode)) {
            // eBPF/TProxy 接管不建 VPN TUN：建了流量会进无人读取的 TUN 黑洞。
            // 内核按配置起 eBPF 重定向 / TProxy 入站（需要 root，失败看日志）。
            log("info", "接管方式 " + TakeoverModeStore.label(mode)
                    + "，不建立 VPN，直接启动内核（需要 root）");
            try {
                Mobilebox.coreStart(0L);
            } catch (Throwable t) {
                Log.e(MihomoBoxApp.TAG, "coreStart failed", t);
                throw new IllegalStateException("内核启动失败: " + t.getMessage());
            }
            log("info", "内核已启动");
            return;
        }
        log("info", "正在建立 TUN 接口");
        Builder builder = new Builder();
        builder.addAddress("172.19.0.1", 30);
        builder.addRoute("0.0.0.0", 0);
        builder.addDnsServer("172.19.0.2");
        // IPv6 双栈：与 Go 侧 tunAddr6 = fdfe:dcba:9876::1/126 保持一致。
        try {
            builder.addAddress("fdfe:dcba:9876::1", 126);
            builder.addRoute("::", 0);
            builder.addDnsServer("fdfe:dcba:9876::2");
        } catch (Throwable t) {
            Log.w(MihomoBoxApp.TAG, "IPv6 TUN setup failed", t);
        }
        builder.setMtu(9000);
        builder.setBlocking(false);
        builder.setSession("Mihomo Proxy");
        builder.setMetered(false);
        applyPerAppProxy(builder);
        ParcelFileDescriptor pfd = builder.establish();
        if (pfd == null) {
            throw new IllegalStateException("系统拒绝建立 VPN（establish 返回 null）");
        }
        int fd = pfd.detachFd();
        log("info", "TUN 已建立，fd=" + fd + "，启动内核");
        try {
            Mobilebox.coreStart((long) fd);
        } catch (Throwable t) {
            // 失败必须关 fd，否则 VPN 路由残留成全机断网黑洞
            try { ParcelFileDescriptor.adoptFd(fd).close(); } catch (Throwable ignored) { }
            Log.e(MihomoBoxApp.TAG, "coreStart failed", t);
            throw new IllegalStateException("内核启动失败: " + t.getMessage());
        }
        log("info", "内核已启动");
    }

    /**
     * 分应用代理：allowed 与 disallowed 只能二选一（系统限制，混用抛异常）。
     * allow 模式且选中非空：只有选中应用进 TUN，自身不在名单内自动直连；
     * deny 模式：选中应用 + 自身直连，其余进 TUN；
     * all 模式或 allow 名单为空：只排除自身（原行为，防内核出站回环）。
     */
    private void applyPerAppProxy(Builder builder) {
        String mode = PerAppProxyStore.getMode(this);
        java.util.Set<String> packages = PerAppProxyStore.getPackages(this);
        packages.remove(getPackageName());
        if (PerAppProxyStore.MODE_ALLOW.equals(mode) && !packages.isEmpty()) {
            int ok = 0;
            for (String pkg : packages) {
                try {
                    builder.addAllowedApplication(pkg);
                    ok++;
                } catch (Exception e) {
                    Log.w(MihomoBoxApp.TAG, "addAllowedApplication failed: " + pkg, e);
                }
            }
            log("info", "分应用代理：仅 " + ok + " 个选中应用走代理");
            if (ok > 0) {
                return;
            }
            // 名单里的应用全被卸载等极端情况：allowed 一个都没加上时
            // establish 会让所有应用直连（等于没开代理），回退排除自身。
            log("warning", "分应用名单全部失效，回退全部代理");
        }
        try {
            builder.addDisallowedApplication(getPackageName());
        } catch (Exception e) {
            Log.w(MihomoBoxApp.TAG, "addDisallowedApplication failed", e);
            log("warning", "排除自身应用失败: " + e.getMessage());
        }
        if (PerAppProxyStore.MODE_DENY.equals(mode)) {
            int ok = 0;
            for (String pkg : packages) {
                try {
                    builder.addDisallowedApplication(pkg);
                    ok++;
                } catch (Exception e) {
                    Log.w(MihomoBoxApp.TAG, "addDisallowedApplication failed: " + pkg, e);
                }
            }
            log("info", "分应用代理：" + ok + " 个选中应用不走代理");
        }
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
        log("warning", "系统收回了 VPN 权限");
        worker.execute(this::shutdown);
    }

    @Override
    public void onDestroy() {
        started = false;
        worker.execute(() -> {
            try {
                Mobilebox.coreStop();
            } catch (Throwable ignored) {
            }
        });
        worker.shutdown();
        super.onDestroy();
    }
}
