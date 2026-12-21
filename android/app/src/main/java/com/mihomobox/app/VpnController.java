package com.mihomobox.app;

import android.app.Application;
import android.content.Intent;
import android.net.VpnService;

import mobilebox.Callbacks;
import mobilebox.Mobilebox;

public class VpnController implements Callbacks {
    private final Application app;

    public VpnController(Application app) {
        this.app = app;
    }

    @Override
    public void startVPN() throws Exception {
        if (VpnService.prepare(app) != null) {
            throw new IllegalStateException("请先在应用内授予 VPN 权限");
        }
        if (Mobilebox.running()) {
            return;
        }
        Intent intent = new Intent(app, MihomoVpnService.class);
        intent.setAction(MihomoVpnService.ACTION_START);
        app.startForegroundService(intent);
        if (!waitFor(true, 8000)) {
            throw new IllegalStateException("VPN 启动超时");
        }
    }

    @Override
    public void stopVPN() throws Exception {
        Intent intent = new Intent(app, MihomoVpnService.class);
        intent.setAction(MihomoVpnService.ACTION_STOP);
        try {
            app.startService(intent);
        } catch (Exception e) {
            app.stopService(intent);
        }
        if (!waitFor(false, 5000)) {
            Mobilebox.coreStop();
        }
    }

    @Override
    public void restartVPN() throws Exception {
        stopVPN();
        Thread.sleep(150);
        startVPN();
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
