package net.acousticarchitect.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.acousticarchitect.core.cue.BiomeMatcher;
import net.acousticarchitect.core.cue.Conditions;

/**
 * Reads the Studio's biome field: biome ids ({@code minecraft:plains}, or just {@code plains}) and biome tags
 * ({@code #minecraft:is_forest}) separated by commas or spaces. Entries are lower-cased and given their namespace,
 * duplicates are dropped, and at most {@link Conditions#MAX_BIOMES} are kept. No client classes.
 */
public final class BiomeEntries {
    /** The worst thing wrong with what was typed. */
    public enum Problem { NONE, INVALID, TOO_MANY, UNKNOWN }

    /**
     * @param valid    the entries to store, in the canonical form the server keeps
     * @param invalid  what was typed that is neither an id nor a tag, as typed
     * @param unknown  valid entries the {@code known} check did not find (they are kept: the check is advisory)
     * @param overflow how many good entries were left out because the list was full
     */
    public record Parsed(List<String> valid, List<String> invalid, List<String> unknown, int overflow) {
        public Parsed {
            valid = List.copyOf(valid);
            invalid = List.copyOf(invalid);
            unknown = List.copyOf(unknown);
        }

        public Problem problem() {
            return !invalid.isEmpty() ? Problem.INVALID : overflow > 0 ? Problem.TOO_MANY
                    : !unknown.isEmpty() ? Problem.UNKNOWN : Problem.NONE;
        }
    }

    private BiomeEntries() {
    }

    /**
     * @param known says whether a canonical entry ({@code minecraft:plains}, {@code #minecraft:is_forest}) exists in
     *              this world; null to skip the check
     */
    public static Parsed parse(String text, @Nullable Predicate<String> known) {
        List<String> valid = new ArrayList<>();
        List<String> invalid = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        int overflow = 0;
        int n = text.length();
        int start = 0;
        for (int i = 0; i <= n; i++) {
            if (i < n && !isSeparator(text.charAt(i))) {
                continue;
            }
            if (i > start) {
                String token = text.substring(start, i);
                String entry = BiomeMatcher.normalize(token.toLowerCase(Locale.ROOT));
                if (entry == null || entry.equals("#")) {
                    invalid.add(token);
                } else if (!valid.contains(entry)) {
                    if (valid.size() >= Conditions.MAX_BIOMES) {
                        overflow++;
                    } else {
                        valid.add(entry);
                        if (known != null && !known.test(entry)) {
                            unknown.add(entry);
                        }
                    }
                }
            }
            start = i + 1;
        }
        return new Parsed(valid, invalid, unknown, overflow);
    }

    private static boolean isSeparator(char c) {
        return c == ',' || c == ';' || Character.isWhitespace(c);
    }

    /** The text the field shows for a stored list. */
    public static String join(List<String> entries) {
        return String.join(", ", entries);
    }

    /** A short comma-separated list for a one-line message: the first few entries, then "...". */
    public static String brief(List<String> entries, int max) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size() && i < max; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(entries.get(i));
        }
        if (entries.size() > max) {
            sb.append(", ...");
        }
        return sb.toString();
    }
}
