package net.acousticarchitect.client.dev;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The results file of the end-to-end run: one PASS/FAIL block per step plus measurements. Rewritten after every line. */
final class E2eResults {
    private static final Logger LOG = LoggerFactory.getLogger("AcousticE2E");

    private final Path file;
    private final List<String> lines = new ArrayList<>();
    private final List<String> summary = new ArrayList<>();
    private int passed;
    private int failed;

    E2eResults(Path file) {
        this.file = file;
    }

    synchronized void line(String text) {
        lines.add(text);
        LOG.info("E2E: {}", text);
        flush();
    }

    synchronized void pass(String step, long millis) {
        passed++;
        summary.add("PASS  " + step + "  (" + millis + " ms)");
        line("PASS  " + step + "  (" + millis + " ms)");
    }

    /** A step that passed in the interrupted run this one resumes, skipped now and counted as passed. */
    synchronized void carried(String step, String earlierSummary) {
        passed++;
        summary.add(earlierSummary + "  [earlier run]");
        line("---- skipped, passed in the interrupted run: " + step);
    }

    synchronized void fail(String step, String why, long millis) {
        failed++;
        summary.add("FAIL  " + step + "  -- " + why);
        line("FAIL  " + step + "  (" + millis + " ms)  -- " + why);
    }

    synchronized int failed() {
        return failed;
    }

    synchronized void finish() {
        lines.add("");
        lines.add("==== SUMMARY: " + passed + " passed, " + failed + " failed ====");
        lines.addAll(summary);
        flush();
        LOG.info("E2E: finished, {} passed, {} failed", passed, failed);
    }

    private void flush() {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.error("E2E: could not write {}", file, e);
        }
    }
}
