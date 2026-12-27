package com.mihomobox.app;

import android.app.Application;
import android.util.Log;

import java.io.File;

import mobilebox.Mobilebox;

public class MihomoBoxApp extends Application {
    public static final String TAG = "MihomoBox";
    public static volatile boolean initOk = false;
    public static volatile String initError = "";

    @Override
    public void onCreate() {
        super.onCreate();
        File dir = new File(getFilesDir(), "box");
        try {
            Mobilebox.init(dir.getAbsolutePath());
            Mobilebox.setCallbacks(new VpnController(this));
            initOk = true;
            Log.i(TAG, "mobilebox server ready on port " + Mobilebox.port());
            OnDemandWatcher.refresh(this);
        } catch (Throwable t) {
            initError = String.valueOf(t.getMessage());
            Log.e(TAG, "mobilebox init failed", t);
        }
    }
}
