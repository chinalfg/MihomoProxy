package com.mihomobox.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** 设置 → 常规 → 自启动：开机后拉起 VPN 服务（需此前已授予 VPN 权限）。 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        if (!AppGeneralStore.get(context, AppGeneralStore.KEY_BOOT)) return;
        try {
            Intent start = new Intent(context, MihomoVpnService.class);
            start.setAction(MihomoVpnService.ACTION_START);
            context.startForegroundService(start);
            Log.i(MihomoBoxApp.TAG, "开机自启动：已请求启动 VPN 服务");
        } catch (Throwable t) {
            // 系统限制后台启动前台服务时只能记日志，用户打开应用后自动运行兜底
            Log.e(MihomoBoxApp.TAG, "开机自启动失败", t);
        }
    }
}
