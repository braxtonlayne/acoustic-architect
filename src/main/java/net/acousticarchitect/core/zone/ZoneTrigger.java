package net.acousticarchitect.core.zone;

/** Zone presence triggers; each has one bit in {@link AcousticZone#triggersMask()}. */
public enum ZoneTrigger {
    ON_ENTER,
    ON_EXIT,
    WHILE_INSIDE;

    public int bit() {
        return 1 << ordinal();
    }
}
