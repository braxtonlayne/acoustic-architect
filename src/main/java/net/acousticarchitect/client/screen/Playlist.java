package net.acousticarchitect.client.screen;

import java.util.List;

/** Editing a cue's clip list: every method returns the index that should be selected afterwards. */
public final class Playlist {
    private Playlist() {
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
