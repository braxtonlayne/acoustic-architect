package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.client.screen.EditorEdits.AddResult;
import net.acousticarchitect.core.access.Editor;
import org.junit.jupiter.api.Test;

class EditorEditsTest {
    private static final UUID OWNER = new UUID(1L, 1L);
    private static final Editor ALEX = new Editor(new UUID(2L, 2L), "Alex");
    private static final Editor STEVE = new Editor(new UUID(3L, 3L), "Steve");
    private static final List<Editor> ONLINE = List.of(new Editor(OWNER, "Owner"), ALEX, STEVE);

    @Test
    void addsAnOnlinePlayerByNameWhateverTheCase() {
        List<Editor> editors = new ArrayList<>();
        assertEquals(AddResult.ADDED, EditorEdits.add(editors, OWNER, ONLINE, "  alex "));
        assertEquals(List.of(ALEX), editors, "stored with the id and the name's real spelling");
        assertEquals(AddResult.ADDED, EditorEdits.add(editors, OWNER, ONLINE, "STEVE"));
        assertEquals(List.of(ALEX, STEVE), editors);
        assertEquals(editors, Editor.sanitizeList(editors), "what the Studio builds is what the server keeps");
    }

    @Test
    void saysWhyAPlayerWasNotAdded() {
        List<Editor> editors = new ArrayList<>(List.of(ALEX));
        assertEquals(AddResult.EMPTY, EditorEdits.add(editors, OWNER, ONLINE, "   "));
        assertEquals(AddResult.UNKNOWN_PLAYER, EditorEdits.add(editors, OWNER, ONLINE, "Herobrine"));
        assertEquals(AddResult.UNKNOWN_PLAYER, EditorEdits.add(editors, OWNER, ONLINE, "Ale"), "no partial names");
        assertEquals(AddResult.IS_OWNER, EditorEdits.add(editors, OWNER, ONLINE, "owner"));
        assertEquals(AddResult.ALREADY_LISTED, EditorEdits.add(editors, OWNER, ONLINE, "Alex"));
        assertEquals(List.of(ALEX), editors, "nothing changed");
    }

    @Test
    void aFullListTakesNoMore() {
        List<Editor> editors = new ArrayList<>();
        for (int i = 0; i < Editor.MAX_EDITORS; i++) {
            editors.add(new Editor(new UUID(100L, i), "P" + i));
        }
        assertEquals(AddResult.FULL, EditorEdits.add(editors, OWNER, ONLINE, "Alex"));
        assertEquals(Editor.MAX_EDITORS, editors.size());
    }

    @Test
    void removeTakesOneEditorOffByItsId() {
        List<Editor> editors = new ArrayList<>(List.of(ALEX, STEVE));
        assertTrue(EditorEdits.remove(editors, ALEX.id()));
        assertEquals(List.of(STEVE), editors);
        assertFalse(EditorEdits.remove(editors, ALEX.id()));
        assertEquals(List.of(STEVE), editors);
    }
}
