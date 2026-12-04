package net.acousticarchitect.core.cue;

/** Weather condition. THUNDER implies rain; CLEAR means not raining. */
public enum Weather {
    ANY,
    CLEAR,
    RAIN,
    THUNDER;

    public boolean matches(boolean raining, boolean thundering) {
        return switch (this) {
            case ANY -> true;
            case CLEAR -> !raining && !thundering;
            case RAIN -> raining || thundering;
            case THUNDER -> thundering;
        };
    }
}
