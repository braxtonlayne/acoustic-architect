package net.acousticarchitect.server.trigger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.UUID;
import net.acousticarchitect.core.binding.BindingTrigger;
import org.junit.jupiter.api.Test;

class CooldownTrackerTest {
    private static final UUID ID = new UUID(1, 2);
    private static final BindingTrigger HURT = BindingTrigger.ENTITY_HURT;
    private static final BindingTrigger DEATH = BindingTrigger.ENTITY_DEATH;

    @Test
    void suppressesInsideTheWindowOnly() {
        CooldownTracker t = new CooldownTracker();
        assertTrue(t.tryFire(ID, HURT, 100, 20));
        assertFalse(t.tryFire(ID, HURT, 119, 20));
        assertFalse(t.isReady(ID, HURT, 119, 20));
        assertTrue(t.isReady(ID, HURT, 120, 20));
        assertTrue(t.tryFire(ID, HURT, 120, 20));
    }

    @Test
    void zeroCooldownStoresNothing() {
        CooldownTracker t = new CooldownTracker();
        assertTrue(t.tryFire(ID, HURT, 5, 0));
        assertTrue(t.tryFire(ID, HURT, 5, 0));
        assertEquals(0, t.size());
    }

    @Test
    void clockGoingBackwardsNeverLocksOut() {
        CooldownTracker t = new CooldownTracker();
        assertTrue(t.tryFire(ID, HURT, 1000, 50));
        assertTrue(t.tryFire(ID, HURT, 10, 50));
    }

    @Test
    void forgetResets() {
        CooldownTracker t = new CooldownTracker();
        t.tryFire(ID, HURT, 1, 100);
        t.forget(ID);
        assertTrue(t.tryFire(ID, HURT, 2, 100));
    }

    @Test
    void eachTriggerCoolsDownOnItsOwn() {
        CooldownTracker t = new CooldownTracker();
        assertTrue(t.tryFire(ID, HURT, 100, 60), "the killing blow's hurt");
        assertTrue(t.tryFire(ID, DEATH, 100, 60), "the death in the same tick is not held back by the hurt");
        assertFalse(t.tryFire(ID, HURT, 130, 60));
        assertFalse(t.tryFire(ID, DEATH, 130, 60));
        assertTrue(t.isReady(ID, BindingTrigger.REDSTONE_FALLING, 130, 60));
        assertEquals(1, t.size(), "one entry per binding, not per trigger");
    }

    @Test
    void forgetDropsEveryTrigger() {
        CooldownTracker t = new CooldownTracker();
        t.tryFire(ID, HURT, 1, 100);
        t.tryFire(ID, DEATH, 1, 100);
        t.forget(ID);
        assertTrue(t.tryFire(ID, HURT, 2, 100));
        assertTrue(t.tryFire(ID, DEATH, 2, 100));
    }

    @Test
    void checksAreAllocationFreeOnceTheBindingHasFired() {
        CooldownTracker t = new CooldownTracker();
        t.tryFire(ID, HURT, 0, 5);
        int fired = 0;
        for (int i = 0; i < 20_000; i++) {
            fired += t.tryFire(ID, i % 2 == 0 ? HURT : DEATH, i, 5) ? 1 : 0;
        }
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 20_000; i < 120_000; i++) {
            fired += t.tryFire(ID, i % 2 == 0 ? HURT : DEATH, i, 5) ? 1 : 0;
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        assertTrue(fired > 0);
        assertTrue(allocated < 2048, "allocated " + allocated + " bytes over 100k checks");
    }
}
