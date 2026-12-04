package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StaticClipKeyTest {
    private static StaticClipKey key(String source, long start, long end, float db, int fade, boolean mono, float gain) {
        return new StaticClipKey(source, start, end, db, fade, mono, gain);
    }

    @Test
    void equalKeysShareOnePathAndItIsAValidResourcePath() {
        StaticClipKey a = key("vanilla:minecraft:sounds/note/hat.ogg", 0, 4000, -1.5f, 5, true, 1.25f);
        StaticClipKey b = key("vanilla:minecraft:sounds/note/hat.ogg", 0, 4000, -1.5f, 5, true, 1.25f);
        assertEquals(a, b);
        assertEquals(a.path(), b.path());
        assertTrue(a.path().matches("pcm/[0-9a-f]{32}"), a.path());
        assertEquals("acoustic_architect:" + a.path(), StaticPcmCache.locationOf(a).toString());
    }

    @Test
    void everyFieldChangesThePath() {
        StaticClipKey base = key("custom:abc", 10, 500, 0f, 5, false, 1f);
        Set<String> paths = new HashSet<>();
        paths.add(base.path());
        paths.add(key("custom:abd", 10, 500, 0f, 5, false, 1f).path());
        paths.add(key("custom:abc", 11, 500, 0f, 5, false, 1f).path());
        paths.add(key("custom:abc", 10, 501, 0f, 5, false, 1f).path());
        paths.add(key("custom:abc", 10, 500, -1f, 5, false, 1f).path());
        paths.add(key("custom:abc", 10, 500, 0f, 6, false, 1f).path());
        paths.add(key("custom:abc", 10, 500, 0f, 5, true, 1f).path());
        paths.add(key("custom:abc", 10, 500, 0f, 5, false, 1.25f).path());
        assertEquals(8, paths.size());
        assertNotEquals(base.path(), key("custom:abc", 10, 500, 0f, 5, false, 1.25f).path());
    }
}
