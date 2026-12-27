package com.mihomobox.app;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.util.Log;

import mobilebox.Mobilebox;

/**
 * 设置 → 常规 → 按需运行：监听网络类型，条件满足（Wi-Fi / 移动数据 /
 * 任意网络）时自动启动代理；条件不再满足时，只停掉「按需自己启动的」
 * 那一次，用户手动启动的不动。
 */
public final class OnDemandWatcher {
    private static ConnectivityManager.NetworkCallback callback;
    private static boolean autoStarted = false;

    private OnDemandWatcher() {
    }

    public static synchronized void refresh(Context ctx) {
        Context app = ctx.getApplicationContext();
        boolean on = AppGeneralStore.get(app, AppGeneralStore.KEY_ON_DEMAND);
        ConnectivityManager cm = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;
        if (!on) {
            if (callback != null) {
                try { cm.unregisterNetworkCallback(callback); } catch (Throwable ignored) { }
                callback = null;
            }
            return;
        }
        if (callback != null) {
            evaluate(app, cm);
            return;
        }
        callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                evaluate(app, cm);
            }

            @Override
            public void onLost(Network network) {
                evaluate(app, cm);
            }

            @Override
            public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                evaluate(app, cm);
            }
        };
        try {
            cm.registerNetworkCallback(new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build(), callback);
        } catch (Throwable t) {
            Log.e(MihomoBoxApp.TAG, "按需运行监听注册失败", t);
            callback = null;
            return;
        }
        evaluate(app, cm);
    }

    private static void evaluate(Context app, ConnectivityManager cm) {
        if (!AppGeneralStore.get(app, AppGeneralStore.KEY_ON_DEMAND)) return;
        String when = AppGeneralStore.getOnDemandWhen(app);
        boolean match = false;
        try {
            Network active = cm.getActiveNetwork();
            NetworkCapabilities caps = active == null ? null : cm.getNetworkCapabilities(active);
            if (caps != null) {
                if ("wifi".equals(when)) {
                    match = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                } else if ("mobile".equals(when)) {
                    match = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
                } else {
                    match = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
                }
            }
        } catch (Throwable ignored) {
        }
        boolean running = false;
        try { running = Mobilebox.running(); } catch (Throwable ignored) { }
        if (match && !running) {
            autoStarted = true;
            Log.i(MihomoBoxApp.TAG, "按需运行：条件满足，启动代理");
            new Thread(() -> {
                try {
                    new VpnController((Application) app).startVPN();
                } catch (Throwable t) {
                    Log.e(MihomoBoxApp.TAG, "按需运行启动失败", t);
                    autoStarted = false;
                }
            }, "on-demand-start").start();
        } else if (!match && running && autoStarted) {
            autoStarted = false;
            Log.i(MihomoBoxApp.TAG, "按需运行：条件不再满足，停止代理");
            Intent stop = new Intent(app, MihomoVpnService.class);
            stop.setAction(MihomoVpnService.ACTION_STOP);
            try { app.startService(stop); } catch (Throwable ignored) { }
        }
    }
}
