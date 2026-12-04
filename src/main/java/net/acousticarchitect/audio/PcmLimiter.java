package net.acousticarchitect.audio;

import java.nio.ByteBuffer;
import java.nio.ShortBuffer;

/**
 * The anti-"earrape" safety net: every PCM buffer handed to OpenAL goes through one limiter per stream.
 * Non-finite samples become 0; a brick-wall gain with instant attack and ~50 ms exponential release is linked across
 * channels; a final hard clamp guarantees {@code |sample| <= CEILING} no matter what. Allocation-free.
 *
 * <p>Thread-safety: stateful (the gain envelope), so one instance per stream, used by one thread at a time.
 */
public final class PcmLimiter {
    /** -0.5 dBFS. */
    public static final float CEILING = 0.944f;
    /** Release time constant in seconds. */
    public static final float RELEASE_SECONDS = 0.05f;

    private final float releaseDecay;
    /** Gain reduction (1 - gain), kept in this form because small reductions are exact in float, while gains near 1 stall. */
    private float reduction;

    public PcmLimiter(int sampleRate) {
        if (sampleRate <= 0) {
            throw new IllegalArgumentException("sampleRate must be > 0: " + sampleRate);
        }
        this.releaseDecay = (float) Math.exp(-1.0 / (RELEASE_SECONDS * sampleRate));
    }

    /** Forgets the gain envelope (call when the stream restarts or seeks). */
    public void reset() {
        reduction = 0f;
    }

    /** Current gain reduction as a linear factor (1 = untouched). */
    public float currentGain() {
        return 1f - reduction;
    }

    /** Limits {@code frames} interleaved frames in place. */
    public void process(float[] buf, int frames, int channels) {
        if (channels < 1 || frames < 0 || (long) frames * channels > buf.length) {
            throw new IllegalArgumentException("bad range: " + frames + " frames x " + channels + " channels in " + buf.length);
        }
        float r = reduction;
        int idx = 0;
        for (int f = 0; f < frames; f++) {
            int base = idx;
            float peak = 0f;
            for (int c = 0; c < channels; c++) {
                float v = buf[idx];
                if (v != v || v == Float.POSITIVE_INFINITY || v == Float.NEGATIVE_INFINITY) {
                    v = 0f;
                    buf[idx] = 0f;
                }
                float a = Math.abs(v);
                if (a > peak) {
                    peak = a;
                }
                idx++;
            }
            float need = peak > CEILING ? CEILING / peak : 1f;
            r *= releaseDecay;
            float needed = 1f - need;
            if (needed > r) {
                r = needed; // instant attack
            }
            if (r < 1e-7f) {
                r = 0f;
            }
            if (r != 0f || peak > CEILING) {
                float g = 1f - r;
                for (int i = base; i < idx; i++) {
                    float v = buf[i] * g;
                    buf[i] = v > CEILING ? CEILING : (v < -CEILING ? -CEILING : v);
                }
            }
        }
        reduction = r;
    }

    /** Converts one sample to 16-bit with rounding and clamping; NaN becomes 0. */
    public static short toPcm16(float v) {
        if (v != v) {
            return 0;
        }
        int i = Math.round(v * 32767f);
        return (short) (i > 32767 ? 32767 : (i < -32768 ? -32768 : i));
    }

    /** Converts {@code samples} floats to 16-bit PCM, appending to {@code out} (relative puts). */
    public static void toPcm16(float[] in, int samples, ShortBuffer out) {
        for (int i = 0; i < samples; i++) {
            out.put(toPcm16(in[i]));
        }
    }

    /** As above into a byte buffer, honouring the buffer's byte order. */
    public static void toPcm16(float[] in, int samples, ByteBuffer out) {
        for (int i = 0; i < samples; i++) {
            out.putShort(toPcm16(in[i]));
        }
    }
}
