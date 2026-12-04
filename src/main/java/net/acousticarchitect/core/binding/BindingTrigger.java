package net.acousticarchitect.core.binding;

/** Events a binding reacts to; each has one bit in {@link AcousticBinding#triggersMask()}. */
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
    ENTITY_PROXIMITY;

    public int bit() {
        return 1 << ordinal();
    }

    /** True for triggers that apply to a block position (block state and redstone triggers). */
    public boolean isBlockTrigger() {
        return ordinal() < ENTITY_AGGRO.ordinal();
    }

    public boolean isEntityTrigger() {
        return !isBlockTrigger();
    }
}
