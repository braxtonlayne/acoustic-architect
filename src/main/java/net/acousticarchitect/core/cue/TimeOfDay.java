package net.acousticarchitect.core.cue;

/**
 * Time-of-day band condition. Bands partition the 24000-tick day with no overlap:
 * DAY [0, 11000), DAWN_DUSK [11000, 13000) and [22000, 24000), NIGHT [13000, 22000).
 */
public enum TimeOfDay {
    ANY,
    DAY,
    NIGHT,
    DAWN_DUSK;

    /** True if the (already normalised, 0..23999) day time lies in this band. */
    public boolean matches(long dayTime) {
        boolean dusk = dayTime >= 11000L && dayTime < 13000L;
        boolean dawn = dayTime >= 22000L;
        return switch (this) {
            case ANY -> true;
            case DAY -> dayTime < 11000L;
            case NIGHT -> dayTime >= 13000L && dayTime < 22000L;
            case DAWN_DUSK -> dusk || dawn;
        };
    }
}
