package dev.fitnav.bridge;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.CRC32;

/** Sixteen-colour, four-bits-per-pixel frame consumed by native/fitnav.c. */
final class MirrorProtocol {
    static final int WIDTH = 192;
    static final int HEIGHT = 184;
    static final int SIZE = 17720;
    static final int FLAG_ACTIVE = 1;
    private static final int MAGIC = 0x31424d46; // FMB1, little endian
    private static final int VERSION = 2;
    private static final int PIXEL_OFFSET = 52;
    private static final int CRC_OFFSET = 17716;

    private MirrorProtocol() {}

    static byte[] encode(int sequence, boolean active, Bitmap source) {
        int[] pixels = new int[WIDTH * HEIGHT];
        if (source != null) {
            Bitmap scaled = Bitmap.createScaledBitmap(source, WIDTH, HEIGHT, true);
            scaled.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
            if (scaled != source) scaled.recycle();
        }
        int[][] palette = active && source != null ? palette(pixels) : new int[16][3];
        byte[] data = new byte[SIZE];
        ByteBuffer out = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(MAGIC).putInt(VERSION).putInt(sequence).putInt(active ? FLAG_ACTIVE : 0);
        out.putShort((short) WIDTH).putShort((short) HEIGHT);
        for (int[] color : palette) out.putShort((short) rgb565(color[0], color[1], color[2]));
        if (active && source != null) {
            for (int i = 0; i < pixels.length; i++) {
                int index = nearest(pixels[i], palette);
                data[PIXEL_OFFSET + (i >> 1)] |= (byte) (index << ((i & 1) * 4));
            }
        }
        CRC32 crc = new CRC32();
        crc.update(data, 0, CRC_OFFSET);
        out.position(CRC_OFFSET);
        out.putInt((int) crc.getValue());
        return data;
    }

    private static int[][] palette(int[] pixels) {
        int[][] centers = {
                {8, 12, 18}, {24, 31, 43}, {43, 54, 70}, {65, 76, 91},
                {91, 102, 114}, {120, 130, 140}, {151, 160, 168}, {185, 192, 198},
                {220, 224, 228}, {247, 248, 249}, {20, 90, 220}, {0, 185, 235},
                {20, 150, 105}, {220, 55, 65}, {245, 175, 35}, {120, 70, 170}
        };
        long[][] sums = new long[16][4];
        for (int pass = 0; pass < 6; pass++) {
            for (long[] sum : sums) java.util.Arrays.fill(sum, 0);
            int stride = pass < 2 ? 4 : 1;
            for (int i = 0; i < pixels.length; i += stride) {
                int p = pixels[i], k = nearest(p, centers);
                sums[k][0] += Color.red(p); sums[k][1] += Color.green(p);
                sums[k][2] += Color.blue(p); sums[k][3]++;
            }
            for (int k = 0; k < 16; k++) if (sums[k][3] != 0) {
                centers[k][0] = (int) (sums[k][0] / sums[k][3]);
                centers[k][1] = (int) (sums[k][1] / sums[k][3]);
                centers[k][2] = (int) (sums[k][2] / sums[k][3]);
            }
        }
        return centers;
    }

    private static int nearest(int pixel, int[][] palette) {
        int r = Color.red(pixel), g = Color.green(pixel), b = Color.blue(pixel);
        int best = 0, bestDistance = Integer.MAX_VALUE;
        for (int i = 0; i < palette.length; i++) {
            int dr = r - palette[i][0], dg = g - palette[i][1], db = b - palette[i][2];
            int distance = dr * dr + dg * dg + db * db;
            if (distance < bestDistance) { bestDistance = distance; best = i; }
        }
        return best;
    }

    private static int rgb565(int r, int g, int b) {
        return ((r & 0xf8) << 8) | ((g & 0xfc) << 3) | (b >> 3);
    }
}
