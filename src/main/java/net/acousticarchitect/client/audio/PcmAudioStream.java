package net.acousticarchitect.client.audio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.annotation.Nullable;
import javax.sound.sampled.AudioFormat;
import net.acousticarchitect.audio.PcmLimiter;
import net.acousticarchitect.audio.PcmSource;
import net.minecraft.client.sounds.AudioStream;
import org.lwjgl.system.MemoryUtil;

/**
 * Feeds a {@link PcmSource} to Minecraft's sound engine as a streaming {@link AudioStream}. Every buffer passes the
 * {@link PcmLimiter} (peak at most -0.5 dBFS) before it is converted to 16-bit, so no clip, gain or pitch setting can
 * produce an earrape spike. Reads reuse one direct buffer and one float scratch array: no allocation once warm.
 *
 * <p>The sound engine's channel copies each buffer into OpenAL straight after {@link #read}, so handing back the same
 * buffer every time is safe. Used by one thread at a time (created on a worker, then read and closed by the sound
 * thread); the counters are volatile for diagnostics.
 */
public final class PcmAudioStream implements AudioStream {
    /** How many buffer sizes {@link #recentBytes} remembers: twice what the engine keeps queued. Power of two. */
    public static final int RECENT_READS = 8;

    private final PcmSource source;
    private final PcmLimiter limiter;
    private final AudioFormat format;
    private final int channels;
    private float[] scratch = new float[0];
    @Nullable
    private ByteBuffer out;
    private volatile boolean eof;
    private volatile long bytesStreamed;
    /** Sizes in bytes of the last {@link #RECENT_READS} buffers handed out (a ring; reading thread only). */
    private final int[] recentReads = new int[RECENT_READS];
    private int readCount;
    private volatile float peak;
    private volatile boolean closed;
    @Nullable
    private Runnable onClose;

    public PcmAudioStream(PcmSource source) {
        this.source = source;
        this.channels = source.channels();
        this.limiter = new PcmLimiter(source.sampleRate());
        this.format = new AudioFormat(source.sampleRate(), 16, channels, true, false);
    }

    /** Runs once when the stream is closed (on the closing thread). Set before the stream is handed to the engine. */
    public void setOnClose(Runnable onClose) {
        this.onClose = onClose;
    }

    @Override
    public AudioFormat getFormat() {
        return format;
    }

    /** Returns up to {@code size} bytes of 16-bit little-endian PCM, or null at the end of the stream. */
    @Nullable
    @Override
    public ByteBuffer read(int size) throws IOException {
        if (closed || eof) {
            return null;
        }
        int frameBytes = 2 * channels;
        int frames = size / frameBytes;
        if (frames <= 0) {
            return null;
        }
        if (scratch.length < frames * channels) {
            scratch = new float[frames * channels];
        }
        ByteBuffer buf = out;
        if (buf == null || buf.capacity() < frames * frameBytes) {
            if (buf != null) {
                MemoryUtil.memFree(buf);
            }
            buf = MemoryUtil.memAlloc(frames * frameBytes).order(ByteOrder.LITTLE_ENDIAN);
            out = buf;
        }
        int n = source.read(scratch, frames);
        if (n <= 0) {
            eof = true;
            return null;
        }
        limiter.process(scratch, n, channels);
        int samples = n * channels;
        float p = peak;
        for (int i = 0; i < samples; i++) {
            float a = Math.abs(scratch[i]);
            if (a > p) {
                p = a;
            }
        }
        peak = p;
        buf.clear();
        PcmLimiter.toPcm16(scratch, samples, buf);
        buf.flip();
        recentReads[readCount++ & (RECENT_READS - 1)] = samples * 2;
        bytesStreamed += (long) samples * 2L;
        if (source.isEof()) {
            eof = true;
        }
        return buf;
    }

    /** True once the last data has been handed out (OpenAL may still be playing the queued buffers). */
    public boolean isEof() {
        return eof;
    }

    /** Total PCM bytes handed to OpenAL so far. */
    public long bytesStreamed() {
        return bytesStreamed;
    }

    /**
     * Bytes in the last {@code buffers} buffers handed out, i.e. the audio sitting in an OpenAL queue of that many
     * buffers; {@code -1} when that is more than was read or remembered. Call on the thread that reads the stream
     * (the sound thread), where it is consistent with {@link #bytesStreamed}. Never allocates.
     */
    public long recentBytes(int buffers) {
        if (buffers < 0 || buffers > RECENT_READS || buffers > readCount) {
            return -1L;
        }
        long sum = 0L;
        for (int i = 1; i <= buffers; i++) {
            sum += recentReads[(readCount - i) & (RECENT_READS - 1)];
        }
        return sum;
    }

    /** Largest absolute sample (after the limiter) handed out so far, as a linear value. */
    public float peak() {
        return peak;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        source.close();
        if (out != null) {
            MemoryUtil.memFree(out);
            out = null;
        }
        Runnable r = onClose;
        if (r != null) {
            onClose = null;
            r.run();
        }
    }
}
