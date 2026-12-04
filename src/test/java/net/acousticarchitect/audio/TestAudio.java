package net.acousticarchitect.audio;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

/** Fixture loading helpers shared by the audio tests. */
final class TestAudio {
    static final String STEREO_OGG = "tone_stereo_44k.ogg";
    static final String SWEEP_OGG = "sweep_mono_22k.ogg";
    static final String LONG_OGG = "long_mono_8s.ogg";

    private TestAudio() {
    }

    static byte[] bytes(String name) {
        try (InputStream in = TestAudio.class.getResourceAsStream("/fixtures/" + name)) {
            if (in == null) {
                throw new IllegalStateException("missing fixture " + name);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A fresh memAlloc'd direct buffer; the caller (or an owning stream) must memFree it. */
    static ByteBuffer direct(String name) {
        byte[] b = bytes(name);
        ByteBuffer buf = MemoryUtil.memAlloc(b.length);
        buf.put(b).flip();
        return buf;
    }

    static ByteBuffer direct(byte[] b) {
        ByteBuffer buf = MemoryUtil.memAlloc(b.length);
        buf.put(b).flip();
        return buf;
    }

    static PcmClip reference(String name) throws AudioFormatException {
        ByteBuffer buf = direct(name);
        try {
            return VorbisDecoder.decodeAll(buf);
        } finally {
            MemoryUtil.memFree(buf);
        }
    }

    /** Reads a source to the end (or {@code maxFrames}) with a fixed request size; returns interleaved output. */
    static float[] drain(PcmSource s, int readSize, long maxFrames) {
        int ch = s.channels();
        float[] chunk = new float[readSize * ch];
        float[] out = new float[0];
        int len = 0;
        long frames = 0;
        while (frames < maxFrames) {
            int want = (int) Math.min(readSize, maxFrames - frames);
            int n = s.read(chunk, want);
            if (n == 0) {
                break;
            }
            if (len + n * ch > out.length) {
                out = java.util.Arrays.copyOf(out, Math.max(out.length * 2, len + n * ch));
            }
            System.arraycopy(chunk, 0, out, len, n * ch);
            len += n * ch;
            frames += n;
        }
        return java.util.Arrays.copyOf(out, len);
    }

    /** Expected output of a gain-1, fade-less clip: intro start->end, then loopStart->end repeating, for n frames. */
    static float[] expected(PcmClip ref, ClipSpec spec, long n, boolean mono) {
        int rc = ref.channels();
        int oc = mono ? 1 : rc;
        long total = ref.frames();
        long end = spec.resolvedEnd(total);
        long ls = spec.effectiveLoopStart();
        float[] out = new float[(int) (n * oc)];
        long pos = spec.startFrame();
        for (int i = 0; i < n; i++) {
            if (pos >= end) {
                pos = ls;
            }
            if (mono) {
                out[i] = (ref.interleaved()[(int) pos * 2] + ref.interleaved()[(int) pos * 2 + 1]) * 0.5f;
            } else {
                for (int c = 0; c < rc; c++) {
                    out[i * rc + c] = ref.interleaved()[(int) pos * rc + c];
                }
            }
            pos++;
        }
        return out;
    }

    static double maxAbsDiff(float[] a, float[] b) {
        if (a.length != b.length) {
            throw new AssertionError("length " + a.length + " != " + b.length);
        }
        double m = 0;
        for (int i = 0; i < a.length; i++) {
            m = Math.max(m, Math.abs(a[i] - b[i]));
        }
        return m;
    }
}
