package com.mihomobox.app;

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

    @JavascriptInterface
    public boolean running() {
        return UnicomOverlayService.isRunning();
    }
}
