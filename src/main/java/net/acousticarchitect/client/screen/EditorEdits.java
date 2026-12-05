package net.acousticarchitect.client.screen;

import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.access.Editor;

/**
 * The inspector's trusted-editor list: adding a player by the name typed (looked up among the players who are
 * online, since only they have an id this client knows) and removing one. No client classes.
 */
public final class EditorEdits {
    /** What came of adding a player. Only {@link #ADDED} changes the list. */
    public enum AddResult { ADDED, EMPTY, UNKNOWN_PLAYER, IS_OWNER, ALREADY_LISTED, FULL }

    private EditorEdits() {
    }

    /**
     * Adds the online player called {@code typed} (case ignored, spaces around it dropped) to {@code editors}.
     *
     * @param editors the draft's list, changed in place
     * @param owner   the owner of the zone or binding, who needs no entry
     * @param online  the players this client can see, as id and name
     */
    public static AddResult add(List<Editor> editors, UUID owner, List<Editor> online, String typed) {
        String name = typed.strip();
        if (name.isEmpty()) {
            return AddResult.EMPTY;
        }
        Editor found = null;
        for (int i = 0; i < online.size() && found == null; i++) {
            if (online.get(i).name().equalsIgnoreCase(name)) {
                found = online.get(i);
            }
        }
        if (found == null) {
            return AddResult.UNKNOWN_PLAYER;
        }
        if (found.id().equals(owner)) {
            return AddResult.IS_OWNER;
        }
        if (Editor.contains(editors, found.id())) {
            return AddResult.ALREADY_LISTED;
        }
        if (editors.size() >= Editor.MAX_EDITORS) {
            return AddResult.FULL;
        }
        editors.add(found.sanitized());
        return AddResult.ADDED;
    }

    /** Takes the editor with {@code id} off the list; false if there was none. */
    public static boolean remove(List<Editor> editors, UUID id) {
        for (int i = 0; i < editors.size(); i++) {
            if (editors.get(i).id().equals(id)) {
                editors.remove(i);
                return true;
            }
        }
        return false;
    }
}
