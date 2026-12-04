package net.acousticarchitect.server.trigger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class CooldownTrackerTest {
    private static final UUID ID = new UUID(1, 2);

    @Test
    void suppressesInsideTheWindowOnly() {
        CooldownTracker t = new CooldownTracker();
        assertTrue(t.tryFire(ID, 100, 20));
        assertFalse(t.tryFire(ID, 119, 20));
        assertFalse(t.isReady(ID, 119, 20));
        assertTrue(t.isReady(ID, 120, 20));
        assertTrue(t.tryFire(ID, 120, 20));
    }

    @Test
    void zeroCooldownStoresNothing() {
        CooldownTracker t = new CooldownTracker();
        assertTrue(t.tryFire(ID, 5, 0));
        assertTrue(t.tryFire(ID, 5, 0));
        assertEquals(0, t.size());
    }

    @Test
    void clockGoingBackwardsNeverLocksOut() {
        CooldownTracker t = new CooldownTracker();
        assertTrue(t.tryFire(ID, 1000, 50));
        assertTrue(t.tryFire(ID, 10, 50));
    }

    @Test
    void forgetResets() {
        CooldownTracker t = new CooldownTracker();
        t.tryFire(ID, 1, 100);
        t.forget(ID);
        assertTrue(t.tryFire(ID, 2, 100));
    }
}
