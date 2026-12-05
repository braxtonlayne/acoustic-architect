package net.acousticarchitect.core.binding;

/**
 * Events a binding reacts to; each has one bit in {@link AcousticBinding#triggersMask()}.
 *
 * <p>Which target kind takes which trigger:
 * <ul>
 *   <li>{@link BindingTarget.Block}: the block triggers ({@link #isBlockTrigger()}: BLOCK_OPEN .. REDSTONE_ANALOG).</li>
 *   <li>{@link BindingTarget.Entity} and {@link BindingTarget.EntityRule}: the entity triggers
 *       ({@link #isEntityTrigger()}: ENTITY_AGGRO .. ENTITY_PROXIMITY).</li>
 *   <li>{@link BindingTarget.World}: only the world event triggers ({@link #isWorldTrigger()}: RAID_START ..
 *       ADVANCEMENT_EARNED).</li>
 * </ul>
 * {@link AcousticBinding#sanitized()} drops world triggers from block and entity targets and everything else from a
 * world target. Constants are sent by ordinal: append only, and keep the count at 31 or fewer (one bit each).
 */
public enum BindingTrigger {
    BLOCK_OPEN,
    BLOCK_CLOSE,
    BLOCK_INTERACT,
    BLOCK_STEP,
    REDSTONE_RISING,
    REDSTONE_FALLING,
    REDSTONE_ANALOG,
    ENTITY_AGGRO,
    ENTITY_HURT,
    ENTITY_DEATH,
    ENTITY_PROXIMITY,
    /** A raid begins inside the target's area. */
    RAID_START,
    /** A raid ends (victory or defeat) inside the target's area. */
    RAID_END,
    /** Thunder starts in the dimension. */
    THUNDER_START,
    /** Thunder stops in the dimension. */
    THUNDER_END,
    /** A player dies inside the target's area. */
    PLAYER_DEATH,
    /** A player respawns inside the target's area. */
    PLAYER_RESPAWN,
    /** The night was skipped by sleeping. */
    NIGHT_SKIPPED,
    /** A player earns an advancement (optionally one specific advancement, see {@link BindingTarget.World}). */
    ADVANCEMENT_EARNED;

    /** Mask of every block trigger. */
    public static final int BLOCK_MASK = maskOf(0, ENTITY_AGGRO.ordinal());
    /** Mask of every entity trigger. */
    public static final int ENTITY_MASK = maskOf(ENTITY_AGGRO.ordinal(), RAID_START.ordinal());
    /** Mask of every world event trigger. */
    public static final int WORLD_MASK = maskOf(RAID_START.ordinal(), values().length);

    private static int maskOf(int fromInclusive, int toExclusive) {
        int mask = 0;
        for (int i = fromInclusive; i < toExclusive; i++) {
            mask |= 1 << i;
        }
        return mask;
    }

    public int bit() {
        return 1 << ordinal();
    }

    /** True for triggers that apply to a block position (block state and redstone triggers). */
    public boolean isBlockTrigger() {
        return ordinal() < ENTITY_AGGRO.ordinal();
    }

    /** True for the triggers of entity and entity-rule targets. */
    public boolean isEntityTrigger() {
        return ordinal() >= ENTITY_AGGRO.ordinal() && ordinal() < RAID_START.ordinal();
    }

    /** True for the world event triggers, the only ones a {@link BindingTarget.World} takes. */
    public boolean isWorldTrigger() {
        return ordinal() >= RAID_START.ordinal();
    }

    /** The trigger bits that make sense for {@code target}'s kind. */
    public static int maskFor(BindingTarget target) {
        if (target instanceof BindingTarget.Block) {
            return BLOCK_MASK;
        }
        if (target instanceof BindingTarget.World) {
            return WORLD_MASK;
        }
        return ENTITY_MASK;
    }
}
