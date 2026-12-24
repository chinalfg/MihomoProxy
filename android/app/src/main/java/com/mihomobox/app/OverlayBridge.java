package com.mihomobox.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.webkit.JavascriptInterface;

/**
 * JS bridge exposed to the WebView so the flow-monitor page can start/stop the
 * floating window and request the overlay permission.
 */
public class OverlayBridge {
    private final Context context;

    public OverlayBridge(Context context) {
        this.context = context;
    }

    @JavascriptInterface
    public boolean hasPermission() {
        try {
            return Settings.canDrawOverlays(context);
        } catch (Throwable t) {
            return false;
        }
    }

    @JavascriptInterface
    public void openPermission() {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable ignored) {
        }
    }

    @JavascriptInterface
    public boolean start() {
        try {
            if (!Settings.canDrawOverlays(context)) {
                return false;
            }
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
