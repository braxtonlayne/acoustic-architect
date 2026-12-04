package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SoundCatalogTest {
    private record Row(String searchText, String category) implements SoundCatalog.Entry {
        static Row of(String path) {
            return new Row(path, SoundCatalog.categoryOf(path));
        }
    }

    private static final List<Row> ROWS = List.of(Row.of("ambient.cave"), Row.of("block.note_block.harp"),
            Row.of("block.wooden_door.open"), Row.of("entity.cow.ambient"), Row.of("music.game"),
            Row.of("music_disc.cat"), Row.of("intentionally_empty"));

    private static List<String> filter(String category, String query) {
        List<Row> out = new ArrayList<>(List.of(Row.of("stale.row")));
        SoundCatalog.filter(ROWS, category, query, out);
        List<String> names = new ArrayList<>();
        for (Row row : out) {
            names.add(row.searchText());
        }
        return names;
    }

    @Test
    void theCategoryIsTheFirstPathSegment() {
        assertEquals("block", SoundCatalog.categoryOf("block.note_block.harp"));
        assertEquals("music_disc", SoundCatalog.categoryOf("music_disc.cat"));
        assertEquals("entity", SoundCatalog.categoryOf("minecraft:entity.cow.ambient"));
        assertEquals("weather", SoundCatalog.categoryOf("somemod:weather.storm"));
    }

    @Test
    void idsWithoutASegmentAreOther() {
        assertEquals(SoundCatalog.OTHER, SoundCatalog.categoryOf("intentionally_empty"));
        assertEquals(SoundCatalog.OTHER, SoundCatalog.categoryOf("minecraft:intentionally_empty"));
        assertEquals(SoundCatalog.OTHER, SoundCatalog.categoryOf(".hidden"));
        assertEquals(SoundCatalog.OTHER, SoundCatalog.categoryOf(""));
    }

    @Test
    void categoriesAreDistinctAndSorted() {
        assertEquals(List.of("ambient", "block", "entity", "music", "music_disc", "other"),
                SoundCatalog.categories(List.of("music.game", "block.a", "entity.cow.ambient", "block.b",
                        "ambient.cave", "music_disc.cat", "intentionally_empty")));
        assertEquals(List.of(), SoundCatalog.categories(List.of()));
    }

    @Test
    void vanillaIdsAreShownWithoutTheirNamespace() {
        assertEquals("block.note_block.harp", SoundCatalog.displayName("minecraft", "block.note_block.harp"));
        assertEquals("somemod:weather.storm", SoundCatalog.displayName("somemod", "weather.storm"));
    }

    @Test
    void anEmptyQueryMatchesEverything() {
        assertTrue(SoundCatalog.matches("block.note_block.harp", ""));
        assertTrue(SoundCatalog.matches("", ""));
        assertTrue(SoundCatalog.matches("anything", "   "));
        assertEquals(ROWS.size(), filter(SoundCatalog.ALL, "").size());
    }

    @Test
    void everyTermMustOccur() {
        assertTrue(SoundCatalog.matches("block.wooden_door.open", "door open"));
        assertTrue(SoundCatalog.matches("block.wooden_door.open", "open  door"));
        assertFalse(SoundCatalog.matches("block.wooden_door.open", "door close"));
        assertFalse(SoundCatalog.matches("door", "doors"));
        assertFalse(SoundCatalog.matches("", "a"));
    }

    @Test
    void theQueryIsTrimmedAndCaseIsIgnored() {
        assertEquals("note harp", SoundCatalog.normalizeQuery("  Note HARP "));
        assertEquals(List.of("block.note_block.harp"), filter(SoundCatalog.ALL, "  Note HARP "));
    }

    @Test
    void filteringKeepsTheOrderAndReplacesTheOutput() {
        assertEquals(List.of("ambient.cave", "entity.cow.ambient"), filter(SoundCatalog.ALL, "ambient"));
        assertEquals(List.of("block.note_block.harp", "block.wooden_door.open"), filter("block", ""));
        assertEquals(List.of("entity.cow.ambient"), filter("entity", "ambient"));
        assertEquals(List.of("music.game"), filter("music", ""));
        assertEquals(List.of("intentionally_empty"), filter(SoundCatalog.OTHER, ""));
        assertEquals(List.of(), filter("block", "cow"));
    }
}
