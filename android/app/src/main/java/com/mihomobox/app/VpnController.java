package com.mihomobox.app;

import android.app.Application;
import android.content.Intent;
import android.net.VpnService;
import android.util.Log;

import mobilebox.Callbacks;
import mobilebox.Mobilebox;

public class VpnController implements Callbacks {
    private final Application app;

    public VpnController(Application app) {
        this.app = app;
    }

    static void log(String level, String msg) {
        Log.i(MihomoBoxApp.TAG, msg);
        try {
            Mobilebox.logLine(level, msg);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void startVPN() throws Exception {
        // eBPF/TProxy 接管不建 VPN，不需要 VPN 权限。
        boolean needVpn = TakeoverModeStore.MODE_TUN.equals(TakeoverModeStore.getMode(app));
        Intent prepare = needVpn ? VpnService.prepare(app) : null;
        if (prepare != null) {
            log("warning", "VPN 权限尚未授予，请在应用弹窗中允许");
            throw new IllegalStateException("尚未授予 VPN 权限：请在应用弹窗中点击「允许」，或重新打开应用后再试");
        }
        if (Mobilebox.running()) {
            log("info", "内核已在运行");
            return;
        }
        log("info", "请求启动 VPN 服务");
        Intent intent = new Intent(app, MihomoVpnService.class);
        intent.setAction(MihomoVpnService.ACTION_START);
        app.startForegroundService(intent);
        // 内核同步拉 provider 时 controller 最长约 30s 才就绪（Go 侧
        // coreReadyWait），这里等 35s 防误报启动超时。
        if (!waitFor(true, 35000)) {
            String err = MihomoVpnService.getLastError();
            if (err != null && !err.isEmpty()) {
                log("error", "VPN 启动失败: " + err);
                throw new IllegalStateException("VPN 启动失败: " + err);
            }
            log("error", "VPN 启动超时");
            throw new IllegalStateException("VPN 启动超时，请查看「工具 → 实时日志」");
        }
        log("info", "内核已启动");
    }

    @Override
    public void stopVPN() throws Exception {
        log("info", "请求停止 VPN 服务");
        Intent intent = new Intent(app, MihomoVpnService.class);
        intent.setAction(MihomoVpnService.ACTION_STOP);
        try {
            app.startService(intent);
        } catch (Exception e) {
            app.stopService(intent);
        }
        if (!waitFor(false, 5000)) {
            log("warning", "VPN 服务停止超时，直接停止内核");
            Mobilebox.coreStop();
        }
        log("info", "内核已停止");
    }

    @Override
    public void restartVPN() throws Exception {
        stopVPN();
        // 确认旧内核真停了再启动：还活着时 startVPN 会因 running
        // 直接返回，重启变假成功、旧配置继续跑。
        if (Mobilebox.running()) {
            log("warning", "重启时旧内核未停，直接停止后重试");
            Mobilebox.coreStop();
            if (!waitFor(false, 5000)) {
                throw new IllegalStateException("旧内核未能停止，重启未生效");
            }
        }
        Thread.sleep(150);
        startVPN();
        if (!Mobilebox.running()) {
            throw new IllegalStateException("重启后内核未运行");
        }
    }

    private boolean waitFor(boolean running, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (Mobilebox.running() == running) {
                return true;
            }
            Thread.sleep(100);
        }
        return Mobilebox.running() == running;
    }
}
