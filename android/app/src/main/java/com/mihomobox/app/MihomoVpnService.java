package com.mihomobox.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.ProxyInfo;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.util.Log;

import mobilebox.Mobilebox;

public class MihomoVpnService extends VpnService {
    public static final String ACTION_START = "com.mihomobox.app.START";
    public static final String ACTION_STOP = "com.mihomobox.app.STOP";
    public static final String ACTION_RESTART = "com.mihomobox.app.RESTART";
    public static final String ACTION_REFRESH_NOTIFICATION = "com.mihomobox.app.REFRESH_NOTIFICATION";
    // 与流量通知共用同一频道+同一 ID：两个前台服务只挂一条通知，
    // 就是「流量通知」那条，不再另出「Mihomo Proxy 运行中」。
    private static final String CHANNEL_ID = "mihomobox_overlay";
    private static final int NOTIFY_ID = 2001;

    private static volatile String lastError = "";
    // 流量通知内容（时/剩/耗…）；流量通知没启动/没数据时为空，
    // 通知正文回退「点击回到 Mihomo Proxy」。
    private static volatile String overlayText = "";
    private static volatile MihomoVpnService instance;
    private volatile boolean foreground = false;

    /** VPN 前台服务在不在：决定共用通知上要不要带「停止」按钮。 */
    public static boolean isNotificationActive() {
        MihomoVpnService svc = instance;
        return svc != null && svc.foreground;
    }

    /** 流量通知每次刷新后调用：更新通知里的流量内容（VPN 没运行时只存值）。 */
    public static void updateOverlayText(String text) {
        overlayText = text == null ? "" : text.trim();
        MihomoVpnService svc = instance;
        if (svc != null && svc.foreground) {
            try {
                NotificationManager nm = svc.getSystemService(NotificationManager.class);
                if (nm != null) nm.notify(NOTIFY_ID, svc.buildNotification());
            } catch (Throwable ignored) { }
        }
    }

    /** 流量通知服务停掉时调用：共用通知交回 VPN 前台服务继续挂着。 */
    public static void refreshNotification() {
        MihomoVpnService svc = instance;
        if (svc == null || !svc.foreground) return;
        try {
            NotificationManager nm = svc.getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(NOTIFY_ID, svc.buildNotification());
        } catch (Throwable ignored) { }
    }

    // 状态机：IDLE -> STARTING -> RUNNING -> STOPPING -> IDLE。
    // 只有 IDLE 能入队启动；STARTING/RUNNING 重复启动指令直接合并，
    // 绝不排队再建第二个 TUN 替换正在用的（fd 泄漏/流量黑洞）。
    private static final int ST_IDLE = 0;
    private static final int ST_STARTING = 1;
    private static final int ST_RUNNING = 2;
    private static final int ST_STOPPING = 3;
    private final java.util.concurrent.atomic.AtomicInteger state =
            new java.util.concurrent.atomic.AtomicInteger(ST_IDLE);
    private volatile boolean started = false;
    // 停止中收到启动（保存后重启的 stop->start）：记下来，shutdown
    // 清理完直接重建 TUN，不 stopSelf 把新启动吞掉（旧版竞态：
    // shutdown 先置 IDLE、后 stopSelf，新启动入队后被 stopSelf/
    // onDestroy 的 coreStop 杀掉或吞掉，保存重启不生效）。
    private volatile boolean pendingStart = false;
    // 原子重启代次：restartTunnel 开始/完成各 +1，VpnController 据此
    // 等真重启完成，不靠 running 闪烁（停-起太快会漏检 false 窗口）。
    private static volatile int restartSeq = 0;
    public static int getRestartSeq() { return restartSeq; }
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
        instance = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "流量通知", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, com.mihomobox.app.nativeui.NativeActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        // 点击通知直达流量监控页（NativeActivity 读 open_page / onNewIntent 深链）
        open.putExtra("open_page", "traffic");
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("流量通知")
                .setSmallIcon(R.drawable.ic_launcher)
                .setShowWhen(false)
                .setContentIntent(pi)
                .setOngoing(true);
        String ov = overlayText;
        if (!ov.isEmpty()) {
            // 横排一行显示（模板换行变间隔符），折叠/展开都一样
            String line = ov.replaceAll("(\\s*\\r?\\n\\s*)+", " · ");
            builder.setContentText(line);
            builder.setStyle(new Notification.BigTextStyle().bigText(line));
        } else {
            builder.setContentText("点击查看流量监控");
        }
        // 设置 → 常规 → 通知栏显示停止按钮
        if (AppGeneralStore.get(this, AppGeneralStore.KEY_NOTIF_STOP)) {
            Intent stop = new Intent(this, MihomoVpnService.class);
            stop.setAction(ACTION_STOP);
            PendingIntent stopPi = PendingIntent.getForegroundService(this, 1, stop,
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
                try {
                    startForeground(NOTIFY_ID, buildNotification());
                    foreground = true;
                    UnicomOverlayService.refreshNotification();
                } catch (Throwable ignored) { }
            }
            return START_STICKY;
        }
        if (ACTION_RESTART.equals(action)) {
            // 原子重启：同一服务实例内停内核->重建 TUN，全程不
            // stopSelf。旧路 stop 后立刻 start 会与 stopSelf/onDestroy
            // 竞态：新 TUN 刚建好就被 onDestroy 的 coreStop 杀掉或
            // 路由被系统回收，表现为重启后节点全无网、手动关开才好。
            log("info", "VPN 服务收到重启指令（服务内原子重启）");
            state.set(ST_STOPPING);
            worker.execute(this::restartTunnel);
            return START_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            log("info", "VPN 服务收到停止指令");
            // 同步占位 STOPPING：排队中的重复启动不会再入队；
            // 已入队的启动跑完后 shutdown 在其后执行，最终停稳。
            state.set(ST_STOPPING);
            worker.execute(this::shutdown);
            return START_NOT_STICKY;
        }
        try {
            startForeground(NOTIFY_ID, buildNotification());
            foreground = true;
            // 与流量通知共用同一条通知，刷新成带停止按钮的版本
            UnicomOverlayService.refreshNotification();
        } catch (Throwable t) {
            foreground = false;
            Log.e(MihomoBoxApp.TAG, "startForeground failed", t);
            lastError = "前台服务启动失败: " + t.getMessage();
            stopSelf();
            return START_NOT_STICKY;
        }
        // 内核自己死了 started 还可能是 true，必须结合真实运行状态判断，
        // 否则再点启动会被跳过、等满超时还报旧错误。
        boolean running = false;
        try { running = Mobilebox.running(); } catch (Throwable ignored) { }
        if (state.get() == ST_STOPPING) {
            pendingStart = true;
            log("info", "VPN 停止中收到启动，清理后自动重建");
            return START_STICKY;
        }
        // 入队条件：空闲，或自报运行但内核已死（需要重建）。
        // 启动中/正常运行一律合并忽略。
        boolean enqueue = state.compareAndSet(ST_IDLE, ST_STARTING)
                || (!running && state.compareAndSet(ST_RUNNING, ST_STARTING));
        if (enqueue) {
            started = true;
            lastError = "";
            worker.execute(() -> {
                try {
                    // 先停旧内核清残留 TUN fd，再建新 TUN
                    try { Mobilebox.coreStop(); } catch (Throwable ignored) { }
                    startTunnel();
                    lastError = "";
                    state.set(ST_RUNNING);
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
        // VPN 设置五开关（Go 侧单一事实源，默认绕过私有/允许绕过/
        // DNS 劫持/系统代理开、IPv6 关，与设置页截图一致）。
        org.json.JSONObject vpn = new org.json.JSONObject();
        try { vpn = new org.json.JSONObject(Mobilebox.vpnSettings()); } catch (Throwable ignored) { }
        boolean bypassPrivate = vpn.optBoolean("bypass_private", true);
        boolean allowBypass = vpn.optBoolean("allow_bypass", true);
        boolean dnsHijack = vpn.optBoolean("dns_hijack", true);
        boolean systemProxy = vpn.optBoolean("system_proxy", true);
        boolean allowIpv6 = vpn.optBoolean("allow_ipv6", false);
        int mixedPort = vpn.optInt("mixed_port", 7890);
        Builder builder = new Builder();
        builder.addAddress("172.19.0.1", 30);
        if (!(bypassPrivate && Build.VERSION.SDK_INT < 33)) {
            builder.addRoute("0.0.0.0", 0);
        }
        if (bypassPrivate) {
            // 局域网/私网不进隧道：API 33+ excludeRoute，旧系统
            // 用私网补集路由等效排除。
            String[][] priv = {{"10.0.0.0","8"},{"172.16.0.0","12"},{"192.168.0.0","16"},
                    {"100.64.0.0","10"},{"169.254.0.0","16"}};
            if (Build.VERSION.SDK_INT >= 33) {
                for (String[] r : priv) {
                    try { builder.excludeRoute(new android.net.IpPrefix(
                            java.net.InetAddress.getByName(r[0]), Integer.parseInt(r[1]))); }
                    catch (Throwable ignored) { }
                }
            } else {
                // 私网补集（0.0.0.0/0 挖掉上面五段）
                String[][] comp = {{"0.0.0.0","5"},{"8.0.0.0","7"},{"11.0.0.0","8"},{"12.0.0.0","6"},
                    {"16.0.0.0","4"},{"32.0.0.0","3"},{"64.0.0.0","3"},{"96.0.0.0","6"},{"100.0.0.0","10"},
                    {"100.128.0.0","9"},{"101.0.0.0","8"},{"102.0.0.0","7"},{"104.0.0.0","5"},{"112.0.0.0","5"},
                    {"120.0.0.0","6"},{"124.0.0.0","7"},{"126.0.0.0","8"},{"128.0.0.0","3"},{"160.0.0.0","5"},
                    {"168.0.0.0","8"},{"169.0.0.0","9"},{"169.128.0.0","10"},{"169.192.0.0","11"},
                    {"169.224.0.0","12"},{"169.240.0.0","13"},{"169.248.0.0","14"},{"169.252.0.0","15"},
                    {"169.255.0.0","16"},{"170.0.0.0","7"},{"172.0.0.0","12"},{"172.32.0.0","11"},
                    {"172.64.0.0","10"},{"172.128.0.0","9"},{"173.0.0.0","8"},{"174.0.0.0","7"},
                    {"176.0.0.0","4"},{"192.0.0.0","9"},{"192.128.0.0","11"},{"192.160.0.0","13"},
                    {"192.169.0.0","16"},{"192.170.0.0","15"},{"192.172.0.0","14"},{"192.176.0.0","12"},
                    {"192.192.0.0","10"},{"193.0.0.0","8"},{"194.0.0.0","7"},{"196.0.0.0","6"},
                    {"200.0.0.0","5"},{"208.0.0.0","4"},{"224.0.0.0","3"}};
                for (String[] r : comp) {
                    builder.addRoute(r[0], Integer.parseInt(r[1]));
                }
            }
        }
        if (dnsHijack) builder.addDnsServer("172.19.0.2");
        if (allowIpv6) {
            // IPv6 双栈：与 Go 侧 tunAddr6 = fdfe:dcba:9876::1/126 一致。
            try {
                builder.addAddress("fdfe:dcba:9876::1", 126);
                builder.addRoute("::", 0);
                if (dnsHijack) builder.addDnsServer("fdfe:dcba:9876::2");
            } catch (Throwable t) {
                Log.w(MihomoBoxApp.TAG, "IPv6 TUN setup failed", t);
            }
        }
        if (allowBypass && Build.VERSION.SDK_INT >= 29) {
            try { builder.allowBypass(); } catch (Throwable ignored) { }
        }
        if (systemProxy && Build.VERSION.SDK_INT >= 29) {
            try { builder.setHttpProxy(ProxyInfo.buildDirectProxy("127.0.0.1", mixedPort)); }
            catch (Throwable t) { Log.w(MihomoBoxApp.TAG, "setHttpProxy failed", t); }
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

    /** 服务内原子重启：停内核后直接重建 TUN，不 stopSelf、不销毁服务。 */
    private void restartTunnel() {
        restartSeq++;
        started = false;
        try {
            Mobilebox.coreStop();
        } catch (Throwable ignored) {
        }
        pendingStart = false;
        state.set(ST_STARTING);
        started = true;
        lastError = "";
        try {
            startForeground(NOTIFY_ID, buildNotification());
            foreground = true;
        } catch (Throwable ignored) {
        }
        try {
            startTunnel();
            lastError = "";
            state.set(ST_RUNNING);
            restartSeq++;
            log("info", "VPN 原子重启完成");
        } catch (Throwable t) {
            lastError = String.valueOf(t.getMessage());
            log("error", "重启建立 TUN 失败: " + t);
            state.set(ST_IDLE);
            started = false;
            restartSeq++;
            stopSelf();
        }
    }

    private void shutdown() {
        started = false;
        try {
            Mobilebox.coreStop();
        } catch (Throwable ignored) {
        }
        if (pendingStart) {
            pendingStart = false;
            state.set(ST_STARTING);
            started = true;
            lastError = "";
            try {
                startForeground(NOTIFY_ID, buildNotification());
                foreground = true;
            } catch (Throwable ignored) { }
            try {
                startTunnel();
                lastError = "";
                state.set(ST_RUNNING);
                log("info", "VPN 重启完成（停止中排队的启动已执行）");
            } catch (Throwable t) {
                lastError = String.valueOf(t.getMessage());
                log("error", "重启建立 TUN 失败: " + t);
                state.set(ST_IDLE);
                started = false;
                stopSelf();
            }
            return;
        }
        state.set(ST_IDLE);
        // 流量通知服务还在时别把共用通知删掉：DETACH 后由它刷新续挂；
        // 它不在时才 REMOVE，通知随 VPN 一起消失。
        boolean overlayRunning = UnicomOverlayService.isRunning();
        try {
            stopForeground(overlayRunning
                    ? STOP_FOREGROUND_DETACH : STOP_FOREGROUND_REMOVE);
        } catch (Throwable ignored) {
        }
        foreground = false;
        UnicomOverlayService.refreshNotification();
        stopSelf();
    }

    @Override
    public void onRevoke() {
        log("warning", "系统收回了 VPN 权限");
        worker.execute(this::shutdown);
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        foreground = false;
        UnicomOverlayService.refreshNotification();
        started = false;
        state.set(ST_IDLE);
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
