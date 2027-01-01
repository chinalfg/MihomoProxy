package com.mihomobox.app;

import android.app.ActivityManager;
import android.content.Context;

import java.util.List;

/**
 * 设置 → 常规的原生辅助。原 JS 桥方法（getConfig/set/setOnDemandWhen）
 * 随 旧版界面删除：原生设置页直接读写 AppGeneralStore 并处理副作用，
 * 这里只保留原生在用的「从最近任务中隐藏」。
 */
public class AppSettingsBridge {

    private AppSettingsBridge() {
    }

    public static void applyHideRecents(Context ctx, boolean hide) {
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return;
            List<ActivityManager.AppTask> tasks = am.getAppTasks();
            for (ActivityManager.AppTask task : tasks) {
                task.setExcludeFromRecents(hide);
            }
        } catch (Throwable ignored) {
        }
    }
}
