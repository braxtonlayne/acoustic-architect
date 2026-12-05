package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** Mandate: a path search allocates nothing once the finder exists, found or not. */
class SoundPathFinderAllocationTest {
    @Test
    void searchesAllocateAboutNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported());
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        // Fields, not captured locals changing per call: the lambdas are made once, outside the measured loop.
        OcclusionRay.Solids open = (x, y, z) -> y < 0 || (z == 3 && x >= -10 && x <= 10 && !(x == 2 && y <= 1));
        OcclusionRay.Solids closed = (x, y, z) -> y < 0 || (z == 3 && x >= -10 && x <= 10);
        SoundPathFinder finder = new SoundPathFinder();
        int found = 0;
        for (int i = 0; i < 3000; i++) {
            found += finder.find(open, 0, 1, 6, 0, 1, 0, 6.0) ? 1 : 0;
            found += finder.find(closed, 0, 1, 6, 0, 1, 0, 6.0) ? 1 : 0;
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 4000; i++) {
            found += finder.find(open, 0, 1, 6, 0, 1, 0, 6.0) ? 1 : 0;
            found += finder.find(closed, 0, 1, 6, 0, 1, 0, 6.0) ? 1 : 0;
        }
        long perSearch = (bean.getThreadAllocatedBytes(tid) - before) / 8000;
        assertTrue(found > 0);
        assertTrue(perSearch <= 8, "allocated " + perSearch + " bytes per search");
    }
}
