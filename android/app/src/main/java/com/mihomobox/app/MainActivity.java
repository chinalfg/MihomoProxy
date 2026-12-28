package com.mihomobox.app;

import android.app.Activity;
import android.content.ComponentCallbacks2;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.net.VpnService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebViewClient;

import android.widget.Toast;

import mobilebox.Mobilebox;

public class MainActivity extends Activity {
    private static final int VPN_REQUEST = 1001;
    private static final int FILE_CHOOSER = 1002;
    // 后台超过这个时长回前台就做一次页面自检：渲染进程常在这段时间被系统回收
    private static final long LONG_BACKGROUND_MS = 5_000;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;
    private boolean backCallbackRegistered = false;
    private long pausedAtMs = 0;
    private int loadRetryCount = 0;
    private long lastRenderGoneMs = 0;
    private int renderGoneStreak = 0;
    private int healthSeq = 0;
    private int loadSeq = 0;
    private int frozenStreak = 0;
    private int probeTimeoutStreak = 0;
    private boolean destroyed = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().getDecorView().setSystemUiVisibility(
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            | android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            | android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        webView = buildWebView();
        setContentView(webView);
        loadHome(webView);

        requestVpnPermission();
        // 设置 → 常规：从最近任务中隐藏 / 自动运行
        AppSettingsBridge.applyHideRecents(this,
                AppGeneralStore.get(this, AppGeneralStore.KEY_HIDE_RECENTS));
        maybeAutoRun();
    }

    private WebView buildWebView() {
        WebView view = new WebView(this);
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        // Ignore the system font scale so the layout keeps its designed proportions.
        settings.setTextZoom(100);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        view.addJavascriptInterface(new OverlayBridge(this), "OverlayBridge");
        view.addJavascriptInterface(new PerAppBridge(this), "PerAppBridge");
        view.addJavascriptInterface(new AppSettingsBridge(this), "AppSettingsBridge");
        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                Uri url = request.getUrl();
                // 只放行本机 UI，外链走系统浏览器：否则外链页困在 WebView 里
                // 还能用 JS 桥，返回键又退不出来只能杀进程。
                if (url != null && "127.0.0.1".equals(url.getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, url));
                } catch (Throwable ignored) {
                }
                return true;
            }

            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
                // 后台久了渲染进程被系统回收是常态：原地重建 WebView 重新加载，
                // 不能 finish 逼用户杀了重开。短时间反复被杀才延迟重建防死循环。
                Log.w(MihomoBoxApp.TAG, "webview render process gone, rebuilding");
                long now = System.currentTimeMillis();
                renderGoneStreak = (now - lastRenderGoneMs < 60_000) ? renderGoneStreak + 1 : 1;
                lastRenderGoneMs = now;
                long delay = renderGoneStreak > 3 ? 3_000 : 0;
                mainHandler.postDelayed(() -> rebuildWebView(), delay);
                return true;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                loadSeq++;
                // 加载完成不等于画出来了：JS 崩了 DOM 是空的也会走这里。
                // 延迟探一次，空页自动重载（次数与主框架失败共用上限防死循环）。
                mainHandler.postDelayed(() -> {
                    if (!destroyed && webView == v) checkPageAlive(true);
                }, 2_500);
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest request, WebResourceError error) {
                if (request == null || !request.isForMainFrame()) return;
                // 主框架加载失败别只弹提示留白页：本地服务可能还在恢复，自动重试
                if (loadRetryCount < 6) {
                    loadRetryCount++;
                    long delay = Math.min(1_500L * loadRetryCount, 6_000L);
                    Log.w(MihomoBoxApp.TAG, "main frame load failed, retry " + loadRetryCount);
                    mainHandler.postDelayed(() -> {
                        if (!destroyed && webView != null) loadHome(webView);
                    }, delay);
                } else {
                    Toast.makeText(MainActivity.this, "本地服务未就绪，请重开应用", Toast.LENGTH_LONG).show();
                }
            }
        });
        view.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Throwable ignored) {
            }
        });
        view.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                    filePathCallback = null;
                }
                filePathCallback = callback;
                Intent intent = null;
                try {
                    intent = params != null ? params.createIntent() : null;
                } catch (Throwable ignored) {
                }
                if (intent == null) {
                    intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.setType("*/*");
                }
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                try {
                    startActivityForResult(Intent.createChooser(intent, "选择文件"), FILE_CHOOSER);
                } catch (Throwable t) {
                    Log.e(MihomoBoxApp.TAG, "file chooser failed", t);
                    filePathCallback = null;
                    callback.onReceiveValue(null);
                    return false;
                }
                return true;
            }
        });
        view.setBackgroundColor(Color.parseColor("#EEF0F5"));
        return view;
    }

    private void loadHome(WebView view) {
        if (!MihomoBoxApp.initOk) {
            // init 失败时端口可能是别人占的，绝不能盲目加载并给它 JS 桥
            view.loadDataWithBaseURL(null,
                    "<html><body style='font-family:sans-serif;padding:24px'>"
                    + "<h3>初始化失败</h3><p>" + MihomoBoxApp.initError + "</p>"
                    + "<p>请杀掉应用后重开；仍失败请查看日志。</p></body></html>",
                    "text/html", "utf-8", null);
            return;
        }
        try {
            long port = Mobilebox.port();
            final int seq = ++loadSeq;
            view.loadUrl("http://127.0.0.1:" + port + "/");
            // 本地服务挂住不回时 onReceivedError 不触发，会一直白屏：
            // 10 秒没 onPageFinished 就重试（上限同主框架失败）。
            mainHandler.postDelayed(() -> {
                if (destroyed || webView != view || seq != loadSeq) return;
                if (loadRetryCount < 6) {
                    loadRetryCount++;
                    Log.w(MihomoBoxApp.TAG, "main frame load timeout, retry " + loadRetryCount);
                    loadHome(view);
                }
            }, 10_000);
        } catch (Throwable t) {
            Log.e(MihomoBoxApp.TAG, "load url failed", t);
            Toast.makeText(this, "初始化失败: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // 渲染进程已死时旧 WebView 不能再用：销毁后原地换一个新的重新加载
    private void rebuildWebView() {
        if (destroyed || isFinishing()) return;
        WebView old = webView;
        webView = buildWebView();
        setContentView(webView);
        loadHome(webView);
        if (old != null) {
            try {
                old.stopLoading();
                old.removeJavascriptInterface("OverlayBridge");
                old.removeJavascriptInterface("PerAppBridge");
                old.removeJavascriptInterface("AppSettingsBridge");
                ViewGroup parent = (ViewGroup) old.getParent();
                if (parent != null) parent.removeView(old);
            } catch (Throwable ignored) {
            }
            try { old.destroy(); } catch (Throwable ignored) { }
        }
    }

    // 长时间后台后回前台自检：探 JS 是否还活着、DOM 是否还在。
    // 探针无响应（渲染进程冻结/已死）就重建，DOM 空了就重载，
    // 都正常则强制重绘一帧（部分机型回前台合成层不刷新会白屏但 DOM 还在）。
    private void checkPageAlive() { checkPageAlive(false); }

    private void checkPageAlive(boolean blankOnly) {
        if (destroyed || webView == null || !MihomoBoxApp.initOk) return;
        final int seq = ++healthSeq;
        final boolean[] answered = {false};
        final WebView view = webView;
        try {
            view.evaluateJavascript(
                "(function(){try{var v=document.getElementById('view');"
                + "var t=document.getElementById('tabbar');"
                + "return JSON.stringify({v:v?v.innerHTML.length:0,t:t?t.innerHTML.length:0,"
                + "b:document.body?document.body.innerText.trim().length:0,"
                + "vh:v?v.offsetHeight:0,iw:window.innerWidth,ih:window.innerHeight,"
                + "r:document.readyState,h:window.__mbHeartbeat?Date.now()-window.__mbHeartbeat:-1});"
                + "}catch(e){return 'err';}})()",
                value -> {
                    if (seq != healthSeq || destroyed || webView != view) return;
                    answered[0] = true;
                    probeTimeoutStreak = 0;
                    String flat = value == null ? "" : value.replace("\\", "");
                    if (flat.contains("\"r\":\"loading\"") || flat.contains("\"r\":\"interactive\"")) {
                        // 还在加载就别判白屏重载，1.5 秒后再探一次
                        mainHandler.postDelayed(() -> {
                            if (!destroyed && webView == view) checkPageAlive();
                        }, 1_500);
                        return;
                    }
                    boolean blank = value == null || "null".equals(value) || "\"err\"".equals(value)
                            || flat.contains("\"v\":0") || flat.contains("\"t\":0")
                            || flat.contains("\"b\":0") || flat.contains("\"vh\":0")
                            || flat.contains("\"iw\":0") || flat.contains("\"ih\":0");
                    // 心跳停了说明页面定时器被冻住（evaluate 还能回），重载恢复
                    boolean frozen = false;
                    try {
                        int hi = flat.indexOf("\"h\":");
                        if (hi >= 0) {
                            int hj = hi + 4;
                            while (hj < flat.length() && "-0123456789".indexOf(flat.charAt(hj)) >= 0) hj++;
                            long age = Long.parseLong(flat.substring(hi + 4, hj));
                            frozen = !blankOnly && age > 5_000;
                        }
                    } catch (Throwable ignored) {
                    }
                    if (frozen && !blank && frozenStreak == 0) {
                        // 回前台头一秒心跳可能还没 tick，先复探一次防误重载
                        frozenStreak = 1;
                        mainHandler.postDelayed(() -> {
                            if (!destroyed && webView == view) checkPageAlive();
                        }, 1_500);
                        return;
                    }
                    if (blank || frozen) {
                        if (loadRetryCount < 6) {
                            loadRetryCount++;
                            Log.w(MihomoBoxApp.TAG, "page blank/frozen, reloading "
                                    + loadRetryCount + ": " + value);
                            loadHome(view);
                        } else {
                            // 重试耗尽不能就此白屏到杀进程：换新 WebView，
                            // 预算清零，下次回前台还有完整恢复机会。
                            Log.w(MihomoBoxApp.TAG, "page blank/frozen, rebuilding: " + value);
                            loadRetryCount = 0;
                            frozenStreak = 0;
                            rebuildWebView();
                        }
                    } else {
                        frozenStreak = 0;
                        loadRetryCount = 0;
                        forceRepaint(view);
                    }
                });
        } catch (Throwable t) {
            Log.w(MihomoBoxApp.TAG, "page probe failed, rebuilding", t);
            rebuildWebView();
            return;
        }
        mainHandler.postDelayed(() -> {
            if (seq == healthSeq && !answered[0] && !destroyed && webView == view) {
                if (probeTimeoutStreak == 0) {
                    // JS 正忙时回调也会迟到，先复探一次防误杀健康页面
                    probeTimeoutStreak = 1;
                    checkPageAlive(blankOnly);
                } else {
                    probeTimeoutStreak = 0;
                    Log.w(MihomoBoxApp.TAG, "page probe timeout, rebuilding");
                    rebuildWebView();
                }
            }
        }, 3_000);
    }

    private void forceRepaint(WebView view) {
        try {
            // 不切 layer type：部分机型 WebView 切硬件层会把画面切没。
            view.requestLayout();
            view.invalidate();
            view.postInvalidateOnAnimation();
            view.scrollBy(0, 1);
            view.scrollBy(0, -1);
            view.evaluateJavascript(
                "window.dispatchEvent(new Event('resize'));"
                + "window.dispatchEvent(new Event('mb-resume'))", null);
        } catch (Throwable ignored) {
        }
    }

    private void maybeAutoRun() {
        if (!AppGeneralStore.get(this, AppGeneralStore.KEY_AUTO_RUN)) return;
        new Thread(() -> {
            try {
                if (mobilebox.Mobilebox.running()) return;
                // VPN 权限没授予时 startVPN 会抛错记日志，授权弹窗已在前面弹
                new VpnController(getApplication()).startVPN();
            } catch (Throwable t) {
                Log.e(MihomoBoxApp.TAG, "自动运行启动失败", t);
            }
        }, "auto-run").start();
    }

    private void onBack() {
        // 退出时最小化开：退后台；关：关闭界面（VPN 服务照常运行）
        if (AppGeneralStore.get(this, AppGeneralStore.KEY_MINIMIZE)) {
            moveTaskToBack(true);
        } else {
            finish();
        }
    }

    private void requestVpnPermission() {
        // 通知权限（Android 13+）：不申请前台服务通知不显示
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1003);
            }
        } catch (Throwable ignored) {
        }
        // eBPF/TProxy 不建 VPN，不弹 VPN 授权
        if (!TakeoverModeStore.MODE_TUN.equals(TakeoverModeStore.getMode(this))) return;
        try {
            Intent intent = VpnService.prepare(this);
            if (intent != null) {
                startActivityForResult(intent, VPN_REQUEST);
            }
        } catch (Throwable t) {
            Log.e(MihomoBoxApp.TAG, "prepare vpn failed", t);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_CHOOSER) {
            if (filePathCallback != null) {
                Uri[] result = null;
                if (resultCode == RESULT_OK && data != null) {
                    if (data.getData() != null) {
                        result = new Uri[]{data.getData()};
                    } else if (data.getClipData() != null && data.getClipData().getItemCount() > 0) {
                        // 部分文件管理器单选也只回 ClipData
                        result = new Uri[]{data.getClipData().getItemAt(0).getUri()};
                    }
                }
                filePathCallback.onReceiveValue(result);
                filePathCallback = null;
            }
            return;
        }
        if (requestCode == VPN_REQUEST) {
            if (resultCode == RESULT_OK) {
                VpnController.log("info", "VPN 权限已授予");
            } else {
                VpnController.log("warning", "用户拒绝了 VPN 权限");
                Toast.makeText(this, "未授予 VPN 权限，无法建立连接", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    public void onBackPressed() {
        onBack();
    }

    @Override
    protected void onPause() {
        super.onPause();
        pausedAtMs = System.currentTimeMillis();
        // 不调 webView.onPause()：它会冻 JS 定时器并丢弃渲染图块，
        // 回前台合成层不刷新就是白屏/点不动。页面轮询已按
        // document.hidden 自行停，地球 rAF 后台自动停，不费电。
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            try { webView.onResume(); } catch (Throwable ignored) { }
        }
        // targetSdk 36 预测性返回：onBackPressed 不再派发，注册回调保持退后台行为
        if (!backCallbackRegistered && android.os.Build.VERSION.SDK_INT >= 33) {
            try {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                        this::onBack);
                backCallbackRegistered = true;
            } catch (Throwable ignored) {
            }
        }
        long awayMs = pausedAtMs > 0 ? System.currentTimeMillis() - pausedAtMs : 0;
        if (awayMs > LONG_BACKGROUND_MS) {
            // 每次回前台都是新一轮恢复：重试预算清零，不跨次累积耗尽
            loadRetryCount = 0;
            frozenStreak = 0;
            if (webView != null) forceRepaint(webView);
            // 等渲染进程恢复一拍再探，太早探会误判；再补探一次兜底
            mainHandler.postDelayed(this::checkPageAlive, 700);
            mainHandler.postDelayed(this::checkPageAlive, 2_500);
        }
        pausedAtMs = 0;
    }

    @Override
    protected void onStop() {
        super.onStop();
        // 不在这里做全量 GC/归还内存：每次退后台都停顿时长不定，还会让切回时
        // Go 堆重新向系统申请页面，表现为切回卡顿。真正的内存压力由下面
        // onTrimMemory(TRIM_MEMORY_UI_HIDDEN 及以上) 触发释放。
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // UI_HIDDEN 每次退后台都触发，全量 GC+归还页会让回前台卡顿/白屏，
        // 只在真内存压力（MODERATE 及以上）才释放。
        if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
            releaseCoreMemory();
        }
    }

    private void releaseCoreMemory() {
        try {
            Mobilebox.releaseMemory();
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        healthSeq++;
        mainHandler.removeCallbacksAndMessages(null);
        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.removeJavascriptInterface("OverlayBridge");
                webView.removeJavascriptInterface("PerAppBridge");
                webView.removeJavascriptInterface("AppSettingsBridge");
                ViewGroup parent = (ViewGroup) webView.getParent();
                if (parent != null) parent.removeView(webView);
            } catch (Throwable ignored) {
            }
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
