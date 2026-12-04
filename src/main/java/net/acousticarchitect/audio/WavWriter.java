package net.acousticarchitect.audio;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Writes canonical 44-byte-header 16-bit PCM WAV files (used for the WAV Bake Trim). Thread-safe. */
public final class WavWriter {
    private WavWriter() {
    }

    /** Samples are rounded and clamped to 16 bits; NaN becomes silence. */
    public static byte[] write16(PcmClip clip) {
        float[] s = clip.interleaved();
        long dataBytes = (long) s.length * 2;
        if (dataBytes > Integer.MAX_VALUE - 44) {
            throw new IllegalArgumentException("clip is too long for a WAV file");
        }
        int ch = clip.channels();
        ByteBuffer b = ByteBuffer.allocate(44 + (int) dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46464952).putInt(36 + (int) dataBytes).putInt(0x45564157);
        b.putInt(0x20746D66).putInt(16).putShort((short) 1).putShort((short) ch)
                .putInt(clip.sampleRate()).putInt(clip.sampleRate() * ch * 2).putShort((short) (ch * 2)).putShort((short) 16);
        b.putInt(0x61746164).putInt((int) dataBytes);
        for (float v : s) {
            b.putShort(PcmLimiter.toPcm16(v));
        }
        return b.array();
    }
}
