package net.acousticarchitect.core.cue;

/**
 * When one stem of a {@link PlaybackMode#LAYERED} cue is audible. Stems whose rule is false keep playing silently so
 * they stay in sync, and fade in when it turns true. Rules come in complementary pairs (COMBAT / NOT_COMBAT, NIGHT /
 * DAY, RAIN / CLEAR), so two stems can crossfade on one change:
 * <ul>
 *   <li>ALWAYS: always audible (the base layer).</li>
 *   <li>COMBAT: a hostile mob within 16 blocks is attacking the local player, or the player was hurt in the last
 *       10 s. NOT_COMBAT is its negation.</li>
 *   <li>NIGHT: day time in the NIGHT band [13000, 22000) (see {@link TimeOfDay}); DAY is its negation (dawn and dusk
 *       count as day).</li>
 *   <li>RAIN: it is raining or thundering at the level; CLEAR is its negation.</li>
 *   <li>UNDERWATER: the player's eyes are in water.</li>
 * </ul>
 * Saved by name (unknown or missing names load as ALWAYS) and sent by ordinal: append new rules at the end.
 */
public enum LayerRule {
    ALWAYS,
    COMBAT,
    NOT_COMBAT,
    NIGHT,
    DAY,
    RAIN,
    CLEAR,
    UNDERWATER;

    /** The rule called {@code name}, or ALWAYS if there is none (older saves, newer versions). */
    public static LayerRule byName(String name) {
        for (LayerRule r : values()) {
            if (r.name().equals(name)) {
                return r;
            }
        }
        return ALWAYS;
    }
}
