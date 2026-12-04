package net.acousticarchitect.audio;

import java.util.ArrayList;
import java.util.List;

/**
 * One parsed Ogg page, as offsets into the file it came from.
 *
 * @param offset      byte offset of the "OggS" capture pattern
 * @param length      total page bytes (header + segment table + body)
 * @param headerType  flags: 0x01 continued packet, 0x02 beginning of stream, 0x04 end of stream
 * @param granule     granule position (for Vorbis: PCM frame count), -1 when no packet ends on the page
 * @param serial      bitstream serial number
 * @param sequence    page sequence number
 * @param segments    number of lacing segments
 */
public record OggPage(int offset, int length, int headerType, long granule, int serial, int sequence, int segments) {
    public static final int FLAG_CONTINUED = 0x01;
    public static final int FLAG_BOS = 0x02;
    public static final int FLAG_EOS = 0x04;

    private static final int[] CRC_TABLE = new int[256];

    static {
        for (int i = 0; i < 256; i++) {
            int r = i << 24;
            for (int j = 0; j < 8; j++) {
                r = (r & 0x80000000) != 0 ? (r << 1) ^ 0x04C11DB7 : r << 1;
            }
            CRC_TABLE[i] = r;
        }
    }

    /** Offset of the lacing table inside the file. */
    public int segmentTableOffset() {
        return offset + 27;
    }

    /** Offset of the page body inside the file. */
    public int bodyOffset() {
        return offset + 27 + segments;
    }

    /**
     * Ogg CRC-32 (polynomial 0x04C11DB7, initial value 0, no reflection, no final xor) of the page starting at
     * {@code offset} with its CRC field (bytes 22..25) treated as zero.
     */
    public static int computeCrc(byte[] data, int offset, int length) {
        int crc = 0;
        for (int i = 0; i < length; i++) {
            int b = (i >= 22 && i < 26) ? 0 : data[offset + i] & 0xFF;
            crc = (crc << 8) ^ CRC_TABLE[((crc >>> 24) ^ b) & 0xFF];
        }
        return crc;
    }

    /**
     * Parses every page of {@code ogg}, validating the capture pattern, version 0, sizes, a single serial number and
     * each page's CRC.
     *
     * @throws AudioFormatException any structural problem (the message names the page)
     */
    public static List<OggPage> parseAll(byte[] ogg) throws AudioFormatException {
        List<OggPage> pages = new ArrayList<>();
        int pos = 0;
        int serial = 0;
        while (pos < ogg.length) {
            int n = pages.size();
            if (ogg.length - pos < 27) {
                throw new AudioFormatException("Ogg page " + n + " is truncated (header)");
            }
            if (ogg[pos] != 'O' || ogg[pos + 1] != 'g' || ogg[pos + 2] != 'g' || ogg[pos + 3] != 'S') {
                throw new AudioFormatException("Ogg page " + n + " has no 'OggS' capture pattern");
            }
            if (ogg[pos + 4] != 0) {
                throw new AudioFormatException("Ogg page " + n + " has unsupported version " + (ogg[pos + 4] & 0xFF));
            }
            int type = ogg[pos + 5] & 0xFF;
            long granule = le64(ogg, pos + 6);
            int ser = le32(ogg, pos + 14);
            int seq = le32(ogg, pos + 18);
            int crc = le32(ogg, pos + 22);
            int segs = ogg[pos + 26] & 0xFF;
            if (ogg.length - pos < 27 + segs) {
                throw new AudioFormatException("Ogg page " + n + " is truncated (segment table)");
            }
            int body = 0;
            for (int i = 0; i < segs; i++) {
                body += ogg[pos + 27 + i] & 0xFF;
            }
            int len = 27 + segs + body;
            if (ogg.length - pos < len) {
                throw new AudioFormatException("Ogg page " + n + " is truncated (body)");
            }
            if (n == 0) {
                serial = ser;
            } else if (ser != serial) {
                throw new AudioFormatException("Ogg file has more than one logical stream (page " + n + ")");
            }
            if (computeCrc(ogg, pos, len) != crc) {
                throw new AudioFormatException("Ogg page " + n + " has a bad CRC");
            }
            pages.add(new OggPage(pos, len, type, granule, ser, seq, segs));
            pos += len;
        }
        if (pages.isEmpty()) {
            throw new AudioFormatException("Ogg file is empty");
        }
        return pages;
    }

    static int le32(byte[] d, int o) {
        return (d[o] & 0xFF) | (d[o + 1] & 0xFF) << 8 | (d[o + 2] & 0xFF) << 16 | (d[o + 3] & 0xFF) << 24;
    }

    static long le64(byte[] d, int o) {
        return (le32(d, o) & 0xFFFFFFFFL) | ((long) le32(d, o + 4) << 32);
    }

    static void putLe32(byte[] d, int o, int v) {
        d[o] = (byte) v;
        d[o + 1] = (byte) (v >>> 8);
        d[o + 2] = (byte) (v >>> 16);
        d[o + 3] = (byte) (v >>> 24);
    }

    static void putLe64(byte[] d, int o, long v) {
        putLe32(d, o, (int) v);
        putLe32(d, o + 4, (int) (v >>> 32));
    }
}
