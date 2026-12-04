package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import org.junit.jupiter.api.Test;

class MutedEntriesTest {
    private static final UUID ALEX = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID STRANGER = UUID.fromString("abcdef01-2222-3333-4444-555555555555");
    private static final UUID TAVERN = UUID.fromString("99999999-0000-0000-0000-000000000001");
    private static final UUID DOOR = UUID.fromString("99999999-0000-0000-0000-000000000002");
    private static final UUID GONE = UUID.fromString("0badf00d-0000-0000-0000-000000000003");

    private static MutedEntries.Names names(Map<UUID, String> creators, Map<UUID, String> zones) {
        return new MutedEntries.Names() {
            @Nullable
            @Override
            public String creator(UUID id) {
                return creators.get(id);
            }

            @Nullable
            @Override
            public String zone(UUID id) {
                return zones.get(id);
            }
        };
    }

    @Test
    void creatorsComeFirstThenZonesEachWithTheNameTheClientKnows() {
        List<MutedEntries.Entry> out = new ArrayList<>();
        MutedEntries.collect(List.of(ALEX.toString(), STRANGER.toString()),
                List.of(TAVERN.toString(), DOOR.toString(), GONE.toString()),
                names(Map.of(ALEX, "Alex"), Map.of(TAVERN, "Tavern music", DOOR, "Creaky door")), out);
        assertEquals(List.of(new MutedEntries.Entry(true, ALEX, "Alex"),
                new MutedEntries.Entry(true, STRANGER, null),
                new MutedEntries.Entry(false, TAVERN, "Tavern music"),
                new MutedEntries.Entry(false, DOOR, "Creaky door"),
                new MutedEntries.Entry(false, GONE, null)), out);
        assertTrue(out.get(0).creator());
        assertFalse(out.get(2).creator());
    }

    @Test
    void unknownEntriesFallBackToAShortId() {
        assertEquals("abcdef01", MutedEntries.shortId(STRANGER));
        assertEquals("0badf00d", new MutedEntries.Entry(false, GONE, null).shortId());
    }

    @Test
    void blankNamesCountAsUnknownAndNamesAreStripped() {
        List<MutedEntries.Entry> out = new ArrayList<>();
        MutedEntries.collect(List.of(ALEX.toString()), List.of(TAVERN.toString()),
                names(Map.of(ALEX, "  "), Map.of(TAVERN, " Tavern ")), out);
        assertNull(out.get(0).name());
        assertEquals("Tavern", out.get(1).name());
    }

    @Test
    void repeatsAndJunkAreSkippedAndTheListIsReplaced() {
        List<MutedEntries.Entry> out = new ArrayList<>();
        out.add(new MutedEntries.Entry(true, GONE, "stale"));
        MutedEntries.collect(List.of(ALEX.toString(), "not-a-uuid", ALEX.toString().toUpperCase()),
                List.of("", TAVERN.toString(), TAVERN.toString()), names(Map.of(), Map.of()), out);
        assertEquals(List.of(new MutedEntries.Entry(true, ALEX, null), new MutedEntries.Entry(false, TAVERN, null)),
                out);
    }

    @Test
    void theSameIdMayBeBothAMutedCreatorAndAMutedZone() {
        List<MutedEntries.Entry> out = new ArrayList<>();
        MutedEntries.collect(List.of(ALEX.toString()), List.of(ALEX.toString()), names(Map.of(), Map.of()), out);
        assertEquals(2, out.size());
    }

    @Test
    void nothingMutedGivesNoRows() {
        List<MutedEntries.Entry> out = new ArrayList<>();
        MutedEntries.collect(List.of(), List.of(), names(Map.of(), Map.of()), out);
        assertTrue(out.isEmpty());
    }

    @Test
    void listHeightIsWholeRowsBetweenTwoAndFiveAndLeavesNowPlayingTwoRows() {
        for (int available = 110; available <= 600; available++) {
            int h = MutedEntries.listHeight(available, 16);
            int rows = (h - 2) / 16;
            assertEquals(0, (h - 2) % 16, "whole rows at " + available);
            assertTrue(rows >= MutedEntries.MIN_ROWS && rows <= MutedEntries.MAX_ROWS, rows + " rows at " + available);
            assertTrue(available - MutedEntries.HEADING_H - h >= MutedEntries.MIN_PLAYING_H,
                    "Now Playing squeezed at " + available);
        }
        assertEquals(5 * 16 + 2, MutedEntries.listHeight(250, 16), "a normal drawer shows five rows");
        assertEquals(3 * 16 + 2, MutedEntries.listHeight(127, 16), "the smallest supported screen shows three");
        assertEquals(16 + 2, MutedEntries.listHeight(40, 16), "never less than one row");
    }
}
