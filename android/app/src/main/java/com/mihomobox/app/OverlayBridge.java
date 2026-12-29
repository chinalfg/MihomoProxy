package com.mihomobox.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.webkit.JavascriptInterface;

/**
 * JS bridge exposed to the WebView so the flow-monitor page can start/stop
 * the flow notification service. No floating window, no overlay
 * permission involved.
 */
public class OverlayBridge {
    private final Context context;

    public OverlayBridge(Context context) {
        this.context = context;
    }

    @JavascriptInterface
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

    @JavascriptInterface
    public void stop() {
        try {
            Intent intent = new Intent(context, UnicomOverlayService.class);
            intent.setAction(UnicomOverlayService.ACTION_STOP);
            context.startService(intent);
        } catch (Throwable ignored) {
        }
    }

    /** 保存模板/轮询设置后让运行中的服务立即重读配置套用；未运行则无操作。 */
    @JavascriptInterface
    public void refresh() {
        if (!UnicomOverlayService.isRunning()) return;
        try {
            Intent intent = new Intent(context, UnicomOverlayService.class);
            intent.setAction(UnicomOverlayService.ACTION_REFRESH);
            context.startService(intent);
        } catch (Throwable ignored) {
        }
    }

    /** WebView 的 navigator.clipboard.readText() 无权限，剪贴板读写走原生桥。 */
    @JavascriptInterface
    public String readClipboard() {
        try {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return "";
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return "";
            CharSequence text = clip.getItemAt(0).coerceToText(context);
            return text == null ? "" : text.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    @JavascriptInterface
    public boolean writeClipboard(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) return false;
            cm.setPrimaryClip(ClipData.newPlainText("Mihomo Proxy", text == null ? "" : text));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @JavascriptInterface
    public boolean running() {
        return UnicomOverlayService.isRunning();
    }
}
