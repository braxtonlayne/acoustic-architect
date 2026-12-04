package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlaylistTest {
    private static List<String> abcd() {
        return new ArrayList<>(List.of("a", "b", "c", "d"));
    }

    @Test
    void movingEarlierAndLater() {
        List<String> list = abcd();
        assertEquals(1, Playlist.move(list, 2, -1));
        assertEquals(List.of("a", "c", "b", "d"), list);
        assertEquals(2, Playlist.move(list, 1, 1));
        assertEquals(List.of("a", "b", "c", "d"), list);
        assertEquals(3, Playlist.move(list, 0, 3));
        assertEquals(List.of("b", "c", "d", "a"), list);
    }

    @Test
    void movingStopsAtTheEnds() {
        List<String> list = abcd();
        assertEquals(0, Playlist.move(list, 0, -1));
        assertEquals(3, Playlist.move(list, 3, 1));
        assertEquals(List.of("a", "b", "c", "d"), list);
        assertEquals(0, Playlist.move(list, 2, -10));
        assertEquals(List.of("c", "a", "b", "d"), list);
        assertEquals(3, Playlist.move(list, 1, 10));
        assertEquals(List.of("c", "b", "d", "a"), list);
    }

    @Test
    void movingABadIndexDoesNothing() {
        List<String> list = abcd();
        assertEquals(-1, Playlist.move(list, -1, 1));
        assertEquals(4, Playlist.move(list, 4, -1));
        assertEquals(List.of("a", "b", "c", "d"), list);
    }

    @Test
    void removingSelectsWhatTookItsPlace() {
        List<String> list = abcd();
        assertEquals(1, Playlist.remove(list, 1));
        assertEquals(List.of("a", "c", "d"), list);
        assertEquals(1, Playlist.remove(list, 2));
        assertEquals(List.of("a", "c"), list);
        assertEquals(0, Playlist.remove(list, 0));
        assertEquals(List.of("c"), list);
    }

    @Test
    void theLastItemIsNeverRemoved() {
        List<String> list = new ArrayList<>(List.of("only"));
        assertEquals(0, Playlist.remove(list, 0));
        assertEquals(List.of("only"), list);
    }

    @Test
    void removingABadIndexDoesNothing() {
        List<String> list = abcd();
        assertEquals(3, Playlist.remove(list, 9));
        assertEquals(0, Playlist.remove(list, -2));
        assertEquals(4, list.size());
    }

    @Test
    void insertingGoesRightAfterTheSelection() {
        List<String> list = abcd();
        assertEquals(2, Playlist.insertAfter(list, 1, "x", 8));
        assertEquals(List.of("a", "b", "x", "c", "d"), list);
        assertEquals(5, Playlist.insertAfter(list, 4, "y", 8));
        assertEquals(List.of("a", "b", "x", "c", "d", "y"), list);
        assertEquals(0, Playlist.insertAfter(list, -1, "z", 8));
        assertEquals("z", list.get(0));
    }

    @Test
    void aFullListRefuses() {
        List<String> list = abcd();
        assertEquals(-1, Playlist.insertAfter(list, 0, "x", 4));
        assertEquals(List.of("a", "b", "c", "d"), list);
    }
}
