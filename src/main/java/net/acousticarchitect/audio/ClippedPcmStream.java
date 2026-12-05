package net.acousticarchitect.audio;

/**
 * {@link PcmSource} over a fully decoded {@link PcmClip} with exactly the same clip / loop / downmix / gain / fade
 * semantics as {@link ClippedVorbisStream}. Holds no native resources. Not thread-safe.
 */
public final class ClippedPcmStream implements PcmSource {
    private final PcmClip clip;
    private final ClipEngine engine;
    private boolean closed;

    private ClippedPcmStream(PcmClip clip, ClipSpec spec) {
        this.clip = clip;
        this.engine = new ClipEngine(new ClipRaw(clip), spec);
        this.engine.restart();
    }

    public static ClippedPcmStream of(PcmClip clip, ClipSpec spec) {
        return new ClippedPcmStream(clip, spec);
    }

    public PcmClip clip() {
        return clip;
    }

    @Override
    public int channels() {
        return engine.channels();
    }

    @Override
    public int sampleRate() {
        return clip.sampleRate();
    }

    @Override
    public long totalFrames() {
        return clip.frames();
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
        closed = true;
    }

    private static final class ClipRaw implements RawSource {
        private final float[] data;
        private final int channels;
        private final int frames;
        private int pos;

        ClipRaw(PcmClip clip) {
            this.data = clip.interleaved();
            this.channels = clip.channels();
            this.frames = clip.frames();
        }

        @Override
        public int rawChannels() {
            return channels;
        }

        @Override
        public long totalFrames() {
            return frames;
        }

        @Override
        public boolean seek(long frame) {
            if (frame < 0 || frame > frames) {
                return false;
            }
            pos = (int) frame;
            return true;
        }

        @Override
        public int read(float[] dst, int dstOffset, int want, boolean mono) {
            int n = Math.min(want, frames - pos);
            if (n <= 0) {
                return 0;
            }
            if (mono) {
                Downmix.stereoToMono(data, pos, n, dst, dstOffset);
            } else {
                System.arraycopy(data, pos * channels, dst, dstOffset, n * channels);
            }
            pos += n;
            return n;
        }
    }
}
