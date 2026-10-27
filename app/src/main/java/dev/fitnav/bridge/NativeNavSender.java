package dev.fitnav.bridge;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.lang.ref.WeakReference;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

/** Automatic direction sender for a Fit3 running the compatible Apps firmware. */
final class NativeNavSender {
    static final String PREF_STATUS = "native_status";
    private static final String PREF_SEQUENCE = "native_sequence";
    private static final String DEVICE_PREFIX = "Galaxy Fit3";
    private static final long MIN_SEND_INTERVAL_MS = 3000;
    private static final ScheduledExecutorService WORKER =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread thread = new Thread(r, "fitnav-native-sender");
                thread.setDaemon(true);
                return thread;
            });
    private static final Object LOCK = new Object();
    private static final Object TRANSPORT_LOCK = new Object();
    private static Pending pending;
    private static boolean scheduled;
    private static long lastAttempt;
    private static String lastFingerprint = "";

    private NativeNavSender() {}

    static boolean hasPermission(Context context) {
        return Build.VERSION.SDK_INT < 31
                || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    static void queue(Context context, boolean active, String distance, String instruction,
                      String eta) {
        queue(context, active, false, distance, instruction, eta);
    }

    static void queueCodeBridge(Context context, boolean active, String distance,
                                String instruction, String eta) {
        queue(context, active, true, distance, instruction, eta);
    }

    private static void queue(Context context, boolean active, boolean codeBridge,
                              String distance, String instruction, String eta) {
        Context app = context.getApplicationContext();
        String fingerprint = NativeNavRecord.fingerprint(
                active, codeBridge, distance, instruction, eta);
        synchronized (LOCK) {
            if (fingerprint.equals(lastFingerprint)
                    || (pending != null && fingerprint.equals(pending.fingerprint))) return;
            pending = new Pending(app, active, codeBridge, distance, instruction, eta, fingerprint);
            scheduleLocked();
        }
    }

    static void sendTest(Context context) {
        queue(context, true, "200 m", "Turn left onto Market Road", "Google Maps");
    }

    private static void scheduleLocked() {
        if (scheduled) return;
        long delay = Math.max(0, MIN_SEND_INTERVAL_MS
                - (android.os.SystemClock.elapsedRealtime() - lastAttempt));
        scheduled = true;
        WORKER.schedule(NativeNavSender::runPending, delay, TimeUnit.MILLISECONDS);
    }

    private static void runPending() {
        Pending job;
        synchronized (LOCK) {
            scheduled = false;
            job = pending;
            pending = null;
            lastAttempt = android.os.SystemClock.elapsedRealtime();
        }
        if (job == null) return;
        Context context = job.context.get();
        if (context == null) return;
        SharedPreferences prefs = context.getSharedPreferences("bridge", Context.MODE_PRIVATE);
        if (!hasPermission(context)) {
            status(prefs, "Bluetooth permission is required");
            return;
        }
        int previous = prefs.getInt(PREF_SEQUENCE, 0);
        int wallClock = (int) (System.currentTimeMillis() / 1000L);
        int sequence = (wallClock - previous) > 0 ? wallClock : previous + 1;
        byte[] record = NativeNavRecord.encode(sequence, job.active, job.codeBridge, job.distance,
                job.instruction, job.eta);
        String path = "/user/fitnav" + (sequence & 1) + ".dat";
        try {
            writeUserFile(context, path, record);
            prefs.edit().putInt(PREF_SEQUENCE, sequence)
                    .putString(PREF_STATUS, "Sent route record " + sequence)
                    .apply();
            synchronized (LOCK) {
                lastFingerprint = job.fingerprint;
            }
        } catch (IOException | SecurityException error) {
            status(prefs, "Native send failed: " + safeMessage(error));
        } finally {
            synchronized (LOCK) {
                if (pending != null) scheduleLocked();
            }
        }
    }

    /** Shared, serialized file transport used by text turns and mirrored minimap frames. */
    static void writeUserFile(Context context, String path, byte[] data) throws IOException {
        if (path == null || !path.matches("/user/(?:fitnav[01]\\.dat|fitmapb[01]\\.dat)")) {
            throw new IOException("refusing unexpected band path");
        }
        BluetoothDevice device = findFit3(context);
        if (device == null) throw new IOException("paired Galaxy Fit3 not found");
        synchronized (TRANSPORT_LOCK) {
            writeRecord(device, path, data);
        }
    }


    @SuppressLint("MissingPermission") // Checked immediately before this method is called.
    private static BluetoothDevice findFit3(Context context) throws IOException {
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) throw new IOException("Bluetooth is off");
        Set<BluetoothDevice> bonded = adapter.getBondedDevices();
        for (BluetoothDevice device : bonded) {
            String name = device.getName();
            if (name != null && name.startsWith(DEVICE_PREFIX)) return device;
        }
        return null;
    }

    @SuppressLint("MissingPermission") // Checked immediately before the paired device is resolved.
    private static void writeRecord(BluetoothDevice device, String path, byte[] data)
            throws IOException {
        BluetoothSocket socket = F3aInstaller.connectFileService(device);
        try {
            InputStream input = socket.getInputStream();
            OutputStream output = socket.getOutputStream();
            drain(input);
            command(output, input, "300", "300");
            command(output, input, "33bin," + path + "," + data.length, "330");

            CRC32 crc = new CRC32();
            crc.update(data);
            output.write(data);
            output.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt((int) crc.getValue()).array());
            output.flush();
            expect(input, "310");
            command(output, input, "32", "320");
            try {
                Thread.sleep(250);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("transfer interrupted", interrupted);
            }
            command(output, input, "34", "340");
        } finally {
            try {
                socket.close();
            } catch (IOException ignored) {
                // Preserve the transfer error, if any.
            }
        }
    }

    private static void command(OutputStream output, InputStream input, String sent,
                                String expected) throws IOException {
        output.write(sent.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        output.flush();
        expect(input, expected);
    }

    private static void expect(InputStream input, String expected) throws IOException {
        byte[] wanted = expected.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        byte[] actual = new byte[wanted.length];
        int offset = 0;
        long deadline = android.os.SystemClock.elapsedRealtime() + 15_000;
        while (offset < actual.length) {
            if (input.available() > 0) {
                int count = input.read(actual, offset, actual.length - offset);
                if (count < 0) throw new IOException("watch closed the connection");
                offset += count;
            } else if (android.os.SystemClock.elapsedRealtime() >= deadline) {
                throw new IOException("watch response timed out");
            } else {
                try {
                    Thread.sleep(20);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("transfer interrupted", interrupted);
                }
            }
        }
        for (int i = 0; i < wanted.length; i++) {
            if (actual[i] != wanted[i]) throw new IOException("watch rejected the transfer");
        }
    }

    private static void drain(InputStream input) throws IOException {
        while (input.available() > 0) input.read();
    }

    private static void status(SharedPreferences prefs, String value) {
        prefs.edit().putString(PREF_STATUS, value).apply();
    }

    private static String safeMessage(Exception error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName() : message;
    }

    private static final class Pending {
        final WeakReference<Context> context;
        final boolean active;
        final boolean codeBridge;
        final String distance;
        final String instruction;
        final String eta;
        final String fingerprint;

        Pending(Context context, boolean active, boolean codeBridge, String distance, String instruction,
                String eta, String fingerprint) {
            this.context = new WeakReference<>(context);
            this.active = active;
            this.codeBridge = codeBridge;
            this.distance = distance;
            this.instruction = instruction;
            this.eta = eta;
            this.fingerprint = fingerprint;
        }
    }
}
