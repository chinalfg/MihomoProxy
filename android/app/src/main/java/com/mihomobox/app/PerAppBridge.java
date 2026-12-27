package com.mihomobox.app;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * JS bridge exposed to the WebView so the web shell's 设置 → 分应用代理
 * reads/writes the same PerAppProxyStore (SharedPreferences) the native
 * page uses. MihomoVpnService applies mode + packages when building the
 * TUN, so changes take effect after a VPN/core restart.
 */
public class PerAppBridge {
    private final Context context;

    public PerAppBridge(Context context) {
        this.context = context;
    }

    /** {"mode":"all|allow|deny","packages":["com.example", ...]} */
    @JavascriptInterface
    public String getConfig() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("mode", PerAppProxyStore.getMode(context));
            JSONArray pkgs = new JSONArray();
            List<String> sorted = new ArrayList<>(PerAppProxyStore.getPackages(context));
            Collections.sort(sorted);
            for (String p : sorted) pkgs.put(p);
            obj.put("packages", pkgs);
            return obj.toString();
        } catch (Throwable t) {
            return "{\"mode\":\"all\",\"packages\":[]}";
        }
    }

    @JavascriptInterface
    public boolean setMode(String mode) {
        try {
            if (!PerAppProxyStore.MODE_ALL.equals(mode)
                    && !PerAppProxyStore.MODE_ALLOW.equals(mode)
                    && !PerAppProxyStore.MODE_DENY.equals(mode)) {
                return false;
            }
            PerAppProxyStore.setMode(context, mode);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** packagesJson: JSON array string of package names. */
    @JavascriptInterface
    public boolean setPackages(String packagesJson) {
        try {
            JSONArray arr = new JSONArray(packagesJson == null ? "[]" : packagesJson);
            Set<String> pkgs = new HashSet<>();
            for (int i = 0; i < arr.length(); i++) {
                String p = arr.optString(i, "").trim();
                if (!p.isEmpty()) pkgs.add(p);
            }
            PerAppProxyStore.setPackages(context, pkgs);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** [{"label":"微信","pkg":"com.tencent.mm","system":false}, ...] 不含图标，图标走 getIcon 按需取。 */
    @JavascriptInterface
    public String listApps() {
        try {
            PackageManager pm = context.getPackageManager();
            String self = context.getPackageName();
            JSONArray out = new JSONArray();
            List<ApplicationInfo> infos = pm.getInstalledApplications(0);
            // label 预取一遍缓存：排序比较器里反复取 label 是数千次 PackageManager 调用
            java.util.Map<String, String> labels = new java.util.HashMap<>();
            for (ApplicationInfo info : infos) labels.put(info.packageName, labelOf(pm, info));
            // 非系统应用在前，再按名称排，和原生页一致。
            Collections.sort(infos, (a, b) -> {
                boolean as = (a.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                boolean bs = (b.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                if (as != bs) return as ? 1 : -1;
                return labels.getOrDefault(a.packageName, a.packageName)
                        .compareToIgnoreCase(labels.getOrDefault(b.packageName, b.packageName));
            });
            for (ApplicationInfo info : infos) {
                if (self.equals(info.packageName)) continue;
                JSONObject obj = new JSONObject();
                obj.put("label", labels.getOrDefault(info.packageName, info.packageName));
                obj.put("pkg", info.packageName);
                obj.put("system", (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0);
                out.put(obj);
            }
            return out.toString();
        } catch (Throwable t) {
            return "[]";
        }
    }

    /** 单个应用图标，data:image/png;base64,...；取不到返回空串，JS 显示首字占位。 */
    @JavascriptInterface
    public String getIcon(String pkg) {
        try {
            if (pkg == null || pkg.isEmpty()) return "";
            PackageManager pm = context.getPackageManager();
            Drawable d = pm.getApplicationIcon(pkg);
            Bitmap bmp;
            if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null) {
                bmp = Bitmap.createScaledBitmap(((BitmapDrawable) d).getBitmap(), 72, 72, true);
            } else {
                bmp = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bmp);
                d.setBounds(0, 0, 72, 72);
                d.draw(canvas);
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bos);
            return "data:image/png;base64,"
                    + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable t) {
            return "";
        }
    }

    private static String labelOf(PackageManager pm, ApplicationInfo info) {
        try {
            CharSequence label = pm.getApplicationLabel(info);
            return label == null ? info.packageName : label.toString();
        } catch (Throwable t) {
            return info.packageName;
        }
    }
}
