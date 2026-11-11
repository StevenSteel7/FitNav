package dev.fitnav.bridge;

import android.app.Notification;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

public final class BridgeNotificationListener extends NotificationListenerService {
    private static final String MAPS_PACKAGE = "com.google.android.apps.maps";
    static final String PREF_NAVIGATION_DETECTED = "maps_navigation_detected";
    private static final MapsNavigationState navigation = new MapsNavigationState();

    static boolean isNavigationDetected() { return navigation.active(); }

    private void publishNavigationState() {
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putBoolean(PREF_NAVIGATION_DETECTED, navigation.active()).apply();
    }

    @Override public void onCreate() {
        super.onCreate();
        navigation.disconnect();
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putBoolean(PREF_NAVIGATION_DETECTED, false)
                .putBoolean("listener_connected", false).apply();
        getSystemService(android.app.NotificationManager.class)
                .deleteNotificationChannel("fit_navigation_turns");
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        navigation.connect();
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putBoolean("listener_connected", true).apply();
        StatusBarNotification[] active = getActiveNotifications();
        if (active != null) {
            String offeredRoute = getSharedPreferences("bridge", MODE_PRIVATE)
                    .getString(MinimapTripNotification.PREF_OFFERED_ROUTE, "");
            boolean routeStillActive = false;
            for (StatusBarNotification item : active) {
                navigation.update(item.getKey(), item.getPackageName(),
                        item.getNotification().category);
                if (offeredRoute.equals(item.getKey()) && isMapsRoute(item)) {
                    routeStillActive = true;
                }
            }
            if (!routeStillActive) MinimapTripNotification.clearRoute(this);
            for (StatusBarNotification item : active) handle(item);
        }
        publishNavigationState();
        if (!navigation.active()) {
            MinimapTripNotification.clearRoute(this);
            getSharedPreferences("bridge", MODE_PRIVATE).edit()
                    .putBoolean("maps_bridge_active", false)
                    .remove(MapUpdateRate.PREF_TURN_METERS)
                    .remove(MapUpdateRate.PREF_TURN_UPDATED).apply();
        }
    }

    @Override
    public void onListenerDisconnected() {
        navigation.disconnect();
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putBoolean(PREF_NAVIGATION_DETECTED, false)
                .putBoolean("listener_connected", false).apply();
        super.onListenerDisconnected();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        handle(sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (!MAPS_PACKAGE.equals(sbn.getPackageName())) return;
        navigation.remove(sbn.getKey());
        publishNavigationState();
        SharedPreferences prefs = getSharedPreferences("bridge", MODE_PRIVATE);
        if (sbn.getKey().equals(prefs.getString(MinimapTripNotification.PREF_OFFERED_ROUTE, ""))) {
            MinimapTripNotification.clearRoute(this);
        }
        String currentKey = prefs.getString("source_notification_key", "");
        if (sbn.getKey().equals(currentKey)) {
            NativeNavSender.queueCodeBridge(this, false, "", "", "");
            getSharedPreferences("bridge", MODE_PRIVATE).edit()
                    .putBoolean("maps_bridge_active", false)
                    .remove(MapUpdateRate.PREF_TURN_METERS)
                    .remove(MapUpdateRate.PREF_TURN_UPDATED)
                    .remove("source_notification_key").apply();
        }
    }

    private void handle(StatusBarNotification sbn) {
        if (!MAPS_PACKAGE.equals(sbn.getPackageName())) return;
        Notification source = sbn.getNotification();
        navigation.update(sbn.getKey(), sbn.getPackageName(), source.category);
        publishNavigationState();
        Snapshot snapshot = Snapshot.from(sbn, source);
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putString("last_capture", snapshot.diagnostic)
                .putLong("last_capture_time", System.currentTimeMillis())
                .apply();

        boolean mapsRoute = isMapsRoute(sbn);
        if (mapsRoute) MinimapTripNotification.offer(this, sbn.getKey());
        else if (sbn.getKey().equals(getSharedPreferences("bridge", MODE_PRIVATE)
                .getString(MinimapTripNotification.PREF_OFFERED_ROUTE, ""))) {
            MinimapTripNotification.clearRoute(this);
        }
        if (!snapshot.likelyNavigation) return;
        NavigationTextParser.Presentation p = NavigationTextParser.parse(
                snapshot.title, snapshot.text, snapshot.bigText, snapshot.subText, snapshot.lines);
        String instruction = p.instruction == null ? "Follow map on phone" : p.instruction;
        String arrival = compactArrival(snapshot.subText);
        String remaining = compactDistance(snapshot.progressMax);
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putBoolean("maps_bridge_active", true)
                .putString("maps_bridge_instruction", instruction)
                .putString("maps_bridge_distance", remaining == null ? "" : remaining)
                .putString("maps_bridge_eta", arrival == null ? "Google Maps" : arrival)
                .putInt(MapUpdateRate.PREF_TURN_METERS, NavigationTextParser.cornerDistanceMeters(p))
                .putLong(MapUpdateRate.PREF_TURN_UPDATED, SystemClock.elapsedRealtime())
                .apply();
        NativeNavSender.queueCodeBridge(this, true,
                p.distance != null ? p.distance : remaining,
                instruction,
                arrival == null ? "Google Maps" : arrival);
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putString("source_notification_key", sbn.getKey())
                .apply();
    }

    private static boolean isMapsRoute(StatusBarNotification item) {
        return MAPS_PACKAGE.equals(item.getPackageName())
                && "navigation".equals(item.getNotification().category);
    }

    @Override public void onDestroy() {
        navigation.disconnect();
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putBoolean(PREF_NAVIGATION_DETECTED, false)
                .putBoolean("listener_connected", false).apply();
        super.onDestroy();
    }

    private static String compactArrival(String value) {
        if (value == null) return null;
        String compact = value.trim().replaceFirst("(?i)^arrive\\s+", "");
        return compact.isEmpty() ? null : compact;
    }

    private static String compactDistance(int meters) {
        if (meters <= 0) return null;
        if (meters < 1000) return meters + " m";
        if (meters < 10000) {
            int tenths = Math.max(1, Math.round(meters / 100f));
            return (tenths / 10) + "." + (tenths % 10) + " km";
        }
        return Math.round(meters / 1000f) + " km";
    }

    private static final class Snapshot {
        final String title;
        final String text;
        final String bigText;
        final String subText;
        final List<String> lines;
        final int progressMax;
        final boolean likelyNavigation;
        final String diagnostic;

        private Snapshot(String title, String text, String bigText, String subText,
                         List<String> lines, int progressMax, boolean likelyNavigation,
                         String diagnostic) {
            this.title = title;
            this.text = text;
            this.bigText = bigText;
            this.subText = subText;
            this.lines = lines;
            this.progressMax = progressMax;
            this.likelyNavigation = likelyNavigation;
            this.diagnostic = diagnostic;
        }

        static Snapshot from(StatusBarNotification sbn, Notification notification) {
            Bundle extras = notification.extras == null ? Bundle.EMPTY : notification.extras;
            String title = chars(extras.getCharSequence(Notification.EXTRA_TITLE));
            String text = chars(extras.getCharSequence(Notification.EXTRA_TEXT));
            String bigText = chars(extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
            String subText = chars(extras.getCharSequence(Notification.EXTRA_SUB_TEXT));
            List<String> lines = new ArrayList<>();
            int progressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
            CharSequence[] rawLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            if (rawLines != null) for (CharSequence line : rawLines) {
                if (line != null && !line.toString().trim().isEmpty()) lines.add(line.toString().trim());
            }

            boolean ongoing = (notification.flags & Notification.FLAG_ONGOING_EVENT) != 0;
            boolean navigationCategory = "navigation".equals(notification.category);
            boolean likely = ongoing || navigationCategory;

            StringBuilder out = new StringBuilder();
            out.append("Captured: ").append(DateFormat.getDateTimeInstance().format(new Date())).append('\n');
            out.append("Package: ").append(sbn.getPackageName()).append('\n');
            out.append("Key: ").append(sbn.getKey()).append('\n');
            out.append("Category: ").append(notification.category).append('\n');
            out.append("Channel: ").append(notification.getChannelId()).append('\n');
            out.append("Flags: 0x").append(Integer.toHexString(notification.flags)).append('\n');
            out.append("Ongoing: ").append(ongoing).append('\n');
            out.append("Likely navigation: ").append(likely).append('\n');
            field(out, "Title", title);
            field(out, "Text", text);
            field(out, "Big text", bigText);
            field(out, "Subtext", subText);
            if (!lines.isEmpty()) out.append("Text lines: ").append(lines).append('\n');
            if (notification.actions != null) {
                List<String> actions = new ArrayList<>();
                for (Notification.Action action : notification.actions) {
                    if (action.title != null) actions.add(action.title.toString());
                }
                if (!actions.isEmpty()) out.append("Actions: ").append(actions).append('\n');
            }
            List<String> keys = new ArrayList<>(extras.keySet());
            Collections.sort(keys);
            out.append("Extra keys: ").append(keys).append('\n');
            for (String key : keys) {
                Object value = extras.get(key);
                if (value instanceof CharSequence || value instanceof Number || value instanceof Boolean) {
                    out.append("Extra[").append(key).append("]: ").append(value).append('\n');
                } else if (value instanceof CharSequence[]) {
                    List<String> printable = new ArrayList<>();
                    for (CharSequence item : (CharSequence[]) value) {
                        if (item != null) printable.add(item.toString());
                    }
                    out.append("Extra[").append(key).append("]: ").append(printable).append('\n');
                }
            }
            return new Snapshot(title, text, bigText, subText, lines, progressMax,
                    likely, out.toString());
        }

        private static void field(StringBuilder out, String label, String value) {
            if (value != null && !value.isEmpty()) out.append(label).append(": ").append(value).append('\n');
        }

        private static String chars(CharSequence value) {
            if (value == null) return null;
            String clean = value.toString().replace('\n', ' ').replaceAll("\\s+", " ").trim();
            return clean.isEmpty() ? null : clean;
        }
    }
}

