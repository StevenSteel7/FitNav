package dev.fitnav.bridge;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.text.Normalizer;
import java.util.zip.CRC32;

/** Binary contract shared with native/fitnav.c. */
final class NativeNavRecord {
    static final int SIZE = 128;
    static final int FLAG_ACTIVE = 1;
    static final int FLAG_CODE_BRIDGE = 4;
    private static final int MAGIC = 0x31564e46; // little-endian bytes: FNV1
    private static final int VERSION = 1;
    private static final int CRC_OFFSET = 124;

    private NativeNavRecord() {}

    static byte[] encode(int sequence, boolean active, String distance, String instruction,
                         String eta) {
        return encode(sequence, active, false, distance, instruction, eta);
    }

    static byte[] encode(int sequence, boolean active, boolean codeBridge, String distance,
                         String instruction, String eta) {
        String[] lines = wrap(instruction, 27);
        ByteBuffer out = ByteBuffer.allocate(SIZE).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(MAGIC);
        out.putInt(VERSION);
        out.putInt(sequence);
        out.putInt((active ? FLAG_ACTIVE : 0) | (codeBridge ? FLAG_CODE_BRIDGE : 0));
        putAscii(out, distance, 16);
        putAscii(out, lines[0], 28);
        putAscii(out, lines[1], 28);
        putAscii(out, eta, 16);
        while (out.position() < CRC_OFFSET) out.put((byte) 0);
        CRC32 crc = new CRC32();
        crc.update(out.array(), 0, CRC_OFFSET);
        out.putInt((int) crc.getValue());
        return out.array();
    }

    static String fingerprint(boolean active, String distance, String instruction, String eta) {
        return fingerprint(active, false, distance, instruction, eta);
    }

    static String fingerprint(boolean active, boolean codeBridge, String distance,
                              String instruction, String eta) {
        return (active ? "1" : "0") + (codeBridge ? "C" : "-") + '\n' + ascii(distance) + '\n'
                + ascii(instruction) + '\n' + ascii(eta);
    }

    private static void putAscii(ByteBuffer out, String value, int width) {
        byte[] bytes = ascii(value).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        int length = Math.min(bytes.length, width - 1);
        out.put(bytes, 0, length);
        for (int i = length; i < width; i++) out.put((byte) 0);
    }

    private static String[] wrap(String value, int width) {
        String text = ascii(value).replaceAll("\\s+", " ").trim();
        if (text.length() <= width) return new String[]{text, ""};
        int split = text.lastIndexOf(' ', width);
        if (split < width / 2) split = width;
        String first = text.substring(0, split).trim();
        int secondStart = split;
        if (secondStart < text.length() && text.charAt(secondStart) == ' ') secondStart++;
        String second = text.substring(Math.min(secondStart, text.length())).trim();
        if (second.length() > width) {
            int end = second.lastIndexOf(' ', width);
            if (end < width / 2) end = width;
            second = second.substring(0, end).trim();
        }
        return new String[]{first, second};
    }

    private static String ascii(String value) {
        if (value == null) return "";
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}+", "")
                .replace('\u2013', '-').replace('\u2014', '-')
                .replace('\u2018', '\'').replace('\u2019', '\'')
                .replace('\u201c', '"').replace('\u201d', '"');
        return normalized.replaceAll("[^\\x20-\\x7e]", "?")
                .replaceAll("\\s+", " ").trim();
    }
}
