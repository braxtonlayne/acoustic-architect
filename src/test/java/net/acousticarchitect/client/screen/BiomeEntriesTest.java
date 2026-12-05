package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.acousticarchitect.client.screen.BiomeEntries.Parsed;
import net.acousticarchitect.client.screen.BiomeEntries.Problem;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.TimeOfDay;
import net.acousticarchitect.core.cue.Weather;
import org.junit.jupiter.api.Test;

class BiomeEntriesTest {
    @Test
    void emptyTextMeansAnyBiome() {
        for (String text : new String[] {"", "   ", ",", " , ; "}) {
            Parsed p = BiomeEntries.parse(text, null);
            assertTrue(p.valid().isEmpty() && p.invalid().isEmpty() && p.unknown().isEmpty(), "'" + text + "'");
            assertEquals(0, p.overflow());
            assertEquals(Problem.NONE, p.problem());
        }
    }

    @Test
    void idsAndTagsGetTheirNamespaceAndLowerCase() {
        Parsed p = BiomeEntries.parse("plains, minecraft:Deep_Dark  #is_forest;#Minecraft:IS_OCEAN\tmod:bog", null);
        assertEquals(List.of("minecraft:plains", "minecraft:deep_dark", "#minecraft:is_forest",
                "#minecraft:is_ocean", "mod:bog"), p.valid());
        assertEquals(Problem.NONE, p.problem());
    }

    @Test
    void duplicatesAreDroppedQuietly() {
        Parsed p = BiomeEntries.parse("plains, minecraft:plains, PLAINS, #is_forest, #minecraft:is_forest", null);
        assertEquals(List.of("minecraft:plains", "#minecraft:is_forest"), p.valid());
        assertEquals(0, p.overflow());
        assertEquals(Problem.NONE, p.problem());
    }

    @Test
    void whatIsNotAnIdIsReportedAsTyped() {
        Parsed p = BiomeEntries.parse("plains, Bad!Name, #, a:b:c, forest", null);
        assertEquals(List.of("minecraft:plains", "minecraft:forest"), p.valid());
        assertEquals(List.of("Bad!Name", "#", "a:b:c"), p.invalid());
        assertEquals(Problem.INVALID, p.problem());
    }

    @Test
    void onlyTheFirstEightAreKept() {
        StringBuilder text = new StringBuilder();
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < Conditions.MAX_BIOMES + 2; i++) {
            text.append("b").append(i).append(", ");
            if (i < Conditions.MAX_BIOMES) {
                expected.add("minecraft:b" + i);
            }
        }
        text.append("b0");
        Parsed p = BiomeEntries.parse(text.toString(), null);
        assertEquals(expected, p.valid());
        assertEquals(2, p.overflow(), "a repeat of a kept entry is not counted as left out");
        assertEquals(Problem.TOO_MANY, p.problem());
    }

    @Test
    void entriesTheWorldDoesNotHaveAreKeptButPointedOut() {
        Set<String> world = Set.of("minecraft:plains", "#minecraft:is_forest");
        Parsed p = BiomeEntries.parse("plains, #is_forest, moon, #is_cheese", world::contains);
        assertEquals(List.of("minecraft:plains", "#minecraft:is_forest", "minecraft:moon", "#minecraft:is_cheese"),
                p.valid());
        assertEquals(List.of("minecraft:moon", "#minecraft:is_cheese"), p.unknown());
        assertEquals(Problem.UNKNOWN, p.problem());
    }

    @Test
    void theWorstProblemWins() {
        Parsed p = BiomeEntries.parse("b0 b1 b2 b3 b4 b5 b6 b7 b8 ???", s -> false);
        assertEquals(Problem.INVALID, p.problem());
        assertEquals(1, p.overflow());
        assertEquals(Conditions.MAX_BIOMES, p.unknown().size());
        p = BiomeEntries.parse("b0 b1 b2 b3 b4 b5 b6 b7 b8", s -> false);
        assertEquals(Problem.TOO_MANY, p.problem());
    }

    @Test
    void whatWasParsedSurvivesTheFieldAndTheServer() {
        Parsed p = BiomeEntries.parse("Plains #is_forest mod:bog", null);
        String shown = BiomeEntries.join(p.valid());
        assertEquals("minecraft:plains, #minecraft:is_forest, mod:bog", shown);
        assertEquals(p.valid(), BiomeEntries.parse(shown, null).valid());
        Conditions stored = new Conditions(TimeOfDay.ANY, Weather.ANY, 15, 15, null,
                Conditions.Y_MIN, Conditions.Y_MAX, p.valid()).sanitized();
        assertEquals(p.valid(), stored.biomes(), "the server keeps exactly what the field stored");
    }

    @Test
    void briefListsAFewEntries() {
        assertEquals("", BiomeEntries.brief(List.of(), 2));
        assertEquals("a", BiomeEntries.brief(List.of("a"), 2));
        assertEquals("a, b", BiomeEntries.brief(List.of("a", "b"), 2));
        assertEquals("a, b, ...", BiomeEntries.brief(List.of("a", "b", "c"), 2));
    }
}
