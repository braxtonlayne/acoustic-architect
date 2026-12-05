package net.acousticarchitect.client.screen;

import java.util.List;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;

/**
 * Editing a cue's clip list. The list-editing methods return the index that should be selected afterwards; the
 * rest say how many clips a playback mode takes.
 */
public final class Playlist {
    private Playlist() {
    }

    /**
     * True for the modes whose cue is a list of clips: a shuffled playlist, the stems of layered music, a scatter
     * pool or a sequence.
     */
    public static boolean multiClip(PlaybackMode mode) {
        return mode == PlaybackMode.SHUFFLE_PLAYLIST || mode == PlaybackMode.LAYERED
                || mode == PlaybackMode.SCATTER || mode == PlaybackMode.SEQUENCE;
    }

    /** The most clips a cue in {@code mode} plays: 4 layers, or a full playlist. */
    public static int clipCap(PlaybackMode mode) {
        return mode == PlaybackMode.LAYERED ? SoundCueProfile.MAX_LAYERS : SoundCueProfile.MAX_CLIPS;
    }

    /** Whether a cue in {@code mode} that holds {@code count} clips takes one more. */
    public static boolean canAdd(PlaybackMode mode, int count) {
        return multiClip(mode) && count < clipCap(mode);
    }

    /** How many of a cue's {@code count} clips {@code mode} leaves out (a layered cue plays only its first 4). */
    public static int ignoredClips(PlaybackMode mode, int count) {
        return Math.max(0, count - clipCap(mode));
    }

    /** Whether the clip at {@code index} is one that {@code mode} plays. */
    public static boolean plays(PlaybackMode mode, int index) {
        return index >= 0 && index < clipCap(mode);
    }

    /**
     * Moves the item at {@code index} by {@code delta} places (negative is earlier), stopping at either end.
     *
     * @return where the item ended up
     */
    public static <T> int move(List<T> list, int index, int delta) {
        if (index < 0 || index >= list.size()) {
            return index;
        }
        int target = Math.max(0, Math.min(list.size() - 1, index + delta));
        if (target != index) {
            list.add(target, list.remove(index));
        }
        return target;
    }

    /**
     * Removes the item at {@code index}; a list never loses its last item (a cue needs at least one clip).
     *
     * @return the index to select: the item that took the removed one's place, or the new last item
     */
    public static <T> int remove(List<T> list, int index) {
        if (index < 0 || index >= list.size() || list.size() <= 1) {
            return Math.max(0, Math.min(list.size() - 1, index));
        }
        list.remove(index);
        return Math.min(index, list.size() - 1);
    }

    /**
     * Inserts {@code item} right after {@code index}.
     *
     * @return the new item's index, or -1 when the list already holds {@code max} items
     */
    public static <T> int insertAfter(List<T> list, int index, T item, int max) {
        if (list.size() >= max) {
            return -1;
        }
        int at = Math.max(0, Math.min(list.size(), index + 1));
        list.add(at, item);
        return at;
    }
}
