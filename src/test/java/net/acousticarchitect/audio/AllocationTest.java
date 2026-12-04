package net.acousticarchitect.audio;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

/** Mandate: the decode + limiter hot path allocates (almost) nothing once warm. */
class AllocationTest {
    private static final int FRAMES = 1024;

    @Test
    void loopingVorbisStreamPlusLimiterAllocatesNothing() throws Exception {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported());
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();

        // gain + fades + downmix paths all exercised; the loop wraps (and seeks) many times
        ClipSpec spec = new ClipSpec(1234, 100_001, 5000, true, false, 2.5f, 200);
        ByteBuffer buf = TestAudio.direct(TestAudio.STEREO_OGG);
        try (ClippedVorbisStream s = ClippedVorbisStream.open(buf, true, spec)) {
            PcmLimiter limiter = new PcmLimiter(s.sampleRate());
            float[] out = new float[FRAMES * s.channels()];
            for (int i = 0; i < 3000; i++) { // warm-up: JIT and class loading
                int n = s.read(out, FRAMES);
                limiter.process(out, n, s.channels());
            }
            long before = bean.getThreadAllocatedBytes(tid);
            long t0 = System.nanoTime();
            for (int i = 0; i < 2000; i++) {
                int n = s.read(out, FRAMES);
                limiter.process(out, n, s.channels());
            }
            long ns = System.nanoTime() - t0;
            long allocated = bean.getThreadAllocatedBytes(tid) - before;
            System.out.println("AUDIO-PERF stereo loop+limiter: " + (ns / 2000) + " ns per 1024-frame read, allocated "
                    + allocated + " bytes over 2000 reads");
            assertTrue(allocated < 1024, "allocated " + allocated + " bytes");
        }

        ByteBuffer mono = TestAudio.direct(TestAudio.LONG_OGG);
        try (ClippedVorbisStream s = ClippedVorbisStream.open(mono, true, new ClipSpec(0, 90_000, 30_000, true, true, 1f, 0))) {
            PcmLimiter limiter = new PcmLimiter(s.sampleRate());
            float[] out = new float[FRAMES];
            for (int i = 0; i < 3000; i++) {
                limiter.process(out, s.read(out, FRAMES), 1);
            }
            long before = bean.getThreadAllocatedBytes(tid);
            long t0 = System.nanoTime();
            for (int i = 0; i < 2000; i++) {
                limiter.process(out, s.read(out, FRAMES), 1);
            }
            long ns = System.nanoTime() - t0;
            long allocated = bean.getThreadAllocatedBytes(tid) - before;
            System.out.println("AUDIO-PERF mono loop+limiter: " + (ns / 2000) + " ns per 1024-frame read, allocated "
                    + allocated + " bytes over 2000 reads");
            assertTrue(allocated < 1024, "allocated " + allocated + " bytes");
        }

        PcmClip clip = TestAudio.reference(TestAudio.STEREO_OGG);
        try (ClippedPcmStream s = ClippedPcmStream.of(clip, new ClipSpec(0, -1, 0, true, true, 1f, 64))) {
            PcmLimiter limiter = new PcmLimiter(s.sampleRate());
            float[] out = new float[FRAMES];
            for (int i = 0; i < 3000; i++) {
                limiter.process(out, s.read(out, FRAMES), 1);
            }
            long before = bean.getThreadAllocatedBytes(tid);
            for (int i = 0; i < 2000; i++) {
                limiter.process(out, s.read(out, FRAMES), 1);
            }
            long allocated = bean.getThreadAllocatedBytes(tid) - before;
            System.out.println("AUDIO-PERF decoded-clip loop+limiter allocated " + allocated + " bytes over 2000 reads");
            assertTrue(allocated < 1024, "allocated " + allocated + " bytes");
        }
    }
}
