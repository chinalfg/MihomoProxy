package com.mihomobox.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.webkit.JavascriptInterface;

/**
 * JS bridge exposed to the WebView so the flow-monitor page can start/stop
 * the notification-only flow display. No floating window, no overlay
 * permission anymore; hasPermission/openPermission kept for compatibility.
 */
public class OverlayBridge {
    private final Context context;

    public OverlayBridge(Context context) {
        this.context = context;
    }

    @JavascriptInterface
    public boolean hasPermission() {
        return true; // 已无悬浮窗，不需要上层显示权限
    }

    @JavascriptInterface
    public void openPermission() {
        // 已无悬浮窗，无需跳转系统设置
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
