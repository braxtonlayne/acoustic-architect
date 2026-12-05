package net.acousticarchitect.audio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Streams a clip of an Ogg Vorbis file straight from a direct buffer holding the whole compressed file
 * ({@code stb_vorbis_open_memory}); PCM is decoded on demand in 32 KB chunks, so a ten-minute file costs only its
 * compressed size. Seeks are sample-exact ({@code stb_vorbis_seek}). Sources with more than two channels are mixed
 * down to stereo by stb_vorbis. Gain and fades are applied here; the limiter is the caller's job.
 *
 * <p>Thread-safety: a stream is used by one thread at a time. {@link #read} allocates nothing. {@link #close()} must
 * be called; it frees the decoder, and the buffer too if the stream owns it.
 */
public final class ClippedVorbisStream implements PcmSource {
    /** Floats per decode call (32 KB of PCM). */
    static final int CHUNK_FLOATS = 8192;

    private final ByteBuffer data;
    private final boolean ownsBuffer;
    private final VorbisRaw raw;
    private final ClipEngine engine;
    private final int sampleRate;
    private boolean closed;

    private ClippedVorbisStream(ByteBuffer data, boolean ownsBuffer, VorbisRaw raw, int sampleRate, ClipSpec spec) {
        this.data = data;
        this.ownsBuffer = ownsBuffer;
        this.raw = raw;
        this.sampleRate = sampleRate;
        this.engine = new ClipEngine(raw, spec);
    }

    /**
     * Memory-maps {@code file} and opens it; the mapping is released on {@link #close()}.
     *
     * @throws IOException          the file cannot be read
     * @throws AudioFormatException the file is not valid Ogg Vorbis
     */
    public static ClippedVorbisStream openFile(Path file, ClipSpec spec) throws IOException, AudioFormatException {
        ByteBuffer mapped;
        try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
            long size = ch.size();
            if (size <= 0 || size > Integer.MAX_VALUE) {
                throw new AudioFormatException("Audio file has an unsupported size: " + size + " bytes");
            }
            mapped = ch.map(FileChannel.MapMode.READ_ONLY, 0, size);
        }
        return open(mapped, true, spec);
    }

    /**
     * Opens a stream over {@code directBuffer} (position..limit is the whole Ogg file); the buffer must stay valid and
     * unmodified while the stream is open.
     *
     * @param ownsBuffer true if {@link #close()} (or a failed open) should free the buffer: unmap a
     *                   {@code MappedByteBuffer}, otherwise {@code MemoryUtil.memFree} (so it must come from
     *                   {@code memAlloc})
     * @throws AudioFormatException the data is not valid Ogg Vorbis
     */
    public static ClippedVorbisStream open(ByteBuffer directBuffer, boolean ownsBuffer, ClipSpec spec)
            throws AudioFormatException {
        VorbisRaw raw = null;
        try {
            raw = VorbisRaw.open(directBuffer);
            ClippedVorbisStream s = new ClippedVorbisStream(directBuffer, ownsBuffer, raw, raw.sampleRate, spec);
            if (!s.engine.restart()) {
                throw new AudioFormatException("Could not seek to frame " + spec.startFrame() + " of the Ogg Vorbis stream");
            }
            return s;
        } catch (AudioFormatException | RuntimeException e) {
            if (raw != null) {
                raw.close();
            }
            if (ownsBuffer) {
                NativeBuffers.release(directBuffer);
            }
            throw e;
        }
    }

    @Override
    public int channels() {
        return engine.channels();
    }

    @Override
    public int sampleRate() {
        return sampleRate;
    }

    @Override
    public long totalFrames() {
        return raw.total;
    }

    @Override
    public long positionFrame() {
        return engine.position();
    }

    @Override
    public int read(float[] out, int maxFrames) {
        if (closed) {
            throw new IllegalStateException("stream is closed");
        }
        return engine.read(out, maxFrames);
    }

    @Override
    public boolean seekTimeline(long elapsedFrames) {
        if (closed) {
            throw new IllegalStateException("stream is closed");
        }
        return engine.seekTimeline(elapsedFrames);
    }

    @Override
    public boolean isEof() {
        return engine.isEof();
    }

    @Override
    public void restart() {
        if (closed) {
            throw new IllegalStateException("stream is closed");
        }
        engine.restart();
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        raw.close();
        if (ownsBuffer) {
            NativeBuffers.release(data);
        }
    }

    /** stb_vorbis decoder with a chunk cache; implements the raw frame-addressed view the engine needs. */
    static final class VorbisRaw implements RawSource {
        private long handle;
        private final FloatBuffer decodeBuf;
        private final float[] chunk;
        private final int channels;
        final int sampleRate;
        final long total;
        /** Source frame of {@code chunk[0]}. */
        private long chunkStart;
        private int bufPos;
        private int bufLen;

        private VorbisRaw(long handle, int channels, int sampleRate, long total) {
            this.handle = handle;
            this.channels = channels;
            this.sampleRate = sampleRate;
            this.total = total;
            this.decodeBuf = MemoryUtil.memAllocFloat(CHUNK_FLOATS);
            this.chunk = new float[CHUNK_FLOATS];
        }

        static VorbisRaw open(ByteBuffer data) throws AudioFormatException {
            if (data == null || !data.isDirect()) {
                throw new IllegalArgumentException("Ogg data must be in a direct ByteBuffer");
            }
            if (!data.hasRemaining()) {
                throw new AudioFormatException("Ogg data is empty");
            }
            try (MemoryStack stack = MemoryStack.stackPush()) {
                java.nio.IntBuffer err = stack.mallocInt(1);
                long h = STBVorbis.stb_vorbis_open_memory(data, err, null);
                if (h == 0L) {
                    throw new AudioFormatException("Not a valid Ogg Vorbis file (stb_vorbis error " + err.get(0) + ")");
                }
                STBVorbisInfo info = STBVorbisInfo.malloc(stack);
                STBVorbis.stb_vorbis_get_info(h, info);
                int ch = info.channels();
                int rate = info.sample_rate();
                long total = STBVorbis.stb_vorbis_stream_length_in_samples(h) & 0xFFFFFFFFL;
                if (ch < 1 || rate <= 0) {
                    STBVorbis.stb_vorbis_close(h);
                    throw new AudioFormatException("Ogg Vorbis stream reports " + ch + " channels at " + rate + " Hz");
                }
                return new VorbisRaw(h, Math.min(ch, 2), rate, total);
            }
        }

        @Override
        public int rawChannels() {
            return channels;
        }

        @Override
        public long totalFrames() {
            return total;
        }

        @Override
        public boolean seek(long frame) {
            long chunkEnd = chunkStart + bufLen;
            if (frame >= chunkStart && frame < chunkEnd && bufLen > 0) {
                bufPos = (int) (frame - chunkStart);
                return true;
            }
            if (frame == chunkEnd && bufLen > 0) {
                bufPos = bufLen; // the decoder already sits exactly there
                return true;
            }
            if (frame < 0 || frame > total) {
                return false;
            }
            boolean ok;
            if (frame == 0) {
                ok = STBVorbis.stb_vorbis_seek_start(handle);
            } else {
                ok = STBVorbis.stb_vorbis_seek(handle, (int) frame);
            }
            bufPos = 0;
            bufLen = 0;
            chunkStart = frame;
            return ok;
        }

        @Override
        public int read(float[] dst, int dstOffset, int frames, boolean mono) {
            if (bufPos >= bufLen && !refill()) {
                return 0;
            }
            int n = Math.min(frames, bufLen - bufPos);
            if (mono) {
                Downmix.stereoToMono(chunk, bufPos, n, dst, dstOffset);
            } else {
                System.arraycopy(chunk, bufPos * channels, dst, dstOffset, n * channels);
            }
            bufPos += n;
            return n;
        }

        private boolean refill() {
            chunkStart += bufLen;
            bufPos = 0;
            bufLen = 0;
            decodeBuf.clear();
            int n = STBVorbis.stb_vorbis_get_samples_float_interleaved(handle, channels, decodeBuf);
            if (n <= 0) {
                return false;
            }
            decodeBuf.get(0, chunk, 0, n * channels);
            bufLen = n;
            return true;
        }

        void close() {
            if (handle != 0L) {
                STBVorbis.stb_vorbis_close(handle);
                handle = 0L;
                MemoryUtil.memFree(decodeBuf);
            }
        }
    }
}
