package net.acousticarchitect.client.screen;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

/**
 * The Studio's undo history of edits the server has accepted: a bounded list of {@link Entry before/after pairs} with a
 * cursor. Entries below the cursor can be undone, entries from the cursor up can be redone, and recording a new edit
 * drops the redo branch.
 *
 * <p>Undo and redo are requests to the server, so each one is a two-step move: {@link #beginUndo} / {@link #beginRedo}
 * hand out the {@link Step} to send and lock the history, and {@link #complete} moves the cursor only when the server
 * accepted it. A refused or unanswered ({@link #abandon}) step leaves the history exactly as it was.
 *
 * <p>Generic and free of game classes: {@code R} is a zone or binding record in the Studio and a string in tests.
 */
public final class EditHistory<R> {
    public static final int DEFAULT_LIMIT = 64;

    /** What an entry did. */
    public enum Kind { CREATE, EDIT, DELETE }

    /**
     * One accepted edit: the record before it (null when the edit created it) and after it (null when the edit
     * deleted it).
     */
    public record Entry<R>(@Nullable R before, @Nullable R after) {
        public Entry {
            if (before == null && after == null) {
                throw new IllegalArgumentException("an edit needs a before or an after");
            }
        }

        public Kind kind() {
            return before == null ? Kind.CREATE : after == null ? Kind.DELETE : Kind.EDIT;
        }
    }

    /** An undo or redo on its way to the server. */
    public record Step<R>(Entry<R> entry, boolean undo) {
        /** The record that must exist once the step is done, or null when the step deletes. */
        @Nullable
        public R restores() {
            return undo ? entry.before() : entry.after();
        }

        /** The record the step replaces or removes, or null when the step brings a deleted record back. */
        @Nullable
        public R replaces() {
            return undo ? entry.after() : entry.before();
        }
    }

    private final int limit;
    private final List<Entry<R>> entries = new ArrayList<>();
    /** Entries {@code [0, cursor)} can be undone, {@code [cursor, size)} redone. */
    private int cursor;
    @Nullable
    private Step<R> pending;

    public EditHistory() {
        this(DEFAULT_LIMIT);
    }

    public EditHistory(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("history needs room for at least one entry");
        }
        this.limit = limit;
    }

    /**
     * Records an edit the server accepted. The redo branch is dropped, the oldest entry falls off when the history
     * is full, and a step that was still waiting for its answer is given up on (answers arrive in order, so it was
     * never answered).
     */
    public void record(@Nullable R before, @Nullable R after) {
        pending = null;
        while (entries.size() > cursor) {
            entries.remove(entries.size() - 1);
        }
        entries.add(new Entry<>(before, after));
        cursor++;
        while (entries.size() > limit) {
            entries.remove(0);
            cursor--;
        }
    }

    public boolean canUndo() {
        return pending == null && cursor > 0;
    }

    public boolean canRedo() {
        return pending == null && cursor < entries.size();
    }

    /** True while a step is waiting for the server's answer. */
    public boolean busy() {
        return pending != null;
    }

    /** The entry Undo would take back, or null. */
    @Nullable
    public Entry<R> peekUndo() {
        return cursor > 0 ? entries.get(cursor - 1) : null;
    }

    /** The entry Redo would apply again, or null. */
    @Nullable
    public Entry<R> peekRedo() {
        return cursor < entries.size() ? entries.get(cursor) : null;
    }

    /** Starts undoing the newest undoable entry; null when there is none or a step is already under way. */
    @Nullable
    public Step<R> beginUndo() {
        if (!canUndo()) {
            return null;
        }
        pending = new Step<>(entries.get(cursor - 1), true);
        return pending;
    }

    /** Starts redoing the oldest redoable entry; null when there is none or a step is already under way. */
    @Nullable
    public Step<R> beginRedo() {
        if (!canRedo()) {
            return null;
        }
        pending = new Step<>(entries.get(cursor), false);
        return pending;
    }

    /**
     * The server's answer to {@code step}. Accepted: the cursor moves, and when the server stored something other
     * than what was sent ({@code stored}, e.g. a re-filled flood room) the entry remembers that instead, so a later
     * step sends what really exists. Refused: nothing changes. An answer to a step that is no longer the pending one
     * is ignored.
     *
     * @return true if the history moved
     */
    public boolean complete(Step<R> step, boolean accepted, @Nullable R stored) {
        if (step != pending) {
            return false;
        }
        pending = null;
        if (!accepted) {
            return false;
        }
        int index = step.undo() ? cursor - 1 : cursor;
        Entry<R> entry = entries.get(index);
        if (stored != null && step.restores() != null) {
            entries.set(index, step.undo() ? new Entry<>(stored, entry.after()) : new Entry<>(entry.before(), stored));
        }
        cursor += step.undo() ? -1 : 1;
        return true;
    }

    /** Gives up on a step the server never answered; the history is as it was before the step began. */
    public void abandon() {
        pending = null;
    }

    public int undoCount() {
        return cursor;
    }

    public int redoCount() {
        return entries.size() - cursor;
    }

    public int size() {
        return entries.size();
    }

    public void clear() {
        entries.clear();
        cursor = 0;
        pending = null;
    }
}
