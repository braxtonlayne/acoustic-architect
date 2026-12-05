package net.acousticarchitect.server.trigger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Thunder start/end detection: edges only, and none for the state a world loads in. */
class BooleanEdgeTest {
    @Test
    void firstValueIsNotAnEdge() {
        BooleanEdge storm = new BooleanEdge();
        assertFalse(storm.update(true), "loading during a storm is not a thunder start");
        assertTrue(storm.value());
        assertFalse(storm.update(true));
        assertTrue(storm.update(false), "thunder end");
        assertFalse(storm.update(false));
        assertTrue(storm.update(true), "thunder start");
        assertFalse(new BooleanEdge().update(false));
    }
}
