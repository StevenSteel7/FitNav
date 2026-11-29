package dev.fitnav.bridge;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

/** Host-side contract test for the Android/Fit3 128-byte route record. */
public final class NativeNavRecordSmokeTest {
    public static void main(String[] args) {
        byte[] record = NativeNavRecord.encode(0x10203040, true, "200 m",
                "Turn left onto a surprisingly long Market Road", "12:45 ETA");
        check(record.length == 128, "record is 128 bytes");
        check(text(record, 0, 4).equals("FNV1"), "magic is FNV1");
        ByteBuffer data = ByteBuffer.wrap(record).order(ByteOrder.LITTLE_ENDIAN);
        check(data.getInt(4) == 1, "version is 1");
        check(data.getInt(8) == 0x10203040, "sequence is little endian");
        check(data.getInt(12) == 1, "active flag is set");
        check(text(record, 16, 16).equals("200 m"), "distance round trips");
        check(text(record, 32, 28).equals("Turn left onto a"), "line one wraps on a word");
        check(text(record, 60, 28).equals("surprisingly long Market"), "line two is bounded");
        CRC32 crc = new CRC32();
        crc.update(record, 0, 124);
        check(Integer.toUnsignedLong(data.getInt(124)) == crc.getValue(), "CRC protects bytes 0..123");

        byte[] inactive = NativeNavRecord.encode(7, false, "", "", "");
        check(ByteBuffer.wrap(inactive).order(ByteOrder.LITTLE_ENDIAN).getInt(12) == 0,
                "inactive record clears flags");
        byte[] bridge = NativeNavRecord.encode(8, true, true, "", "Head northeast", "12:45 pm");
        check(ByteBuffer.wrap(bridge).order(ByteOrder.LITTLE_ENDIAN).getInt(12) == 5,
                "code bridge sets active and bridge flags");
        System.out.println("NativeNavRecord smoke tests passed");
    }

    private static String text(byte[] data, int offset, int width) {
        int end = offset;
        while (end < offset + width && data[end] != 0) end++;
        return new String(data, offset, end - offset, StandardCharsets.US_ASCII);
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
