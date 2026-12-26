package com.mihomobox.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/**
 * 分应用代理配置：模式 + 选中包名集合，存 SharedPreferences。
 * MihomoVpnService 建立 TUN 时读取，设置页（nativeui/PerAppProxy.kt）写入。
 * 改动需重启 VPN 才生效（Builder 的 allowed/disallowed 只能在 establish 前设）。
 */
public final class PerAppProxyStore {
    public static final String MODE_ALL = "all";     // 全部应用走代理（默认）
    public static final String MODE_ALLOW = "allow"; // 仅选中应用走代理
    public static final String MODE_DENY = "deny";   // 选中应用不走代理

    private static final String PREFS = "mihomo_per_app";
    private static final String KEY_MODE = "mode";
    private static final String KEY_PACKAGES = "packages";

    private PerAppProxyStore() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String getMode(Context ctx) {
        String mode = prefs(ctx).getString(KEY_MODE, MODE_ALL);
        if (MODE_ALLOW.equals(mode) || MODE_DENY.equals(mode)) {
            return mode;
        }
        return MODE_ALL;
    }

    public static Set<String> getPackages(Context ctx) {
        Set<String> set = prefs(ctx).getStringSet(KEY_PACKAGES, null);
        return set == null ? new HashSet<>() : new HashSet<>(set);
    }

    public static void setMode(Context ctx, String mode) {
        prefs(ctx).edit().putString(KEY_MODE, mode).apply();
    }

    public static void setPackages(Context ctx, Set<String> packages) {
        // SharedPreferences 的 StringSet 不能传回读出的同一实例，拷贝一份再存。
        prefs(ctx).edit().putStringSet(KEY_PACKAGES, new HashSet<>(packages)).apply();
    }
}
