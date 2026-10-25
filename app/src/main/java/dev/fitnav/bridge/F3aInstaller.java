package dev.fitnav.bridge;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.CRC32;

/** Installs the bundled Fit Nav .f3a app into the band’s Apps folder. */
final class F3aInstaller {
    interface Listener { void onStatus(String detail); }

    private static final UUID SPP_UUID =
            UUID.fromString("db764ac8-4b08-7f25-aafe-59d03c27bae3");
    private static final ScheduledExecutorService SOCKET_TIMEOUT =
            Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "fitnav-bluetooth-timeout");
                thread.setDaemon(true);
                return thread;
            });
    private static volatile boolean preferInsecure;
    private static final String DEVICE_PREFIX = "Galaxy Fit3";
    private static final String F3A_PATH = "/user/apps/fitnav.f3a";
    private static final String F3A_INDEX = "/user/apps/index.txt";
    private static final int F3A_INDEX_LIMIT = 4600;
    private static final int F3A_MAX_APPS = 12;
    private static final int HEADER_SIZE = 64;

    private F3aInstaller() {}

    static synchronized void install(Context context, Listener listener) throws IOException {
        byte[] app;
        try (InputStream input = context.getAssets().open("fitnav.f3a")) {
            app = readAll(input, 60_000);
        }
        validateF3a(app);
        String metadata = iconMetadata(context);
        BluetoothDevice device = findFit3(context);
        listener.onStatus("Checking the Apps list…");
        byte[] originalIndex = readBandFile(device, F3A_INDEX, F3A_INDEX_LIMIT);
        byte[] updatedIndex = updateF3aIndex(originalIndex, metadata);
        byte[] currentApp = readBandFile(device, F3A_PATH, 60_000);
        if (!Arrays.equals(app, currentApp)) {
            listener.onStatus("Writing and verifying Fit Nav (.f3a)…");
            writeAndVerify(device, F3A_PATH, app, 60_000);
        }

        // Re-read just before publishing so a Manager edit made during the app transfer is retained.
        byte[] latestIndex = readBandFile(device, F3A_INDEX, F3A_INDEX_LIMIT);
        if (!Arrays.equals(originalIndex, latestIndex)) updatedIndex = updateF3aIndex(latestIndex, metadata);
        if (!Arrays.equals(updatedIndex, latestIndex)) {
            listener.onStatus("Updating and verifying the Apps list…");
            writeAndVerify(device, F3A_INDEX, updatedIndex, F3A_INDEX_LIMIT);
        }
    }

    /** The standard Manager icon travels in index.txt alongside the unchanged .f3a format. */
    static String iconMetadata(Context context) throws IOException {
        Bitmap glyph = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        Bitmap background = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        try {
            Drawable foreground = context.getDrawable(R.drawable.ic_launcher_foreground);
            Drawable backdrop = context.getDrawable(R.drawable.ic_launcher_background);
            if (foreground == null || backdrop == null) throw new IOException("app logo is missing");
            Canvas canvas = new Canvas(glyph);
            // Adaptive icons show the central 72 units of the 108-unit foreground.
            canvas.scale(32f / 72f, 32f / 72f);
            canvas.translate(-18f, -18f);
            foreground.setBounds(0, 0, 108, 108);
            foreground.draw(canvas);
            backdrop.setBounds(0, 0, 1, 1);
            backdrop.draw(new Canvas(background));
            StringBuilder bits = new StringBuilder(256);
            String hex = "0123456789ABCDEF";
            int ink = -1;
            for (int y = 0; y < 32; y++) for (int group = 0; group < 4; group++) {
                int value = 0;
                for (int x = 0; x < 8; x++) {
                    int pixel = glyph.getPixel(group * 8 + x, y);
                    if (Color.alpha(pixel) >= 128) {
                        value |= 0x80 >> x;
                        if (ink < 0) ink = pixel & 0xffffff;
                    }
                }
                bits.append(hex.charAt(value >> 4)).append(hex.charAt(value & 15));
            }
            if (ink < 0) throw new IOException("app logo is empty");
            return String.format(java.util.Locale.US, "fitnav;%06X;%06X;Fit Nav;Fit Nav;%s",
                    ink, background.getPixel(0, 0) & 0xffffff, bits);
        } finally {
            glyph.recycle();
            background.recycle();
        }
    }

    static byte[] updateF3aIndex(byte[] original, String metadata) throws IOException {
        if (metadata == null || !metadata.matches("fitnav;[0-9A-F]{6};[0-9A-F]{6};Fit Nav;Fit Nav;[0-9A-F]{256}")) {
            throw new IOException("invalid Fit Nav icon metadata");
        }
        String source = original == null ? "" : new String(original, StandardCharsets.ISO_8859_1);
        StringBuilder updated = new StringBuilder();
        int appCount = 0;
        boolean found = false;
        for (String row : source.split("\n", -1)) {
            if (row.isEmpty()) continue;
            if (row.startsWith("fitnav;")) {
                if (!found) {
                    updated.append(metadata).append('\n');
                    found = true;
                    appCount++;
                }
            } else {
                updated.append(row).append('\n');
                int delimiter = row.indexOf(';');
                if (delimiter > 0 && row.substring(0, delimiter).matches("[a-z0-9_-]{1,11}")) {
                    appCount++;
                }
            }
        }
        if (!found) {
            if (appCount >= F3A_MAX_APPS) throw new IOException("all 12 Apps entries are occupied");
            updated.append(metadata).append('\n');
        }
        byte[] bytes = updated.toString().getBytes(StandardCharsets.ISO_8859_1);
        if (bytes.length > F3A_INDEX_LIMIT) throw new IOException("the Apps list is too large");
        return bytes;
    }

    static void validateF3a(byte[] data) throws IOException {
        if (data.length < HEADER_SIZE || data[0] != 'F' || data[1] != '3'
                || data[2] != 'A' || data[3] != '1' || u16(data, 4) != 1
                || u16(data, 6) != 0 || u32(data, 28) != 0) {
            throw new IOException("invalid .f3a format");
        }
        long size = u32(data, 8);
        long bss = u32(data, 12);
        long entry = u32(data, 16);
        long relocations = u32(data, 24);
        if (size < 16 || size > 40_000 || bss > 16_384 || entry >= size || (entry & 1) != 0
                || relocations > 4096 || data.length != HEADER_SIZE + size + 4 * relocations) {
            throw new IOException("invalid .f3a sizes");
        }
        CRC32 crc = new CRC32();
        crc.update(data, HEADER_SIZE, (int) size);
        if (crc.getValue() != u32(data, 20)) throw new IOException("invalid .f3a CRC");
        long lastOffset = -1;
        for (int i = HEADER_SIZE + (int) size; i < data.length; i += 4) {
            long offset = u32(data, i);
            if ((offset & 3) != 0 || offset + 4 > size || offset <= lastOffset
                    || u32(data, HEADER_SIZE + (int) offset) > size + bss) {
                throw new IOException("invalid .f3a relocation");
            }
            lastOffset = offset;
        }
    }

    private static byte[] readBandFile(BluetoothDevice device, String path, int limit)
            throws IOException {
        try (Link link = open(device)) {
            return link.readFile(path, limit);
        }
    }

    private static void writeAndVerify(BluetoothDevice device, String path, byte[] data, int limit)
            throws IOException {
        pause(2200);
        try (Link link = open(device)) {
            link.writeFile(path, data);
        }
        pause(2200);
        if (!Arrays.equals(data, readBandFile(device, path, limit))) {
            throw new IOException("readback differs for " + path);
        }
    }

    @SuppressLint("MissingPermission")
    private static BluetoothDevice findFit3(Context context) throws IOException {
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) throw new IOException("Bluetooth is off");
        Set<BluetoothDevice> devices = adapter.getBondedDevices();
        for (BluetoothDevice device : devices) {
            String name = device.getName();
            if (name != null && name.startsWith(DEVICE_PREFIX)) return device;
        }
        throw new IOException("paired Galaxy Fit3 not found");
    }

    private static Link open(BluetoothDevice device) throws IOException {
        BluetoothSocket socket = connectFileService(device);
        try {
            return new Link(socket);
        } catch (IOException error) {
            try { socket.close(); } catch (IOException ignored) {}
            throw error;
        }
    }

    @SuppressLint("MissingPermission")
    static BluetoothSocket connectFileService(BluetoothDevice device) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            boolean preferred = preferInsecure;
            for (boolean insecure : new boolean[]{preferred, !preferred}) {
                BluetoothSocket socket = null;
                try {
                    socket = insecure
                            ? device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
                            : device.createRfcommSocketToServiceRecord(SPP_UUID);
                    connectWithTimeout(socket);
                    preferInsecure = insecure;
                    return socket;
                } catch (IOException error) {
                    last = error;
                    if (socket != null) try { socket.close(); } catch (IOException ignored) {}
                    pause(600);
                }
            }
            pause(2500);
        }
        throw new IOException("could not open the band file service: "
                + (last == null ? "unknown error" : last.getMessage()));
    }

    @SuppressLint("MissingPermission")
    private static void connectWithTimeout(BluetoothSocket socket) throws IOException {
        AtomicBoolean pending = new AtomicBoolean(true);
        ScheduledFuture<?> timeout = SOCKET_TIMEOUT.schedule(() -> {
            if (pending.compareAndSet(true, false)) {
                try { socket.close(); } catch (IOException ignored) {}
            }
        }, 5, TimeUnit.SECONDS);
        try {
            socket.connect();
            if (!pending.compareAndSet(true, false)) {
                throw new IOException("band Bluetooth connection timed out");
            }
        } finally {
            pending.set(false);
            timeout.cancel(false);
        }
    }

    private static final class Link implements AutoCloseable {
        private final BluetoothSocket socket;
        private final InputStream input;
        private final OutputStream output;

        Link(BluetoothSocket socket) throws IOException {
            this.socket = socket;
            input = socket.getInputStream();
            output = socket.getOutputStream();
            drain();
        }

        byte[] readFile(String path, int limit) throws IOException {
            drain();
            send(("061" + path + "\0").getBytes(StandardCharsets.US_ASCII));
            byte[] header = readExact(5, 15_000);
            if ((header[0] & 0xff) != 0x40) {
                pause(100);
                drain();
                return null;
            }
            int total = be32(header, 1);
            if (total < 0 || total > limit) throw new IOException("band file is too large");
            ByteArrayOutputStream result = new ByteArrayOutputStream(total);
            while (result.size() < total) {
                send("062".getBytes(StandardCharsets.US_ASCII));
                byte[] blockHeader = readExact(5, 15_000);
                int length = be32(blockHeader, 1);
                if ((blockHeader[0] & 0xff) != 0x40 || length <= 0
                        || length > total - result.size()) {
                    throw new IOException("invalid band readback block");
                }
                byte[] block = readExact(length, 60_000);
                byte[] checksum = readExact(4, 60_000);
                long expectedSum = be32(checksum, 0) & 0xffffffffL;
                long sum = 0;
                for (byte value : block) sum = (sum + (value & 0xff)) & 0xffffffffL;
                if (sum != expectedSum) throw new IOException("band readback checksum mismatch");
                result.write(block);
            }
            send("062".getBytes(StandardCharsets.US_ASCII));
            pause(100);
            return result.toByteArray();
        }

        void writeFile(String path, byte[] data) throws IOException {
            if (!F3A_PATH.equals(path) && !F3A_INDEX.equals(path)) {
                throw new IOException("refusing unsafe band path");
            }
            command("300", "300");
            command("33bin," + path + "," + data.length, "330");
            for (int offset = 0; offset < data.length; offset += 39600) {
                int length = Math.min(39600, data.length - offset);
                CRC32 crc = new CRC32();
                crc.update(data, offset, length);
                output.write(data, offset, length);
                output.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                        .putInt((int) crc.getValue()).array());
                output.flush();
                expect("310");
            }
            command("32", "320");
            pause(250);
            command("34", "340");
        }

        private void command(String sent, String expected) throws IOException {
            send(sent.getBytes(StandardCharsets.US_ASCII));
            expect(expected);
        }

        private void expect(String text) throws IOException {
            byte[] wanted = text.getBytes(StandardCharsets.US_ASCII);
            byte[] actual = readExact(wanted.length, 30_000);
            if (!Arrays.equals(wanted, actual)) {
                throw new IOException("band rejected the file operation");
            }
        }

        private void send(byte[] bytes) throws IOException {
            output.write(bytes);
            output.flush();
        }

        private byte[] readExact(int length, int timeoutMs) throws IOException {
            byte[] bytes = new byte[length];
            int offset = 0;
            long deadline = android.os.SystemClock.elapsedRealtime() + timeoutMs;
            while (offset < length) {
                int available = input.available();
                if (available > 0) {
                    int count = input.read(bytes, offset, Math.min(available, length - offset));
                    if (count < 0) throw new IOException("band closed the connection");
                    offset += count;
                } else if (android.os.SystemClock.elapsedRealtime() >= deadline) {
                    throw new IOException("band response timed out");
                } else {
                    pause(10);
                }
            }
            return bytes;
        }

        private void drain() throws IOException {
            while (input.available() > 0) input.skip(input.available());
        }

        @Override public void close() {
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    private static int u16(byte[] bytes, int offset) {
        return (bytes[offset] & 0xff) | ((bytes[offset + 1] & 0xff) << 8);
    }

    private static long u32(byte[] bytes, int offset) {
        return ((long) bytes[offset] & 0xff)
                | (((long) bytes[offset + 1] & 0xff) << 8)
                | (((long) bytes[offset + 2] & 0xff) << 16)
                | (((long) bytes[offset + 3] & 0xff) << 24);
    }

    private static int be32(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xff) << 24)
                | ((bytes[offset + 1] & 0xff) << 16)
                | ((bytes[offset + 2] & 0xff) << 8)
                | (bytes[offset + 3] & 0xff);
    }

    private static byte[] readAll(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = input.read(buffer)) >= 0) {
            if (count == 0) continue;
            if (output.size() + count > limit) throw new IOException("bundled app is too large");
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }

    private static void pause(long millis) throws IOException {
        try { Thread.sleep(millis); }
        catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("operation interrupted", error);
        }
    }
}
