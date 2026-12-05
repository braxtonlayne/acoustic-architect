package net.acousticarchitect.server.disc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class DiscLookupTest {
    private static final String A = "a1b2c3d4" + "0".repeat(56);
    private static final String B = "a1b2c3ff" + "1".repeat(56);
    private static final String C = "99887766" + "2".repeat(56);
    private static final List<DiscLookup.Candidate> LIBRARY = List.of(
            new DiscLookup.Candidate(A, "Night Drive"),
            new DiscLookup.Candidate(B, "Night Swim"),
            new DiscLookup.Candidate(C, "Boss Theme"));

    private static DiscLookup.Match find(String q) {
        return DiscLookup.find(LIBRARY, q);
    }

    @Test
    void fullHash() {
        assertEquals(new DiscLookup.Match(DiscLookup.Kind.FOUND, C), find(C));
    }

    @Test
    void nameIgnoresCaseAndQuotes() {
        assertEquals(C, find("boss theme").sha256());
        assertEquals(C, find("\"Boss Theme\"").sha256());
        assertEquals(A, find("  NIGHT DRIVE ").sha256());
    }

    @Test
    void hashPrefixNeedsSixCharacters() {
        assertEquals(DiscLookup.Kind.FOUND, find("998877").kind());
        assertEquals(C, find("998877").sha256());
        assertEquals(DiscLookup.Kind.NONE, find("99887").kind());
        assertEquals(DiscLookup.Kind.AMBIGUOUS, find("a1b2c3").kind());
        assertEquals(A, find("a1b2c3d").sha256());
    }

    @Test
    void namePrefixIsLastAndMayBeAmbiguous() {
        assertEquals(C, find("boss").sha256());
        assertEquals(DiscLookup.Kind.AMBIGUOUS, find("night").kind());
        assertEquals(B, find("night s").sha256());
    }

    @Test
    void exactNameWinsOverAPrefixOfAnother() {
        List<DiscLookup.Candidate> lib = List.of(new DiscLookup.Candidate(A, "Night"),
                new DiscLookup.Candidate(B, "Night Swim"));
        assertEquals(A, DiscLookup.find(lib, "night").sha256());
    }

    @Test
    void nothingMatches() {
        assertEquals(DiscLookup.Kind.NONE, find("zzz").kind());
        assertNull(find("zzz").sha256());
        assertEquals(DiscLookup.Kind.NONE, find("   ").kind());
        assertEquals(DiscLookup.Kind.NONE, DiscLookup.find(List.of(), "boss").kind());
    }

    @Test
    void twoLibraryRowsWithTheSameNameAreAmbiguous() {
        List<DiscLookup.Candidate> lib = List.of(new DiscLookup.Candidate(A, "Same"), new DiscLookup.Candidate(B, "same"));
        assertEquals(DiscLookup.Kind.AMBIGUOUS, DiscLookup.find(lib, "Same").kind());
    }
}
