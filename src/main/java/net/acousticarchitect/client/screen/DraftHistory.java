package net.acousticarchitect.client.screen;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

/**
 * Field-by-field undo for changes that have not been applied yet. The inspector's controls write straight into one
 * mutable draft, so instead of every control reporting its change, the screen shows the draft to {@link #observe}
 * once a tick: when it differs from the last snapshot, the snapshot becomes an undo step.
 *
 * <p>Changes that belong together are one step: everything that happens while the mouse is held ({@code busy}: a
 * slider drag, a held stepper) and changes less than {@link #MERGE_TICKS} apart (typing a name). Comparing and
 * re-using the working snapshot allocate nothing, so a tick with no change costs one comparison.
 *
 * <p>Generic and free of game classes: {@code S} is an {@code InspectorState} in the Studio.
 */
public final class DraftHistory<S> {
    public static final int DEFAULT_LIMIT = 64;
    /** Changes closer together than this are one step (half a second). */
    public static final int MERGE_TICKS = 10;

    /** How to snapshot and compare a draft. */
    public interface Ops<S> {
        S copy(S source);

        /** Makes {@code into} equal to {@code from} without allocating. */
        void assign(S from, S into);

        boolean same(S a, S b);
    }

    private final Ops<S> ops;
    private final int limit;
    private final List<S> undo = new ArrayList<>();
    private final List<S> redo = new ArrayList<>();
    /** The draft as last seen. */
    private S last;
    private boolean merging;
    private long mergeUntil;

    public DraftHistory(Ops<S> ops, S current) {
        this(ops, current, DEFAULT_LIMIT);
    }

    public DraftHistory(Ops<S> ops, S current, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("history needs room for at least one step");
        }
        this.ops = ops;
        this.limit = limit;
        this.last = ops.copy(current);
    }

    /** Forgets every step: the draft was applied, or another record was loaded. */
    public void reset(S current) {
        undo.clear();
        redo.clear();
        ops.assign(current, last);
        merging = false;
    }

    /**
     * Takes the draft as it is now for the baseline without making a step: for changes the player did not make (the
     * values clamped to what the server will store when Apply is pressed).
     */
    public void resync(S current) {
        ops.assign(current, last);
    }

    /**
     * Looks at the draft; call once a tick.
     *
     * @param busy the mouse button is held, so whatever is changing is still one gesture
     * @return true if the draft had changed
     */
    public boolean observe(S current, long tick, boolean busy) {
        if (ops.same(current, last)) {
            if (merging && !busy && tick >= mergeUntil) {
                merging = false;
            }
            return false;
        }
        if (merging) {
            ops.assign(current, last);
        } else {
            push(undo, last);
            redo.clear();
            last = ops.copy(current);
            merging = true;
        }
        mergeUntil = tick + MERGE_TICKS;
        return true;
    }

    private void push(List<S> stack, S snapshot) {
        stack.add(snapshot);
        while (stack.size() > limit) {
            stack.remove(0);
        }
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public int undoCount() {
        return undo.size();
    }

    public int redoCount() {
        return redo.size();
    }

    /**
     * Steps back. A change made since the last {@link #observe} is its own step first, so nothing is lost.
     *
     * @return the snapshot to copy into the draft, or null when there is nothing to undo
     */
    @Nullable
    public S undo(S current) {
        if (!ops.same(current, last)) {
            if (merging) {
                ops.assign(current, last);
            } else {
                push(undo, last);
                redo.clear();
                last = ops.copy(current);
            }
        }
        merging = false;
        if (undo.isEmpty()) {
            return null;
        }
        push(redo, last);
        last = undo.remove(undo.size() - 1);
        return ops.copy(last);
    }

    /** Steps forward again; null when there is nothing to redo (any new change empties the redo steps). */
    @Nullable
    public S redo(S current) {
        if (redo.isEmpty() || !ops.same(current, last)) {
            return null;
        }
        merging = false;
        push(undo, last);
        last = redo.remove(redo.size() - 1);
        return ops.copy(last);
    }
}
