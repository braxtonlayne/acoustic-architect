package net.acousticarchitect.pack;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PackNameTest {
    @Test
    void acceptsLowercaseDigitsUnderscoreAndDash() {
        assertTrue(PackName.isValid("cave_music-2"));
        assertTrue(PackName.isValid("a"));
        assertTrue(PackName.isValid("a".repeat(32)));
    }

    @Test
    void rejectsEverythingElse() {
        assertFalse(PackName.isValid(null));
        assertFalse(PackName.isValid(""));
        assertFalse(PackName.isValid("a\b".repeat(33)));
        for (String bad : new String[] {"Cave", "a b", "../x", "a/b", "a\\b", "a.zip", "ä", "a:b", "a\u0000b"}) {
            assertFalse(PackName.isValid(bad), bad);
        }
    }
}
