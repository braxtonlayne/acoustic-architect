package net.acousticarchitect.client.screen;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** The source browser's plain logic: categories from sound ids, and search filtering. No game classes. */
public final class SoundCatalog {
    /** The category filter that lets everything through. */
    public static final String ALL = "";
    /** Category of ids with no dot in their path. */
    public static final String OTHER = "other";

    /** What the browser needs to know about one row to filter it. */
    public interface Entry {
        /** Lower-case text the search runs over. */
        String searchText();

        String category();
    }

    private SoundCatalog() {
    }

    /**
     * The category of a sound id path: its first dot-separated segment ({@code block.note_block.harp} is
     * {@code block}, {@code music_disc.cat} is {@code music_disc}). A leading namespace is ignored.
     */
    public static String categoryOf(String idOrPath) {
        int colon = idOrPath.indexOf(':');
        String path = colon < 0 ? idOrPath : idOrPath.substring(colon + 1);
        int dot = path.indexOf('.');
        if (dot <= 0) {
            return OTHER;
        }
        return path.substring(0, dot);
    }

    /** How a sound id is shown: vanilla ids without their namespace, everything else in full. */
    public static String displayName(String namespace, String path) {
        return "minecraft".equals(namespace) ? path : namespace + ":" + path;
    }

    /** The distinct categories of {@code paths}, sorted, for the filter dropdown. */
    public static List<String> categories(Collection<String> paths) {
        TreeSet<String> set = new TreeSet<>();
        for (String path : paths) {
            set.add(categoryOf(path));
        }
        return new ArrayList<>(set);
    }

    /** Lower-cases and trims what the player typed. */
    public static String normalizeQuery(String raw) {
        return raw.toLowerCase(Locale.ROOT).trim();
    }

    /**
     * True when every whitespace-separated term of {@code query} occurs in {@code text}. Both must already be
     * lower case; an empty query matches everything.
     */
    public static boolean matches(String text, String query) {
        int n = query.length();
        int i = 0;
        while (i < n) {
            while (i < n && query.charAt(i) == ' ') {
                i++;
            }
            int start = i;
            while (i < n && query.charAt(i) != ' ') {
                i++;
            }
            if (i > start && !contains(text, query, start, i)) {
                return false;
            }
        }
        return true;
    }

    private static boolean contains(String text, String query, int from, int to) {
        int len = to - from;
        for (int at = 0, last = text.length() - len; at <= last; at++) {
            if (text.regionMatches(at, query, from, len)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Replaces {@code out} with the entries of {@code all} in {@code category} ({@link #ALL} for any) that match
     * {@code rawQuery}, keeping their order.
     */
    public static <T extends Entry> void filter(List<T> all, String category, String rawQuery, List<T> out) {
        String query = normalizeQuery(rawQuery);
        out.clear();
        for (int i = 0; i < all.size(); i++) {
            T entry = all.get(i);
            if ((category.isEmpty() || category.equals(entry.category())) && matches(entry.searchText(), query)) {
                out.add(entry);
            }
        }
    }
}
