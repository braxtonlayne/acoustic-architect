package net.acousticarchitect.client.audio;

import net.acousticarchitect.core.cue.LayerRule;
import net.acousticarchitect.core.cue.TimeOfDay;

/**
 * The world state that {@link LayerRule}s of a LAYERED cue are evaluated against, and the evaluation itself. Pure and
 * allocation-free: the mixer refreshes one instance every {@link #INTERVAL_TICKS} ticks and asks {@link #isActive}
 * for each live stem.
 */
public final class LayerState {
    /** How often the mixer refreshes the state and retargets stems. */
    public static final int INTERVAL_TICKS = 10;
    /** Fade of a stem whose rule changed (1.5 s). */
    public static final int FADE_TICKS = 30;
    /** A hostile mob attacking the player within this many blocks means combat. */
    public static final double COMBAT_RADIUS = 16.0;
    /** The player counts as in combat for this long after being hurt (10 s). */
    public static final int HURT_MEMORY_TICKS = 200;

    public boolean night;
    public boolean raining;
    public boolean underwater;
    public boolean inCombat;
    private long lastHurtTick = Long.MIN_VALUE / 2;

    /** Sets time and weather from the level's day time (any value; normalised here) and rain/thunder flag. */
    public void setWorld(long dayTime, boolean rainingOrThundering, boolean eyesInWater) {
        night = TimeOfDay.NIGHT.matches(Math.floorMod(dayTime, 24000L));
        raining = rainingOrThundering;
        underwater = eyesInWater;
    }

    /** The local player is hurt right now (called every tick it is). */
    public void noteHurt(long tick) {
        lastHurtTick = tick;
    }

    /** Sets {@link #inCombat}: a hostile mob is attacking nearby, or the player was hurt in the last 10 s. */
    public void setCombat(long tick, boolean hostileAttacking) {
        inCombat = hostileAttacking || tick - lastHurtTick < HURT_MEMORY_TICKS;
    }

    /** Forgets everything (level change). */
    public void reset() {
        night = false;
        raining = false;
        underwater = false;
        inCombat = false;
        lastHurtTick = Long.MIN_VALUE / 2;
    }

    /** True if a stem with {@code rule} should be audible in this state. */
    public boolean isActive(LayerRule rule) {
        return switch (rule) {
            case ALWAYS -> true;
            case COMBAT -> inCombat;
            case NOT_COMBAT -> !inCombat;
            case NIGHT -> night;
            case DAY -> !night;
            case RAIN -> raining;
            case CLEAR -> !raining;
            case UNDERWATER -> underwater;
        };
    }

    /** True if the rule depends on combat, which costs an entity scan to know. */
    public static boolean needsCombat(LayerRule rule) {
        return rule == LayerRule.COMBAT || rule == LayerRule.NOT_COMBAT;
    }
}
