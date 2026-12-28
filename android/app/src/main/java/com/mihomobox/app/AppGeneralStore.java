package com.mihomobox.app;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 设置 → 常规（启动与后台）：存 SharedPreferences，web 壳经
 * AppSettingsBridge 读写，MainActivity / MihomoVpnService /
 * BootReceiver / OnDemandWatcher 读取执行。
 * 默认值与用户截图一致：退出时最小化、通知栏停止按钮开，其余关。
 */
public final class AppGeneralStore {
    public static final String KEY_BOOT = "boot";                 // 自启动（开机）
    public static final String KEY_AUTO_RUN = "auto_run";         // 自动运行（打开应用启动代理）
    public static final String KEY_ON_DEMAND = "on_demand";       // 按需运行
    public static final String KEY_ON_DEMAND_WHEN = "on_demand_when"; // wifi / mobile / any
    public static final String KEY_MINIMIZE = "minimize_on_exit"; // 退出时最小化
    public static final String KEY_HIDE_RECENTS = "hide_recents"; // 从最近任务中隐藏
    public static final String KEY_NOTIF_STOP = "notif_stop";     // 通知栏显示停止按钮
    public static final String KEY_COMPLIANCE_AGREED = "compliance_agreed"; // 使用声明只弹一次

    private static final String PREFS = "mihomo_general";

    private AppGeneralStore() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean get(Context ctx, String key) {
        boolean def = KEY_MINIMIZE.equals(key) || KEY_NOTIF_STOP.equals(key);
        return prefs(ctx).getBoolean(key, def);
    }

    public static void set(Context ctx, String key, boolean value) {
        prefs(ctx).edit().putBoolean(key, value).apply();
    }

    public static String getOnDemandWhen(Context ctx) {
        String v = prefs(ctx).getString(KEY_ON_DEMAND_WHEN, "wifi");
        if ("mobile".equals(v) || "any".equals(v)) return v;
        return "wifi";
    }

    public static void setOnDemandWhen(Context ctx, String value) {
        if (!"wifi".equals(value) && !"mobile".equals(value) && !"any".equals(value)) return;
        prefs(ctx).edit().putString(KEY_ON_DEMAND_WHEN, value).apply();
    }
}
