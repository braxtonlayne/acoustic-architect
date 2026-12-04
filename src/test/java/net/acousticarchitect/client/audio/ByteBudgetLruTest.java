package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ByteBudgetLruTest {
    private final List<String> evicted = new ArrayList<>();
    private final ByteBudgetLru<String, String> lru = new ByteBudgetLru<>(100, evicted::add);

    @Test
    void evictsOldestUntilTheBudgetHolds() {
        lru.put("a", "A", 40);
        lru.put("b", "B", 40);
        assertEquals(80, lru.bytes());
        lru.put("c", "C", 40);
        assertEquals(List.of("A"), evicted);
        assertNull(lru.get("a"));
        assertEquals(80, lru.bytes());
        assertEquals(2, lru.size());
    }

    @Test
    void readingRefreshesRecency() {
        lru.put("a", "A", 40);
        lru.put("b", "B", 40);
        assertEquals("A", lru.get("a"));
        lru.put("c", "C", 40);
        assertEquals(List.of("B"), evicted, "b was the least recently used");
        assertEquals("A", lru.get("a"));
    }

    @Test
    void oneBigValueEvictsEverythingElseButStaysItself() {
        lru.put("a", "A", 30);
        lru.put("b", "B", 30);
        lru.put("big", "BIG", 250);
        assertEquals(List.of("A", "B"), evicted);
        assertEquals("BIG", lru.get("big"));
        assertEquals(250, lru.bytes());
        lru.put("c", "C", 10);
        assertEquals(List.of("A", "B", "BIG"), evicted, "the oversized value goes once something newer arrives");
        assertEquals(10, lru.bytes());
    }

    @Test
    void reweighCorrectsTheAccountingAndCanTriggerNothingUntilTheNextPut() {
        lru.put("a", "A", 60);
        lru.reweigh("a", 20);
        assertEquals(20, lru.bytes());
        lru.put("b", "B", 70);
        assertTrue(evicted.isEmpty());
        assertEquals(90, lru.bytes());
        lru.reweigh("missing", 5);
        assertEquals(90, lru.bytes());
    }

    @Test
    void replacingAKeyEvictsTheOldValueAndFixesTheWeight() {
        lru.put("a", "A1", 30);
        lru.put("a", "A2", 50);
        assertEquals(List.of("A1"), evicted);
        assertEquals(50, lru.bytes());
        assertEquals(1, lru.size());
    }

    @Test
    void removeAndClearReportEveryValueAndResetTheBytes() {
        lru.put("a", "A", 10);
        lru.put("b", "B", 10);
        assertTrue(lru.remove("a"));
        assertFalse(lru.remove("a"));
        assertEquals(10, lru.bytes());
        lru.clear();
        assertEquals(List.of("A", "B"), evicted);
        assertEquals(0, lru.bytes());
        assertEquals(0, lru.size());
    }

    @Test
    void budgetMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new ByteBudgetLru<String, String>(0, s -> { }));
    }
}
