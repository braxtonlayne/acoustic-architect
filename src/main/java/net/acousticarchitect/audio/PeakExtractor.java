package net.acousticarchitect.audio;

import java.nio.ByteBuffer;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/**
 * Min/max waveform peaks for the clipper GUI. Streams the audio through the decoder in 4096-frame chunks (a long file
 * is never decoded into one array) and checks {@code cancelled} between chunks. Designed to run off-thread; the only
 * allocations are the result and one chunk buffer. Stateless and thread-safe.
 */
public final class PeakExtractor {
    public static final int MAX_BUCKETS = 4096;
    private static final int CHUNK_FRAMES = 4096;

    private PeakExtractor() {
    }

    /**
     * Peaks of frames {@code [startFrame, endFrame)} of an Ogg Vorbis file ({@code endFrame < 0} = to the end).
     *
     * @return {@code 2*buckets} floats: {@code min0, max0, min1, max1, ...} over all channels combined; buckets
     *         without any frame (range shorter than the bucket count) are 0/0
     * @throws CancellationException when {@code cancelled} turned true
     */
    public static float[] extract(ByteBuffer directOgg, long startFrame, long endFrame, int buckets,
                                  BooleanSupplier cancelled) throws AudioFormatException {
        checkBuckets(buckets);
        VorbisDecoder.VorbisInfo info = VorbisDecoder.probe(directOgg);
        ClipSpec spec = new ClipSpec(Math.max(0, startFrame), endFrame, 0, false, false, 1f, 0).clampTo(info.totalFrames());
        try (ClippedVorbisStream s = ClippedVorbisStream.open(directOgg, false, spec)) {
            return extract(s, spec.endFrame() - spec.startFrame(), buckets, cancelled);
        }
    }

    /** Peaks of a decoded clip over {@code [startFrame, endFrame)}. */
    public static float[] extract(PcmClip clip, long startFrame, long endFrame, int buckets, BooleanSupplier cancelled) {
        checkBuckets(buckets);
        ClipSpec spec = new ClipSpec(Math.max(0, startFrame), endFrame, 0, false, false, 1f, 0).clampTo(clip.frames());
        try (ClippedPcmStream s = ClippedPcmStream.of(clip, spec)) {
            return extract(s, spec.endFrame() - spec.startFrame(), buckets, cancelled);
        }
    }

    /**
     * Consumes exactly {@code frames} frames from the source's current position (or fewer if it ends) and buckets
     * them. The source is not closed.
     */
    public static float[] extract(PcmSource source, long frames, int buckets, BooleanSupplier cancelled) {
        checkBuckets(buckets);
        float[] result = new float[buckets * 2];
        if (frames <= 0) {
            return result;
        }
        int ch = source.channels();
        float[] chunk = new float[CHUNK_FRAMES * ch];
        int bucket = 0;
        long bucketEnd = boundary(1, frames, buckets);
        float min = Float.POSITIVE_INFINITY;
        float max = Float.NEGATIVE_INFINITY;
        long index = 0;
        while (index < frames) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                throw new CancellationException("peak extraction cancelled");
            }
            int got = source.read(chunk, (int) Math.min(CHUNK_FRAMES, frames - index));
            if (got <= 0) {
                break;
            }
            int i = 0;
            for (int f = 0; f < got; f++, index++) {
                while (index >= bucketEnd && bucket < buckets - 1) {
                    flush(result, bucket, min, max);
                    min = Float.POSITIVE_INFINITY;
                    max = Float.NEGATIVE_INFINITY;
                    bucket++;
                    bucketEnd = boundary(bucket + 1, frames, buckets);
                }
                for (int c = 0; c < ch; c++) {
                    float v = chunk[i++];
                    if (v < min) {
                        min = v;
                    }
                    if (v > max) {
                        max = v;
                    }
                }
            }
        }
        flush(result, bucket, min, max);
        return result;
    }

    /** First frame index NOT in bucket {@code b-1}, i.e. ceil(b * frames / buckets). */
    private static long boundary(int b, long frames, int buckets) {
        return (b * frames + buckets - 1) / buckets;
    }

    private static void flush(float[] result, int bucket, float min, float max) {
        if (min <= max) {
            result[bucket * 2] = min;
            result[bucket * 2 + 1] = max;
        }
    }

    private static void checkBuckets(int buckets) {
        if (buckets < 1 || buckets > MAX_BUCKETS) {
            throw new IllegalArgumentException("buckets must be 1.." + MAX_BUCKETS + ": " + buckets);
        }
    }
}
