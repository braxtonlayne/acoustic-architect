package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import net.acousticarchitect.core.Fixtures;
import org.junit.jupiter.api.Test;

/** Field-by-field undo of the unapplied draft, with a one-number draft standing in for the inspector. */
class DraftHistoryTest {
    private static final DraftHistory.Ops<int[]> OPS = new DraftHistory.Ops<>() {
        @Override
        public int[] copy(int[] source) {
            return source.clone();
        }

        @Override
        public void assign(int[] from, int[] into) {
            into[0] = from[0];
        }

        @Override
        public boolean same(int[] a, int[] b) {
            return a[0] == b[0];
        }
    };

    private final int[] draft = {0};
    private final DraftHistory<int[]> history = new DraftHistory<>(OPS, draft);
    private long tick;

    /** Makes a change and lets it settle into a step of its own. */
    private void change(int value) {
        draft[0] = value;
        assertTrue(history.observe(draft, tick, false));
        tick += DraftHistory.MERGE_TICKS;
        assertFalse(history.observe(draft, tick, false));
        tick++;
    }

    private void undo() {
        int[] back = history.undo(draft);
        assertNotNull(back);
        draft[0] = back[0];
    }

    private void redo() {
        int[] again = history.redo(draft);
        assertNotNull(again);
        draft[0] = again[0];
    }

    @Test
    void nothingToUndoUntilSomethingChanges() {
        assertFalse(history.observe(draft, 0, false));
        assertFalse(history.canUndo());
        assertFalse(history.canRedo());
        assertNull(history.undo(draft));
        assertNull(history.redo(draft));
    }

    @Test
    void eachSettledChangeIsOneStep() {
        change(1);
        change(2);
        change(3);
        assertEquals(3, history.undoCount());
        undo();
        assertEquals(2, draft[0]);
        undo();
        assertEquals(1, draft[0]);
        undo();
        assertEquals(0, draft[0]);
        assertFalse(history.canUndo());
        redo();
        redo();
        redo();
        assertEquals(3, draft[0]);
        assertFalse(history.canRedo());
        assertEquals(3, history.undoCount());
    }

    @Test
    void aDragIsOneStepHoweverLongItTakes() {
        for (int i = 1; i <= 100; i++) {
            draft[0] = i;
            history.observe(draft, tick++, true);
        }
        // Holding still with the button down does not end the gesture either.
        tick += 100;
        assertFalse(history.observe(draft, tick++, true));
        draft[0] = 250;
        assertTrue(history.observe(draft, tick++, true));
        assertEquals(1, history.undoCount());
        undo();
        assertEquals(0, draft[0], "the whole drag is taken back at once");
    }

    @Test
    void quickChangesMergeAndSlowOnesDoNot() {
        // Typing: a change every few ticks.
        for (int i = 1; i <= 5; i++) {
            draft[0] = i;
            history.observe(draft, tick, false);
            tick += DraftHistory.MERGE_TICKS - 1;
            history.observe(draft, tick, false);
        }
        assertEquals(1, history.undoCount());
        // A pause, then another change: a second step.
        tick += DraftHistory.MERGE_TICKS;
        history.observe(draft, tick++, false);
        draft[0] = 9;
        history.observe(draft, tick++, false);
        assertEquals(2, history.undoCount());
        undo();
        assertEquals(5, draft[0]);
        undo();
        assertEquals(0, draft[0]);
    }

    @Test
    void aNewChangeEmptiesTheRedoSteps() {
        change(1);
        change(2);
        undo();
        assertTrue(history.canRedo());
        change(7);
        assertFalse(history.canRedo());
        assertNull(history.redo(draft));
        undo();
        assertEquals(1, draft[0]);
    }

    @Test
    void aChangeNobodyObservedYetIsStillUndone() {
        change(1);
        // Changed and undone within one tick: observe has not seen 2.
        draft[0] = 2;
        undo();
        assertEquals(1, draft[0]);
        assertTrue(history.canRedo());
        redo();
        assertEquals(2, draft[0]);
        // And an unobserved change means there is nothing to redo into.
        undo();
        draft[0] = 5;
        assertNull(history.redo(draft));
    }

    @Test
    void undoHandsOutACopy() {
        change(1);
        int[] back = history.undo(draft);
        assertNotNull(back);
        back[0] = 99;
        draft[0] = 0;
        int[] again = history.redo(draft);
        assertNotNull(again);
        assertEquals(1, again[0], "scribbling on a returned snapshot must not reach the history");
        assertNotSame(back, again);
    }

    @Test
    void resetForgetsTheStepsAndResyncKeepsThem() {
        change(1);
        change(2);
        // Apply clamps a value: not a step of the player's.
        draft[0] = 3;
        history.resync(draft);
        assertFalse(history.observe(draft, tick++, false));
        assertEquals(2, history.undoCount());
        undo();
        assertEquals(1, draft[0]);

        history.reset(draft);
        assertFalse(history.canUndo());
        assertFalse(history.canRedo());
        assertFalse(history.observe(draft, tick, false));
    }

    @Test
    void theOldestStepsFallOff() {
        DraftHistory<int[]> small = new DraftHistory<>(OPS, draft, 3);
        for (int i = 1; i <= 10; i++) {
            draft[0] = i;
            small.observe(draft, tick, false);
            tick += DraftHistory.MERGE_TICKS;
            small.observe(draft, tick++, false);
        }
        assertEquals(3, small.undoCount());
        for (int expected = 9; expected >= 7; expected--) {
            int[] back = small.undo(draft);
            assertNotNull(back);
            draft[0] = back[0];
            assertEquals(expected, draft[0]);
        }
        assertNull(small.undo(draft));
        assertEquals(64, DraftHistory.DEFAULT_LIMIT);
    }

    @Test
    void watchingAnInspectorDraftAllocatesNothing() {
        InspectorState state = new InspectorState();
        state.load(Fixtures.richZone(Fixtures.allShapes().get(0)));
        DraftHistory<InspectorState> watched = new DraftHistory<>(new DraftHistory.Ops<>() {
            @Override
            public InspectorState copy(InspectorState source) {
                return source.copy();
            }

            @Override
            public void assign(InspectorState from, InspectorState into) {
                into.copyFrom(from);
            }

            @Override
            public boolean same(InspectorState a, InspectorState b) {
                return a.sameAs(b);
            }
        }, state);
        com.sun.management.ThreadMXBean bean =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().getId();
        // One long slider drag: the draft changes every tick with the button held. Only the first change of the
        // gesture makes a snapshot; the idle ticks after it compare and nothing else.
        for (int i = 0; i < 20_000; i++) {
            state.priority = i % 100;
            state.volume = (i % 200) * 0.01f;
            watched.observe(state, i, true);
            watched.observe(state, i, true);
        }
        int calls = 200_000;
        long before = bean.getThreadAllocatedBytes(thread);
        for (int i = 0; i < calls; i++) {
            state.priority = i % 100;
            state.volume = (i % 200) * 0.01f;
            watched.observe(state, i, true);
            watched.observe(state, i, true);
        }
        long bytes = (bean.getThreadAllocatedBytes(thread) - before) / calls;
        assertEquals(0, bytes, "bytes allocated per observed tick");
        assertEquals(1, watched.undoCount());
    }
}
