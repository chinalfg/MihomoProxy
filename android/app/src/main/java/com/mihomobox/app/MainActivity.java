package com.mihomobox.app;

import android.app.Activity;
import android.content.ComponentCallbacks2;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.net.VpnService;
import android.os.Bundle;
import android.util.Log;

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
    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;
    private boolean backCallbackRegistered = false;
    private static int renderGoneCount = 0;
    private int pageCheckSeq = 0;
    private Runnable pageCheckTimeout = null;
    private boolean wentBackground = false;
    private long lastReloadAt = 0;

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

        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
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
        webView.addJavascriptInterface(new OverlayBridge(this), "OverlayBridge");
        webView.addJavascriptInterface(new PerAppBridge(this), "PerAppBridge");
        webView.addJavascriptInterface(new AppSettingsBridge(this), "AppSettingsBridge");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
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
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // 渲染进程被杀时重建页面，别让整个 App 跟着崩；但只能重建一次，
                // 反复被杀时无限 recreate 会把 App 卡死成死机样。
                if (++renderGoneCount > 1) {
                    Toast.makeText(MainActivity.this, "页面渲染失败，请杀掉应用重开", Toast.LENGTH_LONG).show();
                    finish();
                    return true;
                }
                Toast.makeText(MainActivity.this, "页面已恢复", Toast.LENGTH_SHORT).show();
                recreate();
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    Toast.makeText(MainActivity.this, "本地服务未就绪，请重开应用", Toast.LENGTH_LONG).show();
                }
            }
        });
        webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Throwable ignored) {
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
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
        webView.setBackgroundColor(Color.parseColor("#EEF0F5"));

        if (!MihomoBoxApp.initOk) {
            // init 失败时端口可能是别人占的，绝不能盲目加载并给它 JS 桥
            webView.loadDataWithBaseURL(null,
                    "<html><body style='font-family:sans-serif;padding:24px'>"
                    + "<h3>初始化失败</h3><p>" + MihomoBoxApp.initError + "</p>"
                    + "<p>请杀掉应用后重开；仍失败请查看日志。</p></body></html>",
                    "text/html", "utf-8", null);
            return;
        }
        try {
            long port = Mobilebox.port();
            webView.loadUrl("http://127.0.0.1:" + port + "/");
        } catch (Throwable t) {
            Log.e(MihomoBoxApp.TAG, "load url failed", t);
            Toast.makeText(this, "初始化失败: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }

        requestVpnPermission();
        // 设置 → 常规：从最近任务中隐藏 / 自动运行
        AppSettingsBridge.applyHideRecents(this,
                AppGeneralStore.get(this, AppGeneralStore.KEY_HIDE_RECENTS));
        maybeAutoRun();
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

    // targetSdk 36 预测性返回：onBackPressed 不再派发，注册回调保持退后台行为
    @Override
    protected void onResume() {
        super.onResume();
        if (!backCallbackRegistered && android.os.Build.VERSION.SDK_INT >= 33) {
            try {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                        this::onBack);
                backCallbackRegistered = true;
            } catch (Throwable ignored) {
            }
        }
        // 仅在从后台切回时检查；首次启动页面还在加载，探测会误判并触发二次加载
        if (wentBackground) {
            wentBackground = false;
            ensurePageAlive();
        }
    }

    /**
     * 「退出时最小化」走 moveTaskToBack，Activity 留在后台但 WebView 的渲染内容
     * 可能被系统回收（最近任务里只剩浅色背景）。页面原本只在 onCreate 加载一次，
     * 切回来就会一直白屏。这里用轻量 DOM 探针确认页面还在，否则重载本机首页。
     */
    private void ensurePageAlive() {
        if (!MihomoBoxApp.initOk || webView == null) return;
        final WebView wv = webView;
        final String target;
        try {
            target = "http://127.0.0.1:" + Mobilebox.port() + "/";
        } catch (Throwable t) {
            return;
        }
        // 页面还在加载（授权弹窗返回、首次打开等）时不要探测或重载，免得白屏翻倍
        try {
            if (wv.getProgress() < 100) return;
        } catch (Throwable ignored) {
        }
        String cur = null;
        try {
            cur = wv.getUrl();
        } catch (Throwable ignored) {
        }
        if (cur == null || !cur.startsWith(target)) {
            reloadPage(wv, target);
            return;
        }
        final int seq = ++pageCheckSeq;
        if (pageCheckTimeout != null) wv.removeCallbacks(pageCheckTimeout);
        // 渲染进程已冻结时 evaluateJavascript 可能永不回调，超时兜底同样重载
        pageCheckTimeout = () -> {
            if (seq == pageCheckSeq && webView == wv) reloadPage(wv, target);
        };
        wv.postDelayed(pageCheckTimeout, 1200);
        wv.evaluateJavascript(
                "(function(){var v=document.getElementById('view'),t=document.getElementById('tabbar');"
                        + "return (v&&t&&t.children.length>0)?1:0;})()",
                value -> {
                    if (seq != pageCheckSeq || webView != wv) return;
                    wv.removeCallbacks(pageCheckTimeout);
                    pageCheckTimeout = null;
                    // 结果为 JSON 编码（字符串会带引号），去掉引号再比较
                    boolean alive = value != null && "1".equals(value.replace("\"", "").trim());
                    if (!alive) reloadPage(wv, target);
                });
    }

    private void reloadPage(WebView wv, String target) {
        try {
            if (wv.getProgress() < 100) return;
        } catch (Throwable ignored) {
            return;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastReloadAt < 3000) return;
        lastReloadAt = now;
        try {
            wv.loadUrl(target);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        wentBackground = true;
        // 不在这里做全量 GC/归还内存：每次退后台都停顿时长不定，还会让切回时
        // Go 堆重新向系统申请页面，表现为切回卡顿。真正的内存压力由下面
        // onTrimMemory(TRIM_MEMORY_UI_HIDDEN 及以上) 触发释放。
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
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
        pageCheckSeq++;
        if (pageCheckTimeout != null) {
            if (webView != null) webView.removeCallbacks(pageCheckTimeout);
            pageCheckTimeout = null;
        }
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
                android.view.ViewGroup parent = (android.view.ViewGroup) webView.getParent();
                if (parent != null) parent.removeView(webView);
            } catch (Throwable ignored) {
            }
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
