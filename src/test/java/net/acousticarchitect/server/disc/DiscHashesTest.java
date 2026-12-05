package net.acousticarchitect.server.disc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class DiscHashesTest {
    private static final String A = "a".repeat(64);
    private static final String AB = "ab" + "c".repeat(62);

    @Test
    void addIsIdempotentAndIgnoresMalformedHashes() {
        DiscHashes data = new DiscHashes();
        assertTrue(data.add(A));
        assertFalse(data.add(A));
        assertFalse(data.add("nothex"));
        assertFalse(data.add(A.toUpperCase()));
        assertEquals(1, data.size());
        assertTrue(data.isDirty());
    }

    @Test
    void roundTripKeepsTheHashes() {
        DiscHashes data = new DiscHashes();
        data.add(A);
        data.add(AB);
        DiscHashes back = DiscHashes.load(data.save(new CompoundTag()));
        assertEquals(data.snapshot(), back.snapshot());
        assertFalse(back.isDirty());
    }

    @Test
    void oldDataWithoutTheKeyLoadsEmpty() {
        assertEquals(0, DiscHashes.load(new CompoundTag()).size());
    }

    @Test
    void corruptEntriesAreDropped() {
        DiscHashes data = new DiscHashes();
        data.add(A);
        CompoundTag tag = data.save(new CompoundTag());
        tag.getList("hashes", 8).add(net.minecraft.nbt.StringTag.valueOf("zz"));
        assertEquals(1, DiscHashes.load(tag).size());
    }

    @Test
    void matchingByPrefixAndForget() {
        DiscHashes data = new DiscHashes();
        data.add(A);
        data.add(AB);
        assertEquals(List.of(A, AB), data.matching("a"));
        assertEquals(List.of(AB), data.matching("AB"));
        assertTrue(data.matching("").isEmpty());
        assertTrue(data.matching("f").isEmpty());
        assertTrue(data.forget(AB));
        assertFalse(data.forget(AB));
        assertFalse(data.contains(AB));
        assertTrue(data.contains(A));
    }
}
