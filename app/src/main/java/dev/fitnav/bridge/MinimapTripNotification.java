package dev.fitnav.bridge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

final class MinimapTripNotification {
    static final String ACTION_SHARE = "dev.fitnav.bridge.SHARE_TRIP_MINIMAP";
    static final String PREF_OFFERED_ROUTE = "minimap_offered_route";
    private static final String CHANNEL_ID = "fitmap_minimap_trip";
    private static final int NOTIFICATION_ID = 3906;

    private MinimapTripNotification() {}

    static void offer(Context context, String routeKey) {
        SharedPreferences prefs = context.getSharedPreferences("bridge", Context.MODE_PRIVATE);
        if (routeKey.equals(prefs.getString(PREF_OFFERED_ROUTE, ""))) return;

        if (!prefs.getBoolean("mirror_running", false)) {
            if (!show(context, "Navigation detected. Tap to start sharing the map with your Fit3.")) return;
        }
        prefs.edit().putString(PREF_OFFERED_ROUTE, routeKey).apply();
    }

    static void resume(Context context) {
        show(context, "Screen sharing stopped. Tap to resume the map on your Fit3.");
    }

    private static boolean show(Context context, String message) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return false;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "Fit Nav Maps", NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(null, null);
        channel.enableVibration(true);
        manager.createNotificationChannel(channel);
        if (manager.getNotificationChannel(CHANNEL_ID).getImportance()
                == NotificationManager.IMPORTANCE_NONE) return false;
        PendingIntent share = shareIntent(context);
        manager.notify(NOTIFICATION_ID, new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_navigation)
                .setContentTitle("Fit Nav Maps")
                .setContentText(message)
                .setContentIntent(share)
                .addAction(new Notification.Action.Builder(null, "Start navigation", share).build())
                .setAutoCancel(true).setShowWhen(false).build());
        return true;
    }

    static PendingIntent shareIntent(Context context) {
        Intent open = new Intent(context, MainActivity.class)
                .setAction(ACTION_SHARE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, 4, open, PendingIntent.FLAG_IMMUTABLE);
    }

    static void dismiss(Context context) {
        context.getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
    }

    static void clearRoute(Context context) {
        dismiss(context);
        context.getSharedPreferences("bridge", Context.MODE_PRIVATE)
                .edit().remove(PREF_OFFERED_ROUTE).apply();
    }
}
