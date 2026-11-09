package dev.fitnav.bridge;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import java.util.Collections;

/**
 * Keeps the default display compositing at minimum panel brightness so Maps PiP remains
 * capturable. This deliberately does not lock the phone: Android stops MediaProjection on lock.
 */
public final class DarkCaptureActivity extends Activity {
    private boolean stoppingCapture;
    private boolean resumed;
    private SharedPreferences bridgePrefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener captureListener = (prefs, key) -> {
        if ("mirror_running".equals(key)) {
            updateTouchLock();
            if (!prefs.getBoolean("mirror_running", false)) finish();
        }
    };
    private static final int IMMERSIVE_FLAGS =
            View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        bridgePrefs = getSharedPreferences("bridge", MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.screenBrightness = 0.0f;
        attributes.buttonBrightness = 0.0f;
        getWindow().setAttributes(attributes);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> { });
        }
        hideSystemUi();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setKeepScreenOn(true);
        if (Build.VERSION.SDK_INT >= 29) {
            root.addOnLayoutChangeListener((view, left, top, right, bottom,
                                            oldLeft, oldTop, oldRight, oldBottom) ->
                    view.setSystemGestureExclusionRects(Collections.singletonList(
                            new Rect(0, 0, view.getWidth(), view.getHeight()))));
        }
        TextView escape = new TextView(this);
        escape.setText("Press Volume Up to stop capture");
        escape.setTextColor(Color.rgb(3, 3, 3));
        escape.setTextSize(12);
        escape.setGravity(Gravity.CENTER);
        escape.setPadding(24, 24, 24, 24);
        escape.setClickable(false);
        escape.setLongClickable(false);
        FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 180, Gravity.BOTTOM);
        root.addView(escape, layout);
        setContentView(root);
        Toast.makeText(this, bridgePrefs.getBoolean(CaptureTouchLockService.PREF_ENABLED, false)
                        && CaptureTouchLockService.isConnected()
                        ? "Touch locked · Volume Up stops capture" : "Dark capture active · Volume Up stops capture",
                Toast.LENGTH_LONG).show();
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(IMMERSIVE_FLAGS);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        return true;
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        bridgePrefs.registerOnSharedPreferenceChangeListener(captureListener);
        if (!bridgePrefs.getBoolean("mirror_running", false)) finish();
        updateTouchLock();
    }

    @Override protected void onPause() {
        resumed = false;
        updateTouchLock();
        bridgePrefs.unregisterOnSharedPreferenceChangeListener(captureListener);
        super.onPause();
    }

    private void updateTouchLock() {
        CaptureTouchLockService.setCaptureViewFocused(resumed && hasWindowFocus()
                && bridgePrefs.getBoolean("mirror_running", false)
                && bridgePrefs.getBoolean(CaptureTouchLockService.PREF_ENABLED, false));
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
        updateTouchLock();
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            stopCaptureAndFinish();
            return true;
        }
        return true;
    }

    private void stopCaptureAndFinish() {
        if (stoppingCapture) return;
        stoppingCapture = true;
        startService(new android.content.Intent(this, MediaProjectionService.class)
                .setAction(MediaProjectionService.ACTION_STOP));
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putBoolean("mirror_running", false)
                .putString("mirror_status", "Minimap capture stopped with Volume Up")
                .apply();
        Toast.makeText(this, "Minimap capture stopped", Toast.LENGTH_SHORT).show();
        finish();
    }

    @Override public boolean onKeyUp(int keyCode, KeyEvent event) {
        return true;
    }
}
