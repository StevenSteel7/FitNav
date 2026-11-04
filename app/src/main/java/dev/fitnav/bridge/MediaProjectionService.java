package dev.fitnav.bridge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.DisplayMetrics;

import java.nio.ByteBuffer;

/** Explicit-consent screen projection that discards everything except the detected Maps PiP map. */
public final class MediaProjectionService extends Service {
    static final String ACTION_START = "dev.fitnav.bridge.START_MINIMAP_CAPTURE";
    static final String ACTION_STOP = "dev.fitnav.bridge.STOP_MINIMAP_CAPTURE";
    static final String ACTION_RESUME = "dev.fitnav.bridge.RESUME_MINIMAP_CAPTURE";
    static final String EXTRA_RESULT_CODE = "result_code";
    static final String EXTRA_RESULT_DATA = "result_data";
    static final String CHANNEL_ID = "fitmap_minimap_capture";
    private static final int NOTIFICATION_ID = 3904;

    private HandlerThread thread;
    private Handler handler;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private MirrorSender sender;
    private long lastFrame;
    private volatile boolean explicitStop;
    private volatile boolean stoppedBySystem;

    static Intent startIntent(Context context, int resultCode, Intent data) {
        return new Intent(context, MediaProjectionService.class).setAction(ACTION_START)
                .putExtra(EXTRA_RESULT_CODE, resultCode).putExtra(EXTRA_RESULT_DATA, data);
    }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                "Google Maps minimap capture", NotificationManager.IMPORTANCE_LOW));
        sender = new MirrorSender(this);
        thread = new HandlerThread("fitnav-minimap-capture");
        thread.start(); handler = new Handler(thread.getLooper());
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            explicitStop = true;
            MinimapTripNotification.dismiss(this);
            stopSelf(); return START_NOT_STICKY;
        }
        MinimapTripNotification.dismiss(this);
        startForeground(NOTIFICATION_ID, notification("Waiting for the Maps PiP minimap"));
        if (!ACTION_START.equals(intent.getAction()) || projection != null) return START_NOT_STICKY;
        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
        @SuppressWarnings("deprecation")
        Intent resultData = intent.getParcelableExtra(EXTRA_RESULT_DATA);
        if (resultData == null) { stopSelf(); return START_NOT_STICKY; }
        MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
        projection = manager.getMediaProjection(resultCode, resultData);
        if (projection == null) { stopSelf(); return START_NOT_STICKY; }
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() {
                if (!explicitStop) {
                    stoppedBySystem = true;
                    String detail = "Capture ended after screen lock; tap the recovery notification";
                    getSharedPreferences("bridge", MODE_PRIVATE).edit()
                            .putBoolean("mirror_running", false)
                            .putString("mirror_status", detail).apply();
                    showRecoveryNotification();
                }
                stopSelf();
            }
        }, handler);

        DisplayMetrics metrics = getResources().getDisplayMetrics();
        int width = metrics.widthPixels, height = metrics.heightPixels;
        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
        reader.setOnImageAvailableListener(this::onImage, handler);
        display = projection.createVirtualDisplay("Fit Nav Maps PiP", width, height,
                metrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.getSurface(), null, handler);
        status("Capture active — put Google Maps navigation into PiP");
        return START_NOT_STICKY;
    }

    private void onImage(ImageReader source) {
        Image image = source.acquireLatestImage();
        if (image == null) return;
        long now = SystemClock.elapsedRealtime();
        SharedPreferences prefs = getSharedPreferences("bridge", MODE_PRIVATE);
        long interval = MapUpdateRate.intervalMillis(
                prefs.getInt(MapUpdateRate.PREF_SECONDS, MapUpdateRate.DEFAULT_SECONDS),
                prefs.getBoolean(MapUpdateRate.PREF_FAST_NEAR_TURN, false),
                prefs.getBoolean("maps_bridge_active", false),
                prefs.getInt(MapUpdateRate.PREF_TURN_METERS, -1),
                prefs.getLong(MapUpdateRate.PREF_TURN_UPDATED, -1), now);
        if (lastFrame != 0 && now - lastFrame < interval) { image.close(); return; }
        lastFrame = now;
        Bitmap screen = null;
        try {
            Image.Plane plane = image.getPlanes()[0];
            int pixelStride = plane.getPixelStride();
            int rowStride = plane.getRowStride();
            int paddedWidth = image.getWidth() + (rowStride - pixelStride * image.getWidth()) / pixelStride;
            screen = Bitmap.createBitmap(paddedWidth, image.getHeight(), Bitmap.Config.ARGB_8888);
            ByteBuffer buffer = plane.getBuffer(); buffer.rewind();
            screen.copyPixelsFromBuffer(buffer);
            Bitmap visible = Bitmap.createBitmap(screen, 0, 0, image.getWidth(), image.getHeight());
            Bitmap detectionFrame = visible;
            if (visible.getWidth() > visible.getHeight()) {
                Matrix portrait = new Matrix(); portrait.postRotate(90f);
                detectionFrame = Bitmap.createBitmap(visible, 0, 0,
                        visible.getWidth(), visible.getHeight(), portrait, false);
            }
            Bitmap minimap = cropMapsPipMap(detectionFrame);
            if (detectionFrame != visible) detectionFrame.recycle();
            visible.recycle();
            if (minimap == null) {
                status("Waiting: show the floating Google Maps navigation PiP");
            } else {
                sender.offer(minimap);
            }
        } catch (RuntimeException error) {
            status("Capture error: " + error.getClass().getSimpleName());
        } finally {
            if (screen != null) screen.recycle();
            image.close();
        }
    }

    /**
     * Finds Maps' floating 3:4 navigation card. A teal match alone is not
     * enough: Fit Nav and many other apps can contain teal panels. The detector
     * reconstructs the footer across text gaps, rejects full-width panels,
     * validates PiP proportions, and checks the upper part for map detail.
     */
    static Bitmap cropMapsPipMap(Bitmap screen) {
        int width = screen.getWidth(), height = screen.getHeight();
        int bestY = -1, bestStart = -1, bestEnd = -1;
        double bestScore = 0;
        /* Maps' phone PiP is about 37% of the display width. Keeping the upper
         * bound below half is what excludes Fit Nav's wide in-app bridge card. */
        int minRun = width * 28 / 100, maxRun = width * 46 / 100;
        int maxTextGap = Math.max(24, width / 30);
        for (int y = height / 5; y < height * 19 / 20; y += 2) {
            int clusterStart = -1, previous = -1, tealCount = 0;
            for (int x = 0; x < width; x += 2) {
                if (teal(screen.getPixel(x, y))) {
                    if (clusterStart < 0 || (previous >= 0 && x - previous > maxTextGap)) {
                        if (clusterStart >= 0) {
                            double score = footerScore(clusterStart, previous + 2,
                                    tealCount, minRun, maxRun);
                            if (score > bestScore) {
                                bestScore = score; bestY = y;
                                bestStart = clusterStart; bestEnd = previous + 2;
                            }
                        }
                        clusterStart = x; tealCount = 0;
                    }
                    previous = x; tealCount++;
                }
            }
            if (clusterStart >= 0) {
                double score = footerScore(clusterStart, previous + 2,
                        tealCount, minRun, maxRun);
                if (score > bestScore) {
                    bestScore = score; bestY = y;
                    bestStart = clusterStart; bestEnd = previous + 2;
                }
            }
        }
        if (bestY < 0) return null;

        int left = Math.max(0, bestStart - 2), right = Math.min(width, bestEnd + 2);
        int footerTop = bestY, footerBottom = bestY;
        while (footerTop > 0 && tealFraction(screen, left, right, footerTop - 2) > 0.30) footerTop -= 2;
        while (footerBottom < height - 2
                && tealFraction(screen, left, right, footerBottom + 2) > 0.30) footerBottom += 2;
        int cardWidth = right - left;
        int footerHeight = footerBottom - footerTop;
        if (footerHeight < cardWidth / 6 || footerHeight > cardWidth / 2) return null;
        int cardBottom = Math.min(height, footerBottom + 4);
        int cardTop = Math.max(0, cardBottom - cardWidth * 4 / 3);
        int mapBottom = Math.min(footerTop, cardBottom);
        if (mapBottom - cardTop < cardWidth * 3 / 5
                || !hasMapDetail(screen, left, cardTop, right, mapBottom)) return null;
        return Bitmap.createBitmap(screen, left, cardTop, cardWidth, mapBottom - cardTop);
    }

    private static double footerScore(int left, int right, int tealCount,
                                      int minWidth, int maxWidth) {
        int span = right - left;
        if (span < minWidth || span > maxWidth) return 0;
        double fraction = tealCount / Math.max(1.0, span / 2.0);
        return fraction < 0.30 ? 0 : span * fraction;
    }

    private static boolean hasMapDetail(Bitmap image, int left, int top, int right, int bottom) {
        int width = right - left, height = bottom - top;
        if (width < 1 || height < 1) return false;
        int[] bins = new int[64]; int distinct = 0;
        for (int gy = 1; gy <= 8; gy++) for (int gx = 1; gx <= 8; gx++) {
            int x = left + width * gx / 9, y = top + height * gy / 9;
            int pixel = image.getPixel(x, y);
            int bin = (Color.red(pixel) >> 6) * 16
                    + (Color.green(pixel) >> 6) * 4 + (Color.blue(pixel) >> 6);
            if (bins[bin]++ == 0) distinct++;
        }
        return distinct >= 5;
    }

    private static double tealFraction(Bitmap image, int left, int right, int y) {
        int count = 0, total = 0;
        for (int x = left; x < right; x += 3) { total++; if (teal(image.getPixel(x, y))) count++; }
        return total == 0 ? 0 : (double) count / total;
    }

    private static boolean teal(int pixel) {
        int r = Color.red(pixel), g = Color.green(pixel), b = Color.blue(pixel);
        return g >= 60 && b >= 60 && g + b > r * 2.7 && Math.abs(g - b) < 120;
    }

    private void status(String value) {
        if (explicitStop || stoppedBySystem) return;
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putBoolean("mirror_running", true).putString("mirror_status", value).apply();
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification(value));
    }

    private Notification notification(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, MediaProjectionService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent dark = PendingIntent.getActivity(this, 2,
                new Intent(this, DarkCaptureActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("Fit Nav Maps")
                .setContentText(text).setContentIntent(open).setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(null, "Dark screen", dark).build())
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build()).build();
    }

    private void showRecoveryNotification() {
        MinimapTripNotification.resume(this);
    }

    @Override public void onDestroy() {
        explicitStop = true;
        // Remove the recording notification before releasing graphics / Bluetooth resources.
        stopForeground(STOP_FOREGROUND_REMOVE);
        getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
        if (reader != null) { reader.setOnImageAvailableListener(null, null); reader.close(); }
        if (display != null) display.release();
        if (projection != null) {
            projection.stop();
        }
        if (sender != null) sender.stop(stoppedBySystem
                ? "Capture ended after screen lock; tap Resume capture on the phone"
                : "Minimap capture stopped");
        if (thread != null) thread.quitSafely();
        getSharedPreferences("bridge", MODE_PRIVATE).edit()
                .putBoolean("mirror_running", false).apply();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
