package dev.fitnav.bridge;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.app.NotificationManager;
import android.media.projection.MediaProjectionManager;
import android.media.projection.MediaProjectionConfig;
import android.content.ComponentName;
import android.content.ActivityNotFoundException;
import android.content.res.ColorStateList;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;


public final class MainActivity extends Activity {
    private static final int REQUEST_NOTIFICATIONS = 41;
    private static final int REQUEST_BLUETOOTH = 42;
    private static final int REQUEST_MINIMAP_CAPTURE = 44;
    private static final String PREF_INSTALLER_STATUS = "fitnav_installer_status";
    private static final String PREF_NOTIFICATION_INTRO_SEEN = "notification_access_intro_seen";
    private volatile boolean installingNativeApp;
    private volatile String installerStatus = "Not installed by this phone yet";
    private boolean waitingForScreenConsent;
    private FitNavColors colors;
    private Typeface regularFont;
    private Typeface semiboldFont;
    private Typeface boldFont;
    private ScrollView screen;
    private View minimapCard;
    private boolean minimapShortcutPending;
    private boolean toolsExpanded;
    private TextView bridgeInstruction;
    private TextView bridgeEta;
    private Button navigationAction;
    private Button restartCapture;
    private TextView navigationGuidance;
    private TextView installerLabel;
    private TextView installerDetail;
    private Button installButton;
    private Dialog notificationAccessDialog;
    private final SharedPreferences.OnSharedPreferenceChangeListener bridgeListener =
            (prefs, key) -> {
                if ("maps_bridge_instruction".equals(key) || "maps_bridge_eta".equals(key)
                        || "maps_bridge_active".equals(key)) runOnUiThread(this::updateBridgeCard);
                if ("mirror_running".equals(key)
                        || CaptureTouchLockService.PREF_ENABLED.equals(key)) runOnUiThread(this::render);
                else if (BridgeNotificationListener.PREF_NAVIGATION_DETECTED.equals(key)
                        || "listener_connected".equals(key)) {
                    runOnUiThread(this::updateNavigationControls);
                }
            };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        if (state != null) {
            toolsExpanded = state.getBoolean("tools_expanded");
            waitingForScreenConsent = state.getBoolean("waiting_for_screen_consent");
        }
        Typeface manrope = getResources().getFont(R.font.manrope);
        regularFont = Build.VERSION.SDK_INT >= 28 ? Typeface.create(manrope, 450, false) : manrope;
        semiboldFont = Build.VERSION.SDK_INT >= 28
                ? Typeface.create(manrope, 650, false) : Typeface.create(manrope, Typeface.BOLD);
        boldFont = Build.VERSION.SDK_INT >= 28
                ? Typeface.create(manrope, 800, false) : semiboldFont;
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.deleteNotificationChannel("fit_navigation_turns");
        notifications.deleteNotificationChannel("fitmap_capture_recovery");
        notifications.cancel(3905); // Replace the old separate recovery alert with Fit Nav Maps.
        android.content.SharedPreferences prefs = getSharedPreferences("bridge", MODE_PRIVATE);
        installerStatus = prefs.getString(PREF_INSTALLER_STATUS, installerStatus);
        render();
        handleCaptureShortcut(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleCaptureShortcut(intent);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("tools_expanded", toolsExpanded);
        state.putBoolean("waiting_for_screen_consent", waitingForScreenConsent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        getSharedPreferences("bridge", MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(bridgeListener);
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        if (!minimapShortcutPending) {
            if (!hasListenerAccess()
                    && !getSharedPreferences("bridge", MODE_PRIVATE)
                            .getBoolean(PREF_NOTIFICATION_INTRO_SEEN, false)
                    && !getSharedPreferences("bridge", MODE_PRIVATE)
                            .getBoolean("mirror_running", false)
                    && !waitingForScreenConsent) {
                requestNotificationAccess();
            }
            return;
        }

        ScrollView currentScreen = screen;
        View currentCard = minimapCard;
        currentScreen.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                currentScreen.getViewTreeObserver().removeOnPreDrawListener(this);
                if (screen == currentScreen && minimapShortcutPending) {
                    minimapShortcutPending = false;
                    currentScreen.scrollTo(0, currentCard.getTop());
                    currentScreen.post(() -> {
                        if (!getSharedPreferences("bridge", MODE_PRIVATE)
                                .getBoolean("mirror_running", false)) requestMinimapCapture();
                    });
                }
                return true;
            }
        });
    }

    @Override protected void onPause() {
        getSharedPreferences("bridge", MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(bridgeListener);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (notificationAccessDialog != null) notificationAccessDialog.dismiss();
        super.onDestroy();
    }

    private void render() {
        colors = FitNavColors.from(this);
        colors.applyWindow(this);
        int previousScroll = screen == null || minimapShortcutPending ? 0 : screen.getScrollY();
        ScrollView scroll = new ScrollView(this);
        screen = scroll;
        scroll.setBackgroundColor(colors.background);
        scroll.setFillViewport(true);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            }
            return insets;
        });
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(28), dp(20), dp(40));
        scroll.addView(root);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_launcher);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout identity = new LinearLayout(this);
        identity.setOrientation(LinearLayout.VERTICAL);
        identity.setPadding(dp(14), 0, 0, 0);
        TextView title = text(getString(R.string.app_name), 32, colors.onSurface);
        title.setTypeface(boldFont);
        identity.addView(title);
        identity.addView(text("Navigation for Galaxy Fit3", 14, colors.onSurfaceVariant));
        header.addView(identity, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        ImageView settings = new ImageView(this);
        settings.setImageResource(R.drawable.ic_settings);
        settings.setImageTintList(ColorStateList.valueOf(colors.primary));
        settings.setBackground(surface(colors.secondaryContainer, 16, colors.outline));
        settings.setPadding(dp(12), dp(12), dp(12), dp(12));
        settings.setContentDescription("Fit Nav settings");
        settings.setOnClickListener(v -> startActivity(new Intent(this, MapSettingsActivity.class)));
        settings.setFocusable(true);
        LinearLayout.LayoutParams settingsParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        settingsParams.setMarginStart(dp(8));
        header.addView(settings, settingsParams);
        root.addView(header, margin(0, 0, 0, 24));

        SharedPreferences bridgePrefs = getSharedPreferences("bridge", MODE_PRIVATE);
        boolean mirrorRunning = bridgePrefs.getBoolean("mirror_running", false);
        LinearLayout minimap = panel(root, "Google Maps minimap");
        minimapCard = minimap;
        TextView sharingStatus = text(mirrorRunning ? "Screen sharing on" : "Screen sharing off",
                12, mirrorRunning ? colors.ready : colors.onSurfaceVariant);
        sharingStatus.setTypeface(semiboldFont);
        sharingStatus.setPadding(dp(10), dp(5), dp(10), dp(5));
        sharingStatus.setBackground(surface(mirrorRunning ? colors.readyContainer : colors.secondaryContainer, 20, 0));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        statusParams.bottomMargin = dp(12);
        minimap.addView(sharingStatus, statusParams);
        navigationGuidance = text("", 14, colors.onSurfaceVariant);
        minimap.addView(navigationGuidance, margin(0, 0, 0, 8));
        if (!mirrorRunning) addTouchLockControl(minimap, bridgePrefs);
        navigationAction = primaryButton(mirrorRunning ? "Stop navigation" : "Start navigation",
                v -> {
                    if (getSharedPreferences("bridge", MODE_PRIVATE)
                            .getBoolean("mirror_running", false)) stopMinimapCapture();
                    else requestMinimapCapture();
                });
        minimap.addView(navigationAction);
        minimap.addView(button("Open Google Maps", v -> openGoogleMaps()));
        if (!mirrorRunning && !hasListenerAccess()) {
            minimap.addView(outlineButton("Enable notification access", v -> requestNotificationAccess()));
        }
        if (!mirrorRunning && !hasNotificationPermission()) {
            minimap.addView(outlineButton("Allow notifications", v -> requestNotificationPermission()));
        }
        if (!mirrorRunning && !NativeNavSender.hasPermission(this)) {
            minimap.addView(outlineButton("Allow Nearby devices", v -> requestBluetoothPermission()));
        }
        restartCapture = null;
        if (mirrorRunning) {
            minimap.addView(button("Dark screen while capturing", v ->
                    startActivity(new Intent(this, DarkCaptureActivity.class))));
            minimap.addView(text(getText(R.string.capture_volume_up_hint), 13, colors.onSurfaceVariant),
                    margin(0, 8, 0, 0));
            restartCapture = outlineButton("Restart minimap capture", v -> requestMinimapCapture());
            minimap.addView(restartCapture);
        }
        updateNavigationControls();

        LinearLayout directions = panel(root, "Turn directions");
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(surface(colors.secondaryContainer, 16, 0));
        bridgeInstruction = text("Waiting for Google Maps", 19, colors.onSurface);
        bridgeInstruction.setTypeface(semiboldFont);
        bridgeEta = text("Start navigation in Google Maps", 15, colors.onSurfaceVariant);
        card.addView(bridgeInstruction);
        card.addView(bridgeEta, margin(0, 4, 0, 0));
        directions.addView(card, margin(0, 8, 0, 0));
        updateBridgeCard();

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.VERTICAL);
        tools.setVisibility(toolsExpanded ? View.VISIBLE : View.GONE);
        Button toggle = button(toolsExpanded ? "Hide setup" : "Show setup",
                v -> {
                    toolsExpanded = !toolsExpanded;
                    tools.setVisibility(toolsExpanded ? View.VISIBLE : View.GONE);
                    ((Button) v).setText(toolsExpanded
                            ? "Hide setup" : "Show setup");
                });
        root.addView(toggle, margin(0, 14, 0, 0));
        root.addView(tools, margin(0, 10, 0, 0));
        LinearLayout setup = panel(tools, "Notification setup");
        addStatus(setup, "Notification access", hasListenerAccess(),
                "Lets this app read Google Maps' navigation notification.");
        boolean listenerConnected = getSharedPreferences("bridge", MODE_PRIVATE)
                .getBoolean("listener_connected", false);
        addStatus(setup, "Notification listener", listenerConnected,
                "May remain waiting until Android binds the service.");

        setup.addView(outlineButton("Grant notification access", v -> {
            if (hasListenerAccess()) openNotificationAccessSettings();
            else requestNotificationAccess();
        }));
        LinearLayout band = panel(tools, "Fit3 setup");
        installerLabel = text("Fit Nav on band", 14, colors.onSurface);
        installerLabel.setTypeface(semiboldFont);
        band.addView(installerLabel, margin(0, 4, 0, 2));
        installerDetail = text(installerStatus, 14, colors.onSurfaceVariant);
        band.addView(installerDetail, margin(0, 0, 0, 10));
        installButton = button("Install/repair Fit Nav on band", v -> installNativeApp());
        band.addView(installButton);
        updateInstallerControls();

        root.setFocusableInTouchMode(true);
        root.requestFocus();
        setContentView(scroll);
        scroll.requestApplyInsets();
        if (previousScroll > 0) scroll.post(() -> scroll.scrollTo(0, previousScroll));
    }

    private void addTouchLockControl(LinearLayout minimap, SharedPreferences prefs) {
        boolean hasAccess = CaptureTouchLockService.hasAccessibilityAccess(this);
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setPadding(dp(10), 0, dp(10), dp(10));
        group.setBackground(surface(colors.background, 14, colors.outline));

        CheckBox touchLock = new CheckBox(this);
        touchLock.setText(R.string.capture_touch_lock_checkbox);
        touchLock.setTextColor(colors.onSurface);
        touchLock.setTextSize(15);
        touchLock.setTypeface(semiboldFont);
        touchLock.setMinHeight(dp(48));
        touchLock.setButtonTintList(ColorStateList.valueOf(colors.primary));
        touchLock.setChecked(prefs.getBoolean(CaptureTouchLockService.PREF_ENABLED, false));
        touchLock.setOnClickListener(v -> {
            if (!touchLock.isChecked() || CaptureTouchLockService.hasAccessibilityAccess(this)) {
                prefs.edit().putBoolean(CaptureTouchLockService.PREF_ENABLED, touchLock.isChecked()).apply();
                updateNavigationControls();
                return;
            }
            touchLock.setChecked(false);
            requestTouchLockAccess(prefs);
        });
        group.addView(touchLock);
        group.addView(text(getText(R.string.capture_touch_lock_hint), 13, colors.onSurfaceVariant),
                margin(4, 0, 0, 0));
        minimap.addView(group, margin(0, 0, 0, 4));
        if (!hasAccess && prefs.getBoolean(CaptureTouchLockService.PREF_ENABLED, false)) {
            minimap.addView(outlineButton("Enable touch lock access", v -> requestTouchLockAccess(prefs)));
        }
    }

    private void requestTouchLockAccess(SharedPreferences prefs) {
        new FitNavDialog.Builder(this)
                .setTitle(R.string.capture_touch_lock_permission_title)
                .setMessage(R.string.capture_touch_lock_permission_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.capture_touch_lock_open_settings, (dialog, which) -> {
                    prefs.edit().putBoolean(CaptureTouchLockService.PREF_ENABLED, true).apply();
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                }).show();
    }

    private void markNotificationIntroSeen() {
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putBoolean(PREF_NOTIFICATION_INTRO_SEEN, true).apply();
    }

    private void requestNotificationAccess() {
        if (notificationAccessDialog != null || isFinishing() || isDestroyed()) return;
        notificationAccessDialog = new FitNavDialog.Builder(this)
                .setTitle(R.string.notification_access_title)
                .setMessage(R.string.notification_access_message)
                .setNegativeButton(R.string.notification_access_later,
                        (dialog, which) -> markNotificationIntroSeen())
                .setPositiveButton(R.string.notification_access_continue, (dialog, which) -> {
                    markNotificationIntroSeen();
                    openNotificationAccessSettings();
                })
                .setOnCancelListener(dialog -> markNotificationIntroSeen())
                .create();
        notificationAccessDialog.setOnDismissListener(dialog -> notificationAccessDialog = null);
        notificationAccessDialog.show();
    }

    private void openNotificationAccessSettings() {
        if (Build.VERSION.SDK_INT >= 30) {
            Intent detail = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                            new ComponentName(this, BridgeNotificationListener.class).flattenToString());
            try {
                startActivity(detail);
                return;
            } catch (ActivityNotFoundException ignored) {
                // Some Android builds only provide the full notification access list.
            }
        }
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } catch (ActivityNotFoundException ignored) {
            Toast.makeText(this, R.string.notification_access_settings_unavailable,
                    Toast.LENGTH_LONG).show();
        }
    }

    private boolean hasListenerAccess() {
        ComponentName component = new ComponentName(this, BridgeNotificationListener.class);
        if (Build.VERSION.SDK_INT >= 27) {
            return getSystemService(NotificationManager.class)
                    .isNotificationListenerAccessGranted(component);
        }
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(component.flattenToString());
    }

    private boolean hasNotificationPermission() {
        return getSystemService(NotificationManager.class).areNotificationsEnabled()
                && (Build.VERSION.SDK_INT < 33 || checkSelfPermission(
                        Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED);
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && canRequestPermission(Manifest.permission.POST_NOTIFICATIONS, "notifications_requested")) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        } else {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(intent);
        }
    }

    private void requestBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= 31 && !NativeNavSender.hasPermission(this)) {
            if (canRequestPermission(Manifest.permission.BLUETOOTH_CONNECT, "bluetooth_requested")) {
                requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQUEST_BLUETOOTH);
            } else {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            }
        }
    }

    private boolean canRequestPermission(String permission, String preference) {
        SharedPreferences prefs = getSharedPreferences("bridge", MODE_PRIVATE);
        boolean canRequest = !prefs.getBoolean(preference, false)
                || shouldShowRequestPermissionRationale(permission);
        if (canRequest) prefs.edit().putBoolean(preference, true).apply();
        return canRequest;
    }

    private void openGoogleMaps() {
        Intent maps = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");
        if (maps != null) startActivity(maps);
    }

    private void requestMinimapCapture() {
        if (waitingForScreenConsent) return;
        if (!canStartNavigation()) {
            updateNavigationControls();
            Toast.makeText(this, "Complete setup and start a route in Google Maps first",
                    Toast.LENGTH_LONG).show();
            return;
        }
        MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
        Intent consent = Build.VERSION.SDK_INT >= 34
                ? manager.createScreenCaptureIntent(
                        MediaProjectionConfig.createConfigForDefaultDisplay())
                : manager.createScreenCaptureIntent();
        waitingForScreenConsent = true;
        updateNavigationControls();
        startActivityForResult(consent, REQUEST_MINIMAP_CAPTURE);
    }

    private void handleCaptureShortcut(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (MinimapTripNotification.ACTION_SHARE.equals(action)) {
            MinimapTripNotification.dismiss(this);
        } else if (MediaProjectionService.ACTION_RESUME.equals(action)) {
            MinimapTripNotification.dismiss(this);
        } else {
            return;
        }
        intent.setAction(null);
        minimapShortcutPending = true;
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                                     int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        render();
    }

    private void stopMinimapCapture() {
        startService(new Intent(this, MediaProjectionService.class)
                .setAction(MediaProjectionService.ACTION_STOP));
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putBoolean("mirror_running", false)
                .putString("mirror_status", "Minimap capture stopped").apply();
        render();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_MINIMAP_CAPTURE) return;
        waitingForScreenConsent = false;
        updateNavigationControls();
        if (resultCode != RESULT_OK || data == null) {
            Toast.makeText(this, "Minimap capture was not approved", Toast.LENGTH_LONG).show();
            return;
        }
        MinimapTripNotification.dismiss(this);
        startForegroundService(MediaProjectionService.startIntent(this, resultCode, data));
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putBoolean("mirror_running", true)
                .putString("mirror_status", "Starting capture — open Maps and show its PiP").apply();
        Toast.makeText(this, "Capture started · entering dim mode · Volume Up exits",
                Toast.LENGTH_LONG).show();
        startActivity(new Intent(this, DarkCaptureActivity.class));
    }

    private void updateBridgeCard() {
        if (bridgeInstruction == null || bridgeEta == null) return;
        SharedPreferences prefs = getSharedPreferences("bridge", MODE_PRIVATE);
        boolean active = prefs.getBoolean("maps_bridge_active", false);
        bridgeInstruction.setText(active ? prefs.getString("maps_bridge_instruction",
                "Navigation active") : "Waiting for Google Maps");
        bridgeEta.setText(active ? prefs.getString("maps_bridge_eta", "Google Maps")
                : "Start a route on the phone");
    }

    private boolean canStartNavigation() {
        return NavigationReadiness.canStart(BridgeNotificationListener.isNavigationDetected(),
                hasListenerAccess(), hasNotificationPermission(), NativeNavSender.hasPermission(this));
    }

    private void updateNavigationControls() {
        if (navigationAction == null || navigationGuidance == null) return;
        SharedPreferences prefs = getSharedPreferences("bridge", MODE_PRIVATE);
        boolean running = prefs.getBoolean("mirror_running", false);
        boolean ready = canStartNavigation();
        navigationAction.setText(running ? "Stop navigation" : "Start navigation");
        navigationAction.setEnabled(running || (ready && !waitingForScreenConsent));
        if (restartCapture != null) restartCapture.setEnabled(ready && !waitingForScreenConsent);
        if (running) {
            navigationGuidance.setText(prefs.getString("mirror_status",
                    "Keep the floating Google Maps window visible."));
        } else if (!hasListenerAccess() || !hasNotificationPermission()
                || !NativeNavSender.hasPermission(this)) {
            navigationGuidance.setText("Complete the permissions below to enable navigation.");
        } else if (!BridgeNotificationListener.isNavigationDetected()) {
            navigationGuidance.setText("Start a route in Google Maps. This button unlocks when navigation is detected.");
        } else {
            navigationGuidance.setText("Maps navigation detected. Tap Start navigation to approve screen sharing.");
        }
    }

    private void installNativeApp() {
        if (installingNativeApp) return;
        if (!NativeNavSender.hasPermission(this)) {
            requestBluetoothPermission();
            Toast.makeText(this, "Allow Nearby devices, then tap install again",
                    Toast.LENGTH_LONG).show();
            return;
        }
        installingNativeApp = true;
        installerStatus = "Validating the bundled app…";
        updateInstallerControls();
        new Thread(() -> {
            String outcome;
            try {
                F3aInstaller.Listener progress = detail -> runOnUiThread(() -> {
                    installerStatus = detail;
                    updateInstallerControls();
                });
                F3aInstaller.install(this, progress);
                String location = "in Apps (.f3a)";
                outcome = "Installed and verified " + location;
                getSharedPreferences("bridge", MODE_PRIVATE).edit()
                        .putString(NativeNavSender.PREF_STATUS, "Ready; Fit Nav installed " + location)
                        .putString(PREF_INSTALLER_STATUS, outcome)
                        .apply();
            } catch (Exception error) {
                String message = error.getMessage();
                outcome = "Install failed: "
                        + (message == null ? error.getClass().getSimpleName() : message);
            }
            String finalStatus = outcome;
            runOnUiThread(() -> {
                installerStatus = finalStatus;
                installingNativeApp = false;
                updateInstallerControls();
                if (finalStatus.startsWith("Installed")) Toast.makeText(this,
                        "Fit Nav installed. Reopen Apps on the band.",
                        Toast.LENGTH_LONG).show();
            });
        }, "fitnav-band-installer").start();
    }

    private void updateInstallerControls() {
        if (installerLabel == null || installerDetail == null || installButton == null) return;
        installerLabel.setTextColor(installerStatus.startsWith("Installed")
                ? colors.ready : colors.onSurface);
        installerDetail.setText(installerStatus);
        installButton.setText(installingNativeApp
                ? "Installing Fit Nav on band…" : "Install/repair Fit Nav on band");
        installButton.setEnabled(!installingNativeApp);
    }

    private LinearLayout panel(LinearLayout parent, String title) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(16), dp(16), dp(16));
        panel.setBackground(surface(colors.surface, 22, colors.outline));
        TextView heading = text(title, 21, colors.onSurface);
        heading.setTypeface(semiboldFont);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        panel.addView(heading, margin(0, 0, 0, 8));
        parent.addView(panel, margin(0, 0, 0, 12));
        return panel;
    }

    private void addStatus(LinearLayout root, String name, boolean ready, String detail) {
        TextView label = text(name, 14, ready ? colors.ready : colors.onSurface);
        label.setTypeface(semiboldFont);
        root.addView(label, margin(0, 4, 0, 2));
        root.addView(text(detail, 14, colors.onSurfaceVariant), margin(0, 0, 0, 10));
    }

    private Button primaryButton(String value, View.OnClickListener listener) {
        Button button = button(value, listener);
        int[][] states = {new int[] {-android.R.attr.state_enabled}, new int[0]};
        button.setTextColor(new ColorStateList(states, new int[] {colors.onSurfaceVariant, colors.onPrimary}));
        GradientDrawable background = surface(colors.primary, 14, 0);
        background.setColor(new ColorStateList(states, new int[] {colors.secondaryContainer, colors.primary}));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(colors.primaryRipple),
                background, null));
        return button;
    }

    private Button outlineButton(String value, View.OnClickListener listener) {
        Button button = button(value, listener);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(colors.ripple),
                surface(colors.background, 14, colors.primary), null));
        return button;
    }

    private Button button(String value, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(value);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(semiboldFont);
        button.setFontVariationSettings("'wght' 650");
        button.setTextColor(new ColorStateList(
                new int[][] {new int[] {-android.R.attr.state_enabled}, new int[0]},
                new int[] {colors.onSurfaceVariant, colors.primary}));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(colors.ripple),
                surface(colors.secondaryContainer, 14, 0), null));
        button.setStateListAnimator(null);
        button.setMinHeight(dp(48));
        button.setPadding(dp(12), dp(10), dp(12), dp(10));
        button.setOnClickListener(listener);
        button.setLayoutParams(margin(0, 8, 0, 0));
        return button;
    }

    private GradientDrawable surface(int color, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (stroke != 0) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private TextView text(CharSequence value, int sp, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTypeface(regularFont);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setLineSpacing(0, 1.15f);
        return view;
    }

    private LinearLayout.LayoutParams margin(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

