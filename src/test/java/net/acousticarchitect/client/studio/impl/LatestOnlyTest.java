package net.acousticarchitect.client.studio.impl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import net.acousticarchitect.audio.PeakExtractor;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

class LatestOnlyTest {
    @Test
    void newerRequestCancelsOlderOnes() {
        LatestOnly jobs = new LatestOnly();
        long a = jobs.next();
        BooleanSupplier ca = jobs.cancelled(a, () -> false);
        assertFalse(ca.getAsBoolean());
        assertTrue(jobs.isCurrent(a));
        long b = jobs.next();
        assertTrue(ca.getAsBoolean());
        assertFalse(jobs.isCurrent(a));
        assertTrue(jobs.isCurrent(b));
        BooleanSupplier cb = jobs.cancelled(b, () -> false);
        assertFalse(cb.getAsBoolean());
        jobs.cancelAll();
        assertTrue(cb.getAsBoolean());
    }

    @Test
    void extraConditionAlsoCancels() {
        LatestOnly jobs = new LatestOnly();
        boolean[] closed = {false};
        BooleanSupplier c = jobs.cancelled(jobs.next(), () -> closed[0]);
        assertFalse(c.getAsBoolean());
        closed[0] = true;
        assertTrue(c.getAsBoolean());
    }

    @Test
    void aRunningPeakExtractionStopsWhenANewerRequestStarts() throws Exception {
        ByteBuffer ogg = Fixtures.direct(Fixtures.bytes(Fixtures.LONG_OGG));
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            LatestOnly jobs = new LatestOnly();
            long first = jobs.next();
            BooleanSupplier cancelled = jobs.cancelled(first, () -> false);
            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            AtomicInteger checks = new AtomicInteger();
            Future<float[]> running = pool.submit(() -> PeakExtractor.extract(ogg, 0, -1, 200, () -> {
                if (checks.incrementAndGet() == 2) {
                    started.countDown();
                    try {
                        release.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return cancelled.getAsBoolean();
            }));
            assertTrue(started.await(10, TimeUnit.SECONDS));
            long second = jobs.next(); // the view asked again while the first was still working
            release.countDown();
            Exception e = assertThrows(java.util.concurrent.ExecutionException.class, () -> running.get(10, TimeUnit.SECONDS));
            assertTrue(e.getCause() instanceof CancellationException);
            assertTrue(jobs.isCurrent(second));

            float[] fresh = PeakExtractor.extract(ogg, 0, -1, 200, jobs.cancelled(second, () -> false));
            assertArrayEquals(PeakExtractor.extract(ogg, 0, -1, 200, () -> false), fresh);
        } finally {
            pool.shutdownNow();
            MemoryUtil.memFree(ogg);
        }
    }
}
