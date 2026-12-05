package net.acousticarchitect.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.access.Editor;
import net.acousticarchitect.server.ZoneRules.Denial;
import org.junit.jupiter.api.Test;

/** Shared editing: who may edit, delete and share a zone or binding (owner, trusted editor, stranger, op). */
class SharedEditingRulesTest {
    private static final UUID OWNER = new UUID(1L, 1L);
    private static final UUID EDITOR = new UUID(2L, 2L);
    private static final UUID STRANGER = new UUID(3L, 3L);
    private static final UUID OP = new UUID(4L, 4L);
    private static final UUID NEWCOMER = new UUID(5L, 5L);
    private static final List<Editor> EDITORS = List.of(new Editor(EDITOR, "Ed"));
    private static final int PLAYER = 0;
    private static final int OP_LEVEL = 2;

    @Test
    void editMatrix() {
        assertNull(ZoneRules.checkOwnership(OWNER, EDITORS, OWNER, PLAYER), "owner");
        assertNull(ZoneRules.checkOwnership(OWNER, EDITORS, EDITOR, PLAYER), "editor");
        assertEquals(Denial.NOT_OWNER, ZoneRules.checkOwnership(OWNER, EDITORS, STRANGER, PLAYER), "stranger");
        assertEquals(Denial.NOT_OWNER, ZoneRules.checkOwnership(OWNER, EDITORS, STRANGER, 1), "level 1 stranger");
        assertNull(ZoneRules.checkOwnership(OWNER, EDITORS, OP, OP_LEVEL), "op");
        assertNull(ZoneRules.checkOwnership(OWNER, List.of(), OP, 4), "op, nobody shared");
        assertEquals(Denial.NOT_OWNER, ZoneRules.checkOwnership(OWNER, List.of(), EDITOR, PLAYER),
                "an editor of nothing is a stranger");
        assertNull(ZoneRules.checkOwnership(null, List.of(), STRANGER, PLAYER), "anyone may create");
        assertTrue(ZoneRules.mayModify(OWNER, EDITORS, EDITOR, PLAYER));
        assertFalse(ZoneRules.mayModify(OWNER, EDITORS, STRANGER, PLAYER));
    }

    @Test
    void editorsCannotManageTheListOrTheOwner() {
        assertNull(ZoneRules.checkManageEditors(OWNER, EDITORS, OWNER, PLAYER), "owner");
        assertNull(ZoneRules.checkManageEditors(OWNER, EDITORS, OP, OP_LEVEL), "op");
        assertEquals(Denial.EDITORS_OWNER_ONLY, ZoneRules.checkManageEditors(OWNER, EDITORS, EDITOR, PLAYER), "editor");
        assertEquals(Denial.NOT_OWNER, ZoneRules.checkManageEditors(OWNER, EDITORS, STRANGER, PLAYER), "stranger");
        assertFalse(ZoneRules.mayModify(OWNER, EDITOR, PLAYER), "the owner-only rule ignores editors");
    }

    @Test
    void anEditorsSaveKeepsTheStoredList() {
        List<Editor> sneaky = List.of(new Editor(EDITOR, "Ed"), new Editor(STRANGER, "Friend"));
        assertSame(EDITORS, ZoneRules.editorsAfterSave(OWNER, EDITORS, sneaky, EDITOR, PLAYER),
                "an editor adding a friend is ignored");
        assertSame(EDITORS, ZoneRules.editorsAfterSave(OWNER, EDITORS, List.of(), EDITOR, PLAYER),
                "an editor clearing the list is ignored");
        assertSame(sneaky, ZoneRules.editorsAfterSave(OWNER, EDITORS, sneaky, OWNER, PLAYER), "the owner may");
        assertSame(sneaky, ZoneRules.editorsAfterSave(OWNER, EDITORS, sneaky, OP, OP_LEVEL), "an op may");
        assertSame(sneaky, ZoneRules.editorsAfterSave(null, List.of(), sneaky, NEWCOMER, PLAYER),
                "a new entry keeps what its creator sent");
    }

    @Test
    void datapackEntriesAreNeverShared() {
        UUID nil = ZoneRules.DATAPACK_OWNER;
        assertEquals(Denial.DATAPACK_OWNED, ZoneRules.checkOwnership(nil, EDITORS, EDITOR, 4));
        assertEquals(Denial.DATAPACK_OWNED, ZoneRules.checkManageEditors(nil, EDITORS, OP, 4));
        assertFalse(ZoneRules.mayModify(nil, EDITORS, EDITOR, PLAYER));
    }

    @Test
    void addAndRemoveEditors() {
        List<Editor> one = ZoneRules.withEditorAdded(List.of(), new Editor(EDITOR, "Ed"));
        assertNotNull(one);
        assertEquals(1, one.size());
        List<Editor> renamed = ZoneRules.withEditorAdded(one, new Editor(EDITOR, "Edward_the_very_long_name"));
        assertNotNull(renamed);
        assertEquals(1, renamed.size(), "re-adding replaces");
        assertEquals(Editor.MAX_NAME, renamed.get(0).name().length(), "names are cut");
        List<Editor> two = ZoneRules.withEditorAdded(renamed, new Editor(STRANGER, "Sam"));
        assertNotNull(two);
        assertEquals(List.of(EDITOR, STRANGER), two.stream().map(Editor::id).toList());
        assertEquals(List.of(STRANGER), ZoneRules.withEditorRemoved(two, EDITOR).stream().map(Editor::id).toList());
        assertSame(two, ZoneRules.withEditorRemoved(two, NEWCOMER), "removing an unlisted player changes nothing");
    }

    @Test
    void theListIsCapped() {
        List<Editor> full = new ArrayList<>();
        for (int i = 0; i < Editor.MAX_EDITORS; i++) {
            full.add(new Editor(new UUID(9L, i), "p" + i));
        }
        assertNull(ZoneRules.withEditorAdded(full, new Editor(NEWCOMER, "late")), "full");
        assertNotNull(ZoneRules.withEditorAdded(full, new Editor(new UUID(9L, 3), "renamed")), "re-adding still works");
    }

    @Test
    void editCheckIsAllocationFree() {
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        List<Editor> many = new ArrayList<>();
        for (int i = 0; i < Editor.MAX_EDITORS; i++) {
            many.add(new Editor(new UUID(7L, i), "p" + i));
        }
        List<Editor> editors = List.copyOf(many);
        int allowed = 0;
        for (int i = 0; i < 20_000; i++) { // warm up
            allowed += ZoneRules.checkOwnership(OWNER, editors, STRANGER, PLAYER) == null ? 1 : 0;
        }
        long id = Thread.currentThread().getId();
        long before = bean.getThreadAllocatedBytes(id);
        for (int i = 0; i < 100_000; i++) {
            allowed += ZoneRules.mayModify(OWNER, editors, STRANGER, PLAYER) ? 1 : 0;
        }
        long bytes = bean.getThreadAllocatedBytes(id) - before;
        assertEquals(0, allowed);
        assertTrue(bytes < 1024, "allocated " + bytes + " bytes");
    }
}
