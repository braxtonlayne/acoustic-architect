package net.acousticarchitect.client.audio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.acousticarchitect.audio.PcmLimiter;
import net.acousticarchitect.audio.PcmSource;

/**
 * Renders a whole (already clipped, downmixed, gained and faded) {@link PcmSource} into one 16-bit little-endian PCM
 * buffer for a static sound. Everything goes through one {@link PcmLimiter}, exactly like the streaming path, so the
 * peak stays at or below {@link PcmLimiter#CEILING}. Allocates; run it off the client thread, once per distinct clip.
 */
public final class PcmRender {
    private static final int CHUNK_FRAMES = 4096;

    private PcmRender() {
    }

    /**
     * @param pcm      direct buffer, position 0, limit = {@code frames * channels * 2}
     * @param peak     largest absolute sample after the limiter, linear
     */
    public record Rendered(ByteBuffer pcm, int channels, int sampleRate, int frames, float peak) {
        public long bytes() {
            return (long) frames * channels * 2L;
        }
    }

    /**
     * @param maxFrames hard cap on the clip length; a longer source is an error (the header lied)
     * @throws IOException the source is empty or longer than {@code maxFrames}
     */
    public static Rendered render(PcmSource source, int maxFrames) throws IOException {
        int channels = source.channels();
        int rate = source.sampleRate();
        PcmLimiter limiter = new PcmLimiter(rate);
        float[] chunk = new float[CHUNK_FRAMES * channels];
        ByteBuffer out = ByteBuffer.allocateDirect(Math.max(1, maxFrames) * channels * 2).order(ByteOrder.LITTLE_ENDIAN);
        int frames = 0;
        float peak = 0f;
        while (true) {
            int want = Math.min(CHUNK_FRAMES, maxFrames - frames + 1);
            int n = source.read(chunk, want);
            if (n <= 0) {
                break;
            }
            if (frames + n > maxFrames) {
                throw new IOException("clip is longer than " + maxFrames + " frames");
            }
            limiter.process(chunk, n, channels);
            int samples = n * channels;
            for (int i = 0; i < samples; i++) {
                float a = Math.abs(chunk[i]);
                if (a > peak) {
                    peak = a;
                }
            }
            PcmLimiter.toPcm16(chunk, samples, out);
            frames += n;
        }
        if (frames == 0) {
            throw new IOException("clip has no audio");
        }
        out.flip();
        int used = out.remaining();
        if (out.capacity() - used > 4096) { // a short clip must not keep a 5 s buffer alive
            ByteBuffer exact = ByteBuffer.allocateDirect(used).order(ByteOrder.LITTLE_ENDIAN);
            exact.put(out).flip();
            out = exact;
        }
        return new Rendered(out, channels, rate, frames, peak);
    }
}
