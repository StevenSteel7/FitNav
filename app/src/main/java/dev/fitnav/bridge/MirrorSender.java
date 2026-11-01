package dev.fitnav.bridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Serializes capture frames so Bluetooth writes never overlap. */
final class MirrorSender {
    private final Context context;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile boolean stopped;

    MirrorSender(Context context) { this.context = context.getApplicationContext(); }

    synchronized void offer(Bitmap crop) {
        if (crop == null || stopped || !busy.compareAndSet(false, true)) {
            if (crop != null) crop.recycle();
            return;
        }
        worker.execute(() -> {
            SharedPreferences prefs = context.getSharedPreferences("bridge", Context.MODE_PRIVATE);
            try {
                synchronized (MirrorSender.this) {
                    if (stopped) return;
                    prefs.edit().putString("mirror_status", "Map captured; connecting to band…").apply();
                }
                int previous = prefs.getInt("mirror_sequence", 0);
                int now = (int) (System.currentTimeMillis() / 1000L);
                int sequence = now > previous ? now : previous + 1;
                byte[] frame = MirrorProtocol.encode(sequence, true, crop);
                NativeNavSender.writeUserFile(context,
                        "/user/fitmapb" + (sequence & 1) + ".dat", frame);
                synchronized (MirrorSender.this) {
                    if (!stopped) prefs.edit().putInt("mirror_sequence", sequence)
                                .putBoolean("mirror_running", true)
                                .putString("mirror_status", "Minimap frame sent " + sequence).apply();
                }
            } catch (IOException | SecurityException error) {
                String message = error.getMessage();
                synchronized (MirrorSender.this) {
                    if (!stopped) prefs.edit().putString("mirror_status", "Minimap send failed: "
                            + (message == null ? error.getClass().getSimpleName() : message)).apply();
                }
            } finally {
                crop.recycle();
                busy.set(false);
            }
        });
    }

    void stop() { stop("Minimap capture stopped"); }

    synchronized void stop(String finalStatus) {
        if (stopped) return;
        stopped = true;
        SharedPreferences prefs = context.getSharedPreferences("bridge", Context.MODE_PRIVATE);
        // Retire this session immediately; its Bluetooth worker may finish much later.
        prefs.edit().putBoolean("mirror_running", false)
                .putString("mirror_status", finalStatus).apply();
        worker.execute(() -> {
            try {
                if (prefs.getBoolean("mirror_running", false)) return;
                int sequence = prefs.getInt("mirror_sequence", 0) + 1;
                NativeNavSender.writeUserFile(context, "/user/fitmapb" + (sequence & 1) + ".dat",
                        MirrorProtocol.encode(sequence, false, null));
                prefs.edit().putInt("mirror_sequence", sequence).apply();
            } catch (Exception ignored) {
                // Stopping capture locally is more important than a best-effort inactive frame.
            }
        });
        worker.shutdown();
    }
}
