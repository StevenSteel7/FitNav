package dev.fitnav.bridge;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;

import java.lang.ref.WeakReference;

public final class CaptureTouchLockService extends AccessibilityService {
    static final String PREF_ENABLED = "capture_touch_lock_enabled";

    private static WeakReference<CaptureTouchLockService> connection = new WeakReference<>(null);
    private static boolean captureViewFocused;
    private View shield;

    static boolean hasAccessibilityAccess(Context context) {
        AccessibilityManager manager = context.getSystemService(AccessibilityManager.class);
        for (AccessibilityServiceInfo service : manager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            android.content.pm.ServiceInfo info = service.getResolveInfo().serviceInfo;
            if (context.getPackageName().equals(info.packageName)
                    && CaptureTouchLockService.class.getName().equals(info.name)) return true;
        }
        return false;
    }

    static boolean isConnected() {
        return connection.get() != null;
    }

    static void setCaptureViewFocused(boolean focused) {
        captureViewFocused = focused;
        CaptureTouchLockService service = connection.get();
        if (service != null) service.updateShield();
    }

    @Override protected void onServiceConnected() {
        connection = new WeakReference<>(this);
        updateShield();
    }

    private void updateShield() {
        if (!captureViewFocused) {
            removeShield();
            return;
        }
        if (shield != null) return;

        // A transparent, non-focusable accessibility window sits above Maps PiP.
        // It consumes touches while the capture activity retains the volume keys.
        View inputShield = new View(this);
        inputShield.setClickable(true);
        inputShield.setBackgroundColor(Color.TRANSPARENT);
        inputShield.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.setTitle("Fit Nav capture touch lock");
        if (Build.VERSION.SDK_INT >= 30) params.setFitInsetsTypes(0);
        try {
            getSystemService(WindowManager.class).addView(inputShield, params);
            shield = inputShield;
        } catch (WindowManager.BadTokenException e) {
            Log.w("FitNavTouchLock", "Could not attach capture touch lock", e);
        }
    }

    private void removeShield() {
        if (shield == null) return;
        getSystemService(WindowManager.class).removeViewImmediate(shield);
        shield = null;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override public void onInterrupt() {}

    @Override public void onDestroy() {
        removeShield();
        if (connection.get() == this) connection.clear();
        super.onDestroy();
    }
}
