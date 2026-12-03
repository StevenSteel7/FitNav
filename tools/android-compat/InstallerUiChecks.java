package dev.fitnav.bridge;

import android.Manifest;
import android.app.Activity;
import android.app.Instrumentation;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Emulator-only regression: install feedback must preserve the open setup screen. */
public final class InstallerUiChecks extends Instrumentation {
    private MainActivity main;
    private ScrollView screen;
    private Button install;
    private int scrollY;

    public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }
    public void onStart() {
        Bundle result = new Bundle();
        try {
            getUiAutomation().grantRuntimePermission("dev.fitnav.bridge", Manifest.permission.BLUETOOTH_CONNECT);
            BluetoothAdapter adapter = getTargetContext().getSystemService(BluetoothManager.class).getAdapter();
            check(adapter == null || adapter.getBondedDevices().isEmpty(), "Requires an emulator without paired devices");
            getTargetContext().getSharedPreferences("bridge", 0).edit().clear()
                    .putBoolean("notification_access_intro_seen", true).commit();
            main = (MainActivity) startActivitySync(new Intent(getTargetContext(), MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            waitForIdleSync();
            runOnMainSync(() -> {
                screen = (ScrollView) get("screen");
                ((Button) find(screen, "Show setup")).performClick();
            });
            waitForIdleSync();
            runOnMainSync(() -> screen.fullScroll(View.FOCUS_DOWN));
            waitForIdleSync();
            SystemClock.sleep(250);
            runOnMainSync(() -> {
                scrollY = screen.getScrollY();
                check(scrollY > 0, "Setup should be scrolled into view");
                install = (Button) find(screen, "Install/repair Fit Nav on band");
                install.performClick();
                check(!install.isEnabled(), "Install should disable duplicate taps immediately");
                check("Installing Fit Nav on band…".contentEquals(install.getText()), "Missing busy label");
                stable();
            });
            long deadline = SystemClock.elapsedRealtime() + 15000;
            while ((Boolean) get("installingNativeApp") && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50);
            waitForIdleSync();
            runOnMainSync(() -> {
                check(!(Boolean) get("installingNativeApp"), "Installer did not finish");
                check(((String) get("installerStatus")).startsWith("Install failed:"), "Expected no-band error");
                check(install.isEnabled(), "Install should allow retry after failure");
                stable();
            });
            // Exercise all remaining progress/outcome layouts without a band transfer.
            for (String status : new String[] {"Checking the Apps list…", "Writing and verifying Fit Nav (.f3a)…",
                    "Updating and verifying the Apps list…", "Installed and verified in Apps (.f3a)"}) {
                runOnMainSync(() -> {
                    set("installerStatus", status);
                    set("installingNativeApp", !status.startsWith("Installed"));
                    try {
                        Method update = MainActivity.class.getDeclaredMethod("updateInstallerControls");
                        update.setAccessible(true); update.invoke(main);
                    } catch (Exception error) { throw new AssertionError(error); }
                    check(status.contentEquals(((TextView) get("installerDetail")).getText()), "Status did not update");
                    stable();
                });
                waitForIdleSync();
                runOnMainSync(this::stable);
            }
            result.putString("success", "true");
            result.putString("stream", "PASS: actual install tap, busy state and no-band failure preserve screen, button, expanded setup and scroll; progress and success layouts remain in place\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("success", "false");
            result.putString("stream", android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED, result);
        }
    }
    private void stable() {
        check(get("screen") == screen, "Install rebuilt the screen");
        check(get("installButton") == install && install.isAttachedToWindow(), "Install replaced the button");
        check((Boolean) get("toolsExpanded") && find(screen, "Hide setup") != null, "Setup closed or reopened");
        check(screen.getScrollY() == scrollY, "Install changed scroll position");
    }
    private Object get(String name) {
        try { Field field = MainActivity.class.getDeclaredField(name); field.setAccessible(true); return field.get(main); }
        catch (Exception error) { throw new AssertionError(error); }
    }
    private void set(String name, Object value) {
        try { Field field = MainActivity.class.getDeclaredField(name); field.setAccessible(true); field.set(main, value); }
        catch (Exception error) { throw new AssertionError(error); }
    }
    private View find(View view, String value) {
        if (view instanceof TextView && value.contentEquals(((TextView) view).getText())) return view;
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            View found = find(((ViewGroup) view).getChildAt(i), value); if (found != null) return found;
        }
        return null;
    }
    private void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
