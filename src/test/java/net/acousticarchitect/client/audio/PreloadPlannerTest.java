package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

class PreloadPlannerTest {
    @Test
    void idsDifferByMonoAndGain() {
        long a = PreloadPlanner.id(42, true, 1f);
        assertNotEquals(a, PreloadPlanner.id(42, false, 1f));
        assertNotEquals(a, PreloadPlanner.id(42, true, 1.25f));
        assertNotEquals(a, PreloadPlanner.id(43, true, 1f));
        assertEquals(a, PreloadPlanner.id(42, true, 1f));
    }

    @Test
    void scansUntilEverythingIsDone() {
        PreloadPlanner p = new PreloadPlanner();
        assertTrue(p.needsScan(1, 5));
        p.beginPass(1, 5);
        long id = PreloadPlanner.id(1, true, 1f);
        for (int i = 0; i < PreloadPlanner.MAX_ATTEMPTS; i++) {
            assertTrue(p.wantsAttempt(id));
            p.noteAttempt(id);
        }
        assertFalse(p.wantsAttempt(id));
        assertTrue(p.needsScan(1, 5)); // one more pass to find nothing left
        p.beginPass(1, 5);
        assertFalse(p.needsScan(1, 5));
        assertTrue(p.needsScan(2, 5));
        assertTrue(p.needsScan(1, 6));
    }

    @Test
    void decodeBudgetPerPassKeepsScanning() {
        PreloadPlanner p = new PreloadPlanner();
        p.beginPass(1, 1);
        for (int i = 0; i < PreloadPlanner.MAX_DECODES_PER_PASS; i++) {
            assertTrue(p.takeDecode());
        }
        assertFalse(p.takeDecode());
        assertTrue(p.needsScan(1, 1));
        p.beginPass(1, 1);
        assertTrue(p.takeDecode());
    }

    @Test
    void giveUpEndsAClipAndResetRestartsIt() {
        PreloadPlanner p = new PreloadPlanner();
        p.beginPass(1, 1);
        long id = PreloadPlanner.id(9, false, 1f);
        p.giveUp(id);
        assertFalse(p.wantsAttempt(id));
        assertFalse(p.needsScan(1, 1));
        p.reset();
        assertTrue(p.wantsAttempt(id));
        assertTrue(p.needsScan(1, 1));
    }

    @Test
    void steadyStateDecisionsAllocateNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported());
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        PreloadPlanner p = new PreloadPlanner();
        long[] ids = new long[50];
        p.beginPass(7, 3);
        for (int i = 0; i < ids.length; i++) {
            ids[i] = PreloadPlanner.id(i * 31, i % 2 == 0, 1f + (i % 3) * 0.25f);
            p.giveUp(ids[i]);
        }
        int wanted = 0;
        for (int round = 0; round < 5000; round++) {
            wanted += run(p, ids);
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int round = 0; round < 20000; round++) {
            wanted += run(p, ids);
        }
        long used = bean.getThreadAllocatedBytes(tid) - before;
        assertEquals(0, wanted);
        assertTrue(used < 4096, "allocated " + used + " bytes");
    }

    private static int run(PreloadPlanner p, long[] ids) {
        int wanted = 0;
        if (p.needsScan(7, 3)) {
            wanted++;
        }
        for (int i = 0; i < ids.length; i++) {
            if (p.wantsAttempt(ids[i])) {
                wanted++;
            }
        }
        return wanted;
    }
}
