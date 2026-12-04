package net.acousticarchitect.tutorial;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What the player has done in the tutorial: the chapters watched to the end and whether tutorial sounds are on.
 * A small text file ({@code sounds=true|false}, then one {@code done=<chapter>} line each), read once and written
 * only when something changes. Never throws: a missing or broken file is an empty record.
 */
public final class TutorialProgress {
    private final Path file;
    private final Set<String> done = new LinkedHashSet<>();
    private boolean sounds = true;

    private TutorialProgress(Path file) {
        this.file = file;
    }

    public static TutorialProgress load(Path file) {
        TutorialProgress p = new TutorialProgress(file);
        try {
            if (Files.isRegularFile(file)) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String s = line.trim();
                    if (s.startsWith("done=") && s.length() > 5 && s.length() < 64) {
                        p.done.add(s.substring(5));
                    } else if (s.startsWith("sounds=")) {
                        p.sounds = !s.equals("sounds=false");
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            p.done.clear();
        }
        return p;
    }

    public boolean isDone(String chapter) {
        return done.contains(chapter);
    }

    public int doneCount() {
        return done.size();
    }

    public boolean sounds() {
        return sounds;
    }

    /** Marks a chapter watched; returns true (and saves) if it was not already. */
    public boolean markDone(String chapter) {
        if (!done.add(chapter)) {
            return false;
        }
        save();
        return true;
    }

    public void setSounds(boolean on) {
        if (sounds != on) {
            sounds = on;
            save();
        }
    }

    private void save() {
        List<String> lines = new ArrayList<>();
        lines.add("sounds=" + sounds);
        for (String id : done) {
            lines.add("done=" + id);
        }
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            // Progress is a convenience; the next change tries again.
        }
    }
}
