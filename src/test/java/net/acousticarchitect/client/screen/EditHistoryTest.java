package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.client.screen.EditHistory.Entry;
import net.acousticarchitect.client.screen.EditHistory.Kind;
import net.acousticarchitect.client.screen.EditHistory.Step;
import org.junit.jupiter.api.Test;

/** The applied-edit history, with strings standing in for zone and binding records. */
class EditHistoryTest {
    /** Begins an undo and has the server accept it. */
    private static Step<String> undo(EditHistory<String> h) {
        Step<String> step = h.beginUndo();
        assertNotNull(step, "there was something to undo");
        assertTrue(h.complete(step, true, null));
        return step;
    }

    private static Step<String> redo(EditHistory<String> h) {
        Step<String> step = h.beginRedo();
        assertNotNull(step, "there was something to redo");
        assertTrue(h.complete(step, true, null));
        return step;
    }

    @Test
    void entriesKnowWhatTheyDid() {
        assertEquals(Kind.CREATE, new Entry<>(null, "a").kind());
        assertEquals(Kind.EDIT, new Entry<>("a", "b").kind());
        assertEquals(Kind.DELETE, new Entry<>("a", null).kind());
        assertThrows(IllegalArgumentException.class, () -> new Entry<String>(null, null));
        assertThrows(IllegalArgumentException.class, () -> new EditHistory<String>(0));
    }

    @Test
    void anEmptyHistoryHasNothingToDo() {
        EditHistory<String> h = new EditHistory<>();
        assertFalse(h.canUndo());
        assertFalse(h.canRedo());
        assertNull(h.beginUndo());
        assertNull(h.beginRedo());
        assertNull(h.peekUndo());
        assertNull(h.peekRedo());
        assertFalse(h.busy());
    }

    @Test
    void undoWalksBackAndRedoWalksForward() {
        EditHistory<String> h = new EditHistory<>();
        h.record(null, "v1");
        h.record("v1", "v2");
        h.record("v2", "v3");
        assertEquals(3, h.undoCount());

        Step<String> step = undo(h);
        // Undoing an edit puts the earlier record back in place of the later one.
        assertEquals("v2", step.restores());
        assertEquals("v3", step.replaces());
        step = undo(h);
        assertEquals("v1", step.restores());
        step = undo(h);
        // Undoing a creation deletes: nothing is restored, the created record is what goes.
        assertNull(step.restores());
        assertEquals("v1", step.replaces());
        assertFalse(h.canUndo());
        assertEquals(3, h.redoCount());

        step = redo(h);
        assertEquals("v1", step.restores());
        assertNull(step.replaces());
        step = redo(h);
        assertEquals("v2", step.restores());
        assertEquals("v1", step.replaces());
        step = redo(h);
        assertEquals("v3", step.restores());
        assertFalse(h.canRedo());
        assertEquals(3, h.undoCount());
    }

    @Test
    void undoingADeleteBringsTheRecordBackAndRedoDeletesItAgain() {
        EditHistory<String> h = new EditHistory<>();
        h.record("zone", null);
        Step<String> step = undo(h);
        assertEquals("zone", step.restores());
        assertNull(step.replaces());
        step = redo(h);
        assertNull(step.restores());
        assertEquals("zone", step.replaces());
    }

    @Test
    void aNewEditDropsTheRedoBranch() {
        EditHistory<String> h = new EditHistory<>();
        h.record(null, "a");
        h.record("a", "b");
        h.record("b", "c");
        undo(h);
        undo(h);
        assertEquals(2, h.redoCount());
        h.record("a", "x");
        assertEquals(0, h.redoCount());
        assertFalse(h.canRedo());
        assertEquals(2, h.size());
        assertEquals(new Entry<>("a", "x"), h.peekUndo());
        Step<String> step = undo(h);
        assertEquals("a", step.restores());
        assertEquals(new Entry<>(null, "a"), h.peekUndo());
    }

    @Test
    void theOldestEntriesFallOffAFullHistory() {
        EditHistory<String> h = new EditHistory<>(4);
        for (int i = 1; i <= 10; i++) {
            h.record("v" + (i - 1), "v" + i);
        }
        assertEquals(4, h.size());
        assertEquals(4, h.undoCount());
        String[] expected = {"v9", "v8", "v7", "v6"};
        for (String e : expected) {
            assertEquals(e, undo(h).restores());
        }
        assertFalse(h.canUndo(), "v5 and older were dropped");
        assertEquals(4, h.redoCount());

        EditHistory<String> standard = new EditHistory<>();
        for (int i = 0; i < 200; i++) {
            standard.record("a" + i, "b" + i);
        }
        assertEquals(EditHistory.DEFAULT_LIMIT, standard.size());
        assertEquals(64, EditHistory.DEFAULT_LIMIT);
    }

    @Test
    void theBoundKeepsTheCursorRightInTheMiddleOfTheHistory() {
        EditHistory<String> h = new EditHistory<>(3);
        h.record(null, "a");
        h.record("a", "b");
        h.record("b", "c");
        undo(h);
        // Recording at the cursor truncates first, so the list never outgrows the bound by more than the new entry.
        h.record("b", "d");
        h.record("d", "e");
        assertEquals(3, h.size());
        assertEquals("d", undo(h).restores());
        assertEquals("b", undo(h).restores());
        assertEquals("a", undo(h).restores());
        assertFalse(h.canUndo());
    }

    @Test
    void aRefusedUndoLeavesTheHistoryAsItWas() {
        EditHistory<String> h = new EditHistory<>();
        h.record(null, "a");
        h.record("a", "b");
        Step<String> step = h.beginUndo();
        assertNotNull(step);
        assertFalse(h.complete(step, false, null), "the server said no");
        assertEquals(2, h.undoCount());
        assertEquals(0, h.redoCount());
        assertEquals(new Entry<>("a", "b"), h.peekUndo());
        assertFalse(h.busy());
        // And it can simply be tried again.
        assertEquals("a", undo(h).restores());
    }

    @Test
    void aRefusedRedoLeavesTheHistoryAsItWas() {
        EditHistory<String> h = new EditHistory<>();
        h.record(null, "a");
        h.record("a", "b");
        undo(h);
        Step<String> step = h.beginRedo();
        assertNotNull(step);
        assertFalse(h.complete(step, false, null));
        assertEquals(1, h.undoCount());
        assertEquals(1, h.redoCount());
        assertEquals("b", redo(h).restores());
    }

    @Test
    void theHistoryIsLockedWhileAStepWaitsForItsAnswer() {
        EditHistory<String> h = new EditHistory<>();
        h.record(null, "a");
        h.record("a", "b");
        Step<String> first = h.beginUndo();
        assertNotNull(first);
        assertTrue(h.busy());
        assertFalse(h.canUndo());
        assertFalse(h.canRedo());
        assertNull(h.beginUndo(), "one step at a time");
        assertNull(h.beginRedo());
        assertTrue(h.complete(first, true, null));
        assertFalse(h.busy());
        assertTrue(h.canUndo());
        assertTrue(h.canRedo());
    }

    @Test
    void anAnswerToAnAbandonedStepIsIgnored() {
        EditHistory<String> h = new EditHistory<>();
        h.record(null, "a");
        Step<String> lost = h.beginUndo();
        assertNotNull(lost);
        h.abandon();
        assertFalse(h.busy());
        assertEquals(1, h.undoCount());
        assertFalse(h.complete(lost, true, null), "a late answer must not move the cursor");
        assertEquals(1, h.undoCount());
        // The same goes for an answer that arrives after a newer step began.
        Step<String> next = h.beginUndo();
        assertNotNull(next);
        assertFalse(h.complete(lost, true, null));
        assertTrue(h.busy());
        assertTrue(h.complete(next, true, null));
        assertEquals(0, h.undoCount());
    }

    @Test
    void recordingAnEditGivesUpOnAStepThatWasNeverAnswered() {
        EditHistory<String> h = new EditHistory<>();
        h.record(null, "a");
        Step<String> lost = h.beginUndo();
        assertNotNull(lost);
        h.record("a", "b");
        assertFalse(h.busy());
        assertEquals(2, h.undoCount());
        assertFalse(h.complete(lost, true, null));
        assertEquals(2, h.undoCount());
    }

    @Test
    void whatTheServerStoredReplacesWhatWasSent() {
        EditHistory<String> h = new EditHistory<>();
        h.record("room", null);
        // Undoing the delete re-fills the flood room: the server's copy is not the one that was deleted.
        Step<String> step = h.beginUndo();
        assertNotNull(step);
        assertTrue(h.complete(step, true, "room refilled"));
        assertEquals(new Entry<>("room refilled", null), h.peekRedo());
        // A step that deletes has nothing stored to remember.
        step = h.beginRedo();
        assertNotNull(step);
        assertEquals("room refilled", step.replaces());
        assertTrue(h.complete(step, true, "ignored"));
        assertEquals(new Entry<>("room refilled", null), h.peekUndo());

        EditHistory<String> edits = new EditHistory<>();
        edits.record("a", "b");
        undo(edits);
        Step<String> redo = edits.beginRedo();
        assertNotNull(redo);
        assertTrue(edits.complete(redo, true, "b as stored"));
        assertEquals(new Entry<>("a", "b as stored"), edits.peekUndo());
    }

    @Test
    void clearEmptiesEverything() {
        EditHistory<String> h = new EditHistory<>();
        h.record(null, "a");
        h.record("a", "b");
        undo(h);
        assertNotNull(h.beginUndo());
        h.clear();
        assertEquals(0, h.size());
        assertFalse(h.busy());
        assertFalse(h.canUndo());
        assertFalse(h.canRedo());
    }
}
