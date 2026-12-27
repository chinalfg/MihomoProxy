package com.mihomobox.app;

import android.content.Context;
import android.content.SharedPreferences;

import mobilebox.Mobilebox;

/**
 * 接管方式：tun（系统 VPN TUN，默认）/ ebpf（eBPF 重定向）/ tproxy（透明入站）。
 * 首页与设置页切换时写入（同时 PUT /api/tun-stack 给 Go 后端下发内核配置），
 * MihomoVpnService / VpnController 启动时读取，决定是否建立 VPN TUN：
 * eBPF/TProxy 不建 VPN，否则流量进无人读取的 TUN 黑洞。
 */
public final class TakeoverModeStore {
    public static final String MODE_TUN = "tun";
    public static final String MODE_EBPF = "ebpf";
    public static final String MODE_TPROXY = "tproxy";

    private static final String PREFS = "mihomo_takeover";
    private static final String KEY_MODE = "mode";

    private TakeoverModeStore() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String getMode(Context ctx) {
        // 单一数据源以 Go 后端为准：Web 壳切换只写 Go 侧，本地镜像会过期，
        // 过期时建 TUN 黑洞或拒绝启动。读到后回写镜像，读不到才用镜像。
        try {
            String mode = Mobilebox.takeoverMode();
            if (MODE_EBPF.equals(mode) || MODE_TPROXY.equals(mode) || MODE_TUN.equals(mode)) {
                prefs(ctx).edit().putString(KEY_MODE, mode).apply();
                return mode;
            }
        } catch (Throwable ignored) {
        }
        String mode = prefs(ctx).getString(KEY_MODE, MODE_TUN);
        if (MODE_EBPF.equals(mode) || MODE_TPROXY.equals(mode)) {
            return mode;
        }
        return MODE_TUN;
    }

    public static void setMode(Context ctx, String mode) {
        prefs(ctx).edit().putString(KEY_MODE, mode).apply();
    }

    public static String label(String mode) {
        if (MODE_EBPF.equals(mode)) return "eBPF";
        if (MODE_TPROXY.equals(mode)) return "TProxy";
        return "TUN";
    }
}
