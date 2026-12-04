package net.acousticarchitect.audio;

/** Channel mixing helpers. */
public final class Downmix {
    private Downmix() {
    }

    /** {@code out[i] = (L+R)*0.5} for {@code frames} stereo frames. {@code out} may be the same array as the input. */
    public static void stereoToMono(float[] interleaved, int frames, float[] out) {
        stereoToMono(interleaved, 0, frames, out, 0);
    }

    /**
     * Offset variant; offsets are in frames. In-place use is safe when {@code outFrameOffset <= inFrameOffset}
     * (or the arrays differ).
     */
    public static void stereoToMono(float[] in, int inFrameOffset, int frames, float[] out, int outFrameOffset) {
        int src = inFrameOffset * 2;
        int dst = outFrameOffset;
        for (int i = 0; i < frames; i++) {
            out[dst++] = (in[src] + in[src + 1]) * 0.5f;
            src += 2;
        }
    }
}
