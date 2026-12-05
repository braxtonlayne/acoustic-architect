package net.acousticarchitect.client.dev;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class E2eProgressTest {
    @TempDir
    Path dir;

    @Test
    void anInterruptedRunResumesUnderTheSameFingerprint() throws Exception {
        E2eProgress first = E2eProgress.open(dir, "abc");
        assertFalse(first.resumed());
        first.recordPass("1", "PASS  1  world loads  (900 ms)");
        first.recordPass("12", "PASS  12 zone reverb  (559 ms)");
        first.recordChapter("box_zone");
        // the run is killed here: finished() is never called

        E2eProgress second = E2eProgress.open(dir, "abc");
        assertTrue(second.resumed());
        assertTrue(second.passed("12"));
        assertEquals("PASS  12 zone reverb  (559 ms)", second.passLine("12"));
        assertFalse(second.passed("13"));
        assertTrue(second.chapterDone("box_zone"));
        assertFalse(second.chapterDone("door_binding"));

        // what the resumed run adds is kept for a third attempt
        second.recordPass("13", "PASS  13 layered  (800 ms)");
        second.recordChapter("door_binding");
        E2eProgress third = E2eProgress.open(dir, "abc");
        assertTrue(third.passed("13"));
        assertTrue(third.chapterDone("door_binding"));
    }

    @Test
    void aChangedFingerprintStartsOver() throws Exception {
        E2eProgress first = E2eProgress.open(dir, "abc");
        first.recordPass("12", "PASS  12 zone reverb  (559 ms)");
        first.recordChapter("box_zone");

        E2eProgress changed = E2eProgress.open(dir, "def");
        assertFalse(changed.resumed());
        assertFalse(changed.passed("12"));
        assertFalse(changed.chapterDone("box_zone"));
        assertEquals("fingerprint def\n", Files.readString(dir.resolve(E2eProgress.FILE), StandardCharsets.UTF_8));
    }

    @Test
    void aFinishedRunLeavesNothingToResume() throws Exception {
        E2eProgress run = E2eProgress.open(dir, "abc");
        run.recordPass("1", "PASS  1  world loads  (900 ms)");
        run.finished();
        assertFalse(Files.exists(dir.resolve(E2eProgress.FILE)));
        assertFalse(E2eProgress.open(dir, "abc").resumed());
    }

    @Test
    void withoutAFingerprintNothingIsRecordedOrResumed() throws Exception {
        E2eProgress run = E2eProgress.open(dir, null);
        run.recordPass("1", "PASS  1  world loads  (900 ms)");
        assertFalse(Files.exists(dir.resolve(E2eProgress.FILE)));
        assertFalse(run.resumed());
        assertNull(run.passLine("1"));
    }

    @Test
    void aLineCutOffByTheInterruptionIsIgnored() throws Exception {
        Files.writeString(dir.resolve(E2eProgress.FILE),
                "fingerprint abc\npass 1\tPASS  1  world loads  (900 ms)\nchapter box_zone\npass 12", StandardCharsets.UTF_8);
        E2eProgress run = E2eProgress.open(dir, "abc");
        assertTrue(run.resumed());
        assertTrue(run.passed("1"));
        assertFalse(run.passed("12"));
        assertTrue(run.chapterDone("box_zone"));
    }
}
