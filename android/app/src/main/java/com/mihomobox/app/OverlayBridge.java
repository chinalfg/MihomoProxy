package com.mihomobox.app;

import android.content.Context;
import android.content.Intent;

/**
 * 流量通知服务的原生启停桥，供流量页调用。无悬浮窗、无 overlay 权限。
 * （原 JS 桥剪贴板方法随 旧版界面删除，原生页用系统剪贴板。）
 */
public class OverlayBridge {
    private final Context context;

    public OverlayBridge(Context context) {
        this.context = context;
    }

    public boolean start() {
        try {
            Intent intent = new Intent(context, UnicomOverlayService.class);
            intent.setAction(UnicomOverlayService.ACTION_START);
            context.startForegroundService(intent);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public void stop() {
        try {
            Intent intent = new Intent(context, UnicomOverlayService.class);
            intent.setAction(UnicomOverlayService.ACTION_STOP);
            context.startService(intent);
        } catch (Throwable ignored) {
        }
    }

    /** 保存模板/轮询设置后让运行中的服务立即重读配置套用；未运行则无操作。 */
    public void refresh() {
        if (!UnicomOverlayService.isRunning()) return;
        try {
            Intent intent = new Intent(context, UnicomOverlayService.class);
            intent.setAction(UnicomOverlayService.ACTION_REFRESH);
            context.startService(intent);
        } catch (Throwable ignored) {
        }
    }

    public boolean running() {
        return UnicomOverlayService.isRunning();
    }
}
