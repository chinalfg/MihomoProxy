package com.mihomobox.app;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

import java.util.List;

import mobilebox.Mobilebox;

/**
 * JS bridge for 设置 → 常规. Writes go to AppGeneralStore and side
 * effects apply immediately where possible: hide-from-recents on the
 * current task, on-demand watcher start/stop, notification rebuild
 * when the core is running.
 */
public class AppSettingsBridge {
    private final Context context;

    public AppSettingsBridge(Context context) {
        this.context = context;
    }

    @JavascriptInterface
    public String getConfig() {
        try {
            JSONObject obj = new JSONObject();
            obj.put(AppGeneralStore.KEY_BOOT, AppGeneralStore.get(context, AppGeneralStore.KEY_BOOT));
            obj.put(AppGeneralStore.KEY_AUTO_RUN, AppGeneralStore.get(context, AppGeneralStore.KEY_AUTO_RUN));
            obj.put(AppGeneralStore.KEY_ON_DEMAND, AppGeneralStore.get(context, AppGeneralStore.KEY_ON_DEMAND));
            obj.put(AppGeneralStore.KEY_ON_DEMAND_WHEN, AppGeneralStore.getOnDemandWhen(context));
            obj.put(AppGeneralStore.KEY_MINIMIZE, AppGeneralStore.get(context, AppGeneralStore.KEY_MINIMIZE));
            obj.put(AppGeneralStore.KEY_HIDE_RECENTS, AppGeneralStore.get(context, AppGeneralStore.KEY_HIDE_RECENTS));
            obj.put(AppGeneralStore.KEY_NOTIF_STOP, AppGeneralStore.get(context, AppGeneralStore.KEY_NOTIF_STOP));
            return obj.toString();
        } catch (Throwable t) {
            return "{}";
        }
    }

    @JavascriptInterface
    public boolean set(String key, boolean value) {
        try {
            switch (key == null ? "" : key) {
                case AppGeneralStore.KEY_BOOT:
                case AppGeneralStore.KEY_AUTO_RUN:
                case AppGeneralStore.KEY_ON_DEMAND:
                case AppGeneralStore.KEY_MINIMIZE:
                case AppGeneralStore.KEY_HIDE_RECENTS:
                case AppGeneralStore.KEY_NOTIF_STOP:
                    break;
                default:
                    return false;
            }
            AppGeneralStore.set(context, key, value);
            if (AppGeneralStore.KEY_HIDE_RECENTS.equals(key)) {
                applyHideRecents(context, value);
            } else if (AppGeneralStore.KEY_ON_DEMAND.equals(key)) {
                OnDemandWatcher.refresh(context);
            } else if (AppGeneralStore.KEY_NOTIF_STOP.equals(key)) {
                refreshNotification();
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @JavascriptInterface
    public boolean setOnDemandWhen(String value) {
        try {
            AppGeneralStore.setOnDemandWhen(context, value);
            OnDemandWatcher.refresh(context);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void refreshNotification() {
        try {
            if (!Mobilebox.running()) return;
            Intent intent = new Intent(context, MihomoVpnService.class);
            intent.setAction(MihomoVpnService.ACTION_REFRESH_NOTIFICATION);
            context.startService(intent);
        } catch (Throwable ignored) {
        }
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
