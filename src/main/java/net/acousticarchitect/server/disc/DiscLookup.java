package net.acousticarchitect.server.disc;

import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;

/**
 * Finds a library track from what a player typed in {@code /acoustic disc}: a full hash, a name, a hash prefix of at
 * least six characters, or a name prefix, tried in that order. Pure.
 */
public final class DiscLookup {
    /** Fewest characters of a hash prefix that count as a hash. */
    public static final int MIN_PREFIX = 6;

    /** A library entry as far as lookup cares. */
    public record Candidate(String sha256, String displayName) {
    }

    /** {@code sha256} is set only for {@link Kind#FOUND}. */
    public record Match(Kind kind, @Nullable String sha256) {
    }

    public enum Kind {
        FOUND,
        NONE,
        AMBIGUOUS
    }

    private DiscLookup() {
    }

    public static Match find(List<Candidate> entries, String query) {
        String trimmed = query.trim();
        String q = trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")
                ? trimmed.substring(1, trimmed.length() - 1).trim() : trimmed;
        if (q.isEmpty()) {
            return new Match(Kind.NONE, null);
        }
        String lower = q.toLowerCase(Locale.ROOT);
        Match m = pick(entries, c -> c.sha256().equals(lower));
        if (m.kind() != Kind.NONE) {
            return m;
        }
        m = pick(entries, c -> c.displayName().equalsIgnoreCase(q));
        if (m.kind() != Kind.NONE) {
            return m;
        }
        if (lower.length() >= MIN_PREFIX && isHex(lower)) {
            m = pick(entries, c -> c.sha256().startsWith(lower));
            if (m.kind() != Kind.NONE) {
                return m;
            }
        }
        return pick(entries, c -> c.displayName().toLowerCase(Locale.ROOT).startsWith(lower));
    }

    private static Match pick(List<Candidate> entries, java.util.function.Predicate<Candidate> test) {
        String found = null;
        for (Candidate c : entries) {
            if (test.test(c)) {
                if (found != null && !found.equals(c.sha256())) {
                    return new Match(Kind.AMBIGUOUS, null);
                }
                found = c.sha256();
            }
        }
        return found == null ? new Match(Kind.NONE, null) : new Match(Kind.FOUND, found);
    }

    private static boolean isHex(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.digit(s.charAt(i), 16) < 0) {
                return false;
            }
        }
        return true;
    }
}
