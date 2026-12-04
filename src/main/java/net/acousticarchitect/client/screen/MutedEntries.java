package net.acousticarchitect.client.screen;

import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.client.audio.Mutes;

/**
 * Turns the client config's mute lists into the rows of the Studio's "Muted" list: creators first, then zones and
 * triggers, each once, in the order they were muted. Pure, so the screen only adds text fitting and drawing.
 */
final class MutedEntries {
    /** Hex digits of a UUID shown when nothing better is known. */
    static final int SHORT_ID_LENGTH = 8;

    /** Looks up what the client currently knows about a muted id. Either method may return null. */
    interface Names {
        /** The player name of a creator, from a zone or trigger they own or the player list. */
        @Nullable
        String creator(UUID id);

        /** The label of a zone or trigger. */
        @Nullable
        String zone(UUID id);
    }

    /**
     * One muted creator or zone/trigger.
     *
     * @param creator true for a creator, false for a zone or trigger
     * @param name    its readable name, or null when the client does not know one
     */
    record Entry(boolean creator, UUID id, @Nullable String name) {
        /** The start of the id, for telling unnamed entries apart. */
        String shortId() {
            return MutedEntries.shortId(id);
        }
    }

    private MutedEntries() {
    }

    /** Fills {@code out} from the two config lists; entries that are not UUIDs and repeats are skipped. */
    static void collect(List<? extends String> creators, List<? extends String> zones, Names names, List<Entry> out) {
        out.clear();
        add(creators, true, names, out);
        add(zones, false, names, out);
    }

    private static void add(List<? extends String> strings, boolean creator, Names names, List<Entry> out) {
        int from = out.size();
        for (int i = 0; i < strings.size(); i++) {
            UUID id = Mutes.parse(strings.get(i));
            if (id == null || contains(out, from, id)) {
                continue;
            }
            String name = creator ? names.creator(id) : names.zone(id);
            out.add(new Entry(creator, id, name == null || name.isBlank() ? null : name.strip()));
        }
    }

    private static boolean contains(List<Entry> out, int from, UUID id) {
        for (int i = from; i < out.size(); i++) {
            if (out.get(i).id().equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** Space the drawer keeps for the Muted heading above the list. */
    static final int HEADING_H = 14;
    /** The Now Playing list above always keeps room for two of its rows. */
    static final int MIN_PLAYING_H = 2 * 26 + 2;
    static final int MIN_ROWS = 2, MAX_ROWS = 5;

    /**
     * Height of the Muted list: a whole number of rows (plus its 1 px border), about a third of the
     * {@code available} height that it shares with the Now Playing list and the heading, between two and five rows,
     * and never so tall that Now Playing drops below two rows. On a very short drawer it shrinks to one row.
     */
    static int listHeight(int available, int rowHeight) {
        int rows = Math.max(MIN_ROWS, Math.min(MAX_ROWS, Math.round(available * 0.36f / rowHeight)));
        int room = (available - HEADING_H - MIN_PLAYING_H - 2) / rowHeight;
        return Math.max(1, Math.min(rows, room)) * rowHeight + 2;
    }

    /** The first {@link #SHORT_ID_LENGTH} hex digits of {@code id}. */
    static String shortId(UUID id) {
        return id.toString().substring(0, SHORT_ID_LENGTH);
    }
}
