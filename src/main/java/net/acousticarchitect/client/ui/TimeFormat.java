package net.acousticarchitect.client.ui;

/** Time and count formatting that writes into a caller's {@link StringBuilder} and allocates nothing. */
public final class TimeFormat {
    private TimeFormat() {}

    /** Milliseconds (rounded down) of a frame position. A non-positive rate counts as 1 Hz. */
    public static long millis(long frames, int sampleRate) {
        int rate = Math.max(1, sampleRate);
        long f = Math.max(0L, frames);
        // Split so that frames * 1000 cannot overflow for any real file length.
        return f / rate * 1000L + f % rate * 1000L / rate;
    }

    /**
     * Appends a frame position as {@code MM:SS.mmm}, e.g. {@code 01:32.450}. Minutes grow past two digits for
     * files over 99 minutes. Negative positions print as zero.
     */
    public static StringBuilder mmssmmm(StringBuilder out, long frames, int sampleRate) {
        return mmssmmmFromMillis(out, millis(frames, sampleRate));
    }

    public static StringBuilder mmssmmmFromMillis(StringBuilder out, long millis) {
        long ms = Math.max(0L, millis);
        long minutes = ms / 60000L;
        int seconds = (int) (ms / 1000L % 60L);
        int rest = (int) (ms % 1000L);
        if (minutes < 10) {
            out.append('0');
        }
        digits(out, minutes);
        out.append(':');
        out.append((char) ('0' + seconds / 10)).append((char) ('0' + seconds % 10));
        out.append('.');
        out.append((char) ('0' + rest / 100)).append((char) ('0' + rest / 10 % 10)).append((char) ('0' + rest % 10));
        return out;
    }

    /** Convenience for values that are formatted once and kept. Allocates a String. */
    public static String mmssmmm(long frames, int sampleRate) {
        return mmssmmm(new StringBuilder(9), frames, sampleRate).toString();
    }

    /** Appends a non-negative whole number without going through {@code Long.toString}. */
    public static StringBuilder digits(StringBuilder out, long value) {
        long v = Math.max(0L, value);
        long div = 1;
        while (v / div >= 10) {
            div *= 10;
        }
        while (div > 0) {
            out.append((char) ('0' + v / div % 10));
            div /= 10;
        }
        return out;
    }

    /** Appends a whole number with group separators, e.g. {@code 4,063,232}. */
    public static StringBuilder grouped(StringBuilder out, long value) {
        long v = Math.max(0L, value);
        long div = 1;
        int places = 1;
        while (v / div >= 10) {
            div *= 10;
            places++;
        }
        while (div > 0) {
            out.append((char) ('0' + v / div % 10));
            div /= 10;
            places--;
            if (places > 0 && places % 3 == 0) {
                out.append(',');
            }
        }
        return out;
    }

    /** Appends a sample rate as kilohertz with at most one decimal: {@code 44.1 kHz}, {@code 48 kHz}. */
    public static StringBuilder kiloHertz(StringBuilder out, int sampleRate) {
        int tenths = Math.max(0, sampleRate) / 100;
        digits(out, tenths / 10);
        if (tenths % 10 != 0) {
            out.append('.').append((char) ('0' + tenths % 10));
        }
        return out.append(" kHz");
    }
}
