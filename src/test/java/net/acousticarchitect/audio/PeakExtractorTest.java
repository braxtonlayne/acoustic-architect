package net.acousticarchitect.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

class PeakExtractorTest {
    private static float[] brute(PcmClip ref, long start, long end, int buckets) {
        long n = end - start;
        float[] out = new float[buckets * 2];
        int ch = ref.channels();
        for (int b = 0; b < buckets; b++) {
            long from = (b * n + buckets - 1) / buckets;
            long to = ((b + 1) * n + buckets - 1) / buckets;
            float min = Float.POSITIVE_INFINITY;
            float max = Float.NEGATIVE_INFINITY;
            for (long f = from; f < to; f++) {
                for (int c = 0; c < ch; c++) {
                    float v = ref.interleaved()[(int) ((start + f) * ch + c)];
                    min = Math.min(min, v);
                    max = Math.max(max, v);
                }
            }
            if (min <= max) {
                out[b * 2] = min;
                out[b * 2 + 1] = max;
            }
        }
        return out;
    }

    @Test
    void matchesBruteForceOnBothFixtures() throws Exception {
        for (String fx : new String[] {TestAudio.STEREO_OGG, TestAudio.SWEEP_OGG, TestAudio.LONG_OGG}) {
            PcmClip ref = TestAudio.reference(fx);
            long total = ref.frames();
            long[][] ranges = {{0, -1}, {1234, 50001}, {total / 2, total}, {5, 5 + 100}};
            for (long[] r : ranges) {
                long end = r[1] < 0 ? total : Math.min(r[1], total);
                for (int buckets : new int[] {1, 7, 100, 512, 4096}) {
                    ByteBuffer buf = TestAudio.direct(fx);
                    try {
                        float[] got = PeakExtractor.extract(buf, r[0], r[1], buckets, () -> false);
                        float[] want = brute(ref, r[0], end, buckets);
                        assertEquals(buckets * 2, got.length);
                        for (int i = 0; i < want.length; i++) {
                            assertEquals(want[i], got[i], 1e-6f, fx + " range " + r[0] + ".." + end + " buckets " + buckets + " idx " + i);
                        }
                        for (int b = 0; b < buckets; b++) {
                            assertTrue(got[2 * b] <= got[2 * b + 1]);
                            assertTrue(got[2 * b] >= -1f && got[2 * b + 1] <= 1f);
                        }
                        float[] viaClip = PeakExtractor.extract(ref, r[0], r[1], buckets, null);
                        org.junit.jupiter.api.Assertions.assertArrayEquals(got, viaClip, 1e-6f);
                    } finally {
                        MemoryUtil.memFree(buf);
                    }
                }
            }
        }
    }

    @Test
    void cancellationStopsEarly() throws Exception {
        ByteBuffer buf = TestAudio.direct(TestAudio.LONG_OGG);
        try {
            AtomicInteger polls = new AtomicInteger();
            assertThrows(CancellationException.class,
                    () -> PeakExtractor.extract(buf, 0, -1, 256, () -> polls.incrementAndGet() > 3));
            // 8 s mono @ 22.05k = 176400 frames = 44 chunks of 4096; cancelled on the 4th poll
            assertEquals(4, polls.get());
            AtomicInteger first = new AtomicInteger();
            assertThrows(CancellationException.class,
                    () -> PeakExtractor.extract(buf, 0, -1, 16, () -> first.incrementAndGet() > 0));
            assertEquals(1, first.get());
        } finally {
            MemoryUtil.memFree(buf);
        }
    }

    @Test
    void rejectsBadBucketCounts() {
        ByteBuffer buf = TestAudio.direct(TestAudio.SWEEP_OGG);
        try {
            assertThrows(IllegalArgumentException.class, () -> PeakExtractor.extract(buf, 0, -1, 0, null));
            assertThrows(IllegalArgumentException.class, () -> PeakExtractor.extract(buf, 0, -1, 4097, null));
        } finally {
            MemoryUtil.memFree(buf);
        }
    }
}
