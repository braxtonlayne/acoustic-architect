package net.acousticarchitect.client.dev;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Lets an interrupted end-to-end run pick up where it stopped. While a run goes, every passed step and every walked
 * tutorial chapter is appended to {@code <out>/e2e-progress.txt}, under a fingerprint of the mod's sources and resources
 * (computed by Gradle). The next run into the same folder resumes from that file only when the fingerprint is the
 * same, so any change to the code or content starts over. A run that reaches its end deletes the file, so the next
 * run is a full one again.
 *
 * <p>Pure file bookkeeping (no Minecraft classes), so it is unit-tested.
 */
final class E2eProgress {
    static final String FILE = "e2e-progress.txt";
    private static final String FINGERPRINT = "fingerprint ";
    private static final String PASS = "pass ";
    private static final String CHAPTER = "chapter ";

    private final Path file;
    private final boolean enabled;
    private final boolean resumed;
    private final Map<String, String> passed = new LinkedHashMap<>();
    private final Set<String> chapters = new HashSet<>();

    private E2eProgress(Path file, boolean enabled, boolean resumed) {
        this.file = file;
        this.enabled = enabled;
        this.resumed = resumed;
    }

    /**
     * Opens the progress file of {@code dir}. Without a fingerprint nothing is recorded or resumed. With one, a file
     * written under the same fingerprint is resumed; any other file is replaced by a fresh one.
     */
    static E2eProgress open(Path dir, @Nullable String fingerprint) throws IOException {
        Path file = dir.resolve(FILE);
        if (fingerprint == null || fingerprint.isBlank()) {
            return new E2eProgress(file, false, false);
        }
        if (Files.isRegularFile(file)) {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            if (!lines.isEmpty() && lines.get(0).equals(FINGERPRINT + fingerprint)) {
                E2eProgress progress = new E2eProgress(file, true, true);
                for (int i = 1; i < lines.size(); i++) {
                    progress.parse(lines.get(i));
                }
                return progress;
            }
        }
        Files.createDirectories(dir);
        Files.writeString(file, FINGERPRINT + fingerprint + "\n", StandardCharsets.UTF_8);
        return new E2eProgress(file, true, false);
    }

    private void parse(String line) {
        if (line.startsWith(PASS)) {
            String rest = line.substring(PASS.length());
            int tab = rest.indexOf('\t');
            if (tab > 0) {
                passed.put(rest.substring(0, tab), rest.substring(tab + 1));
            }
        } else if (line.startsWith(CHAPTER)) {
            chapters.add(line.substring(CHAPTER.length()).trim());
        }
        // anything else (a line cut off by the interruption) is ignored
    }

    /** True when this run continues an interrupted one with the same fingerprint. */
    boolean resumed() {
        return resumed;
    }

    boolean passed(String step) {
        return passed.containsKey(step);
    }

    /** The summary line the step passed with in the earlier run, or null. */
    @Nullable
    String passLine(String step) {
        return passed.get(step);
    }

    boolean chapterDone(String chapter) {
        return chapters.contains(chapter);
    }

    void recordPass(String step, String summaryLine) throws IOException {
        if (enabled && !passed.containsKey(step)) {
            passed.put(step, summaryLine);
            append(PASS + step + "\t" + summaryLine.replace('\n', ' ').replace('\t', ' '));
        }
    }

    void recordChapter(String chapter) throws IOException {
        if (enabled && chapters.add(chapter)) {
            append(CHAPTER + chapter);
        }
    }

    /** The run reached its end: the next run starts over. */
    void finished() throws IOException {
        if (enabled) {
            Files.deleteIfExists(file);
        }
    }

    private void append(String line) throws IOException {
        Files.writeString(file, line + "\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
    }
}
