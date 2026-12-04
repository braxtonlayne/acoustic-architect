package net.acousticarchitect.tutorial;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code tutorial/index.json}: the categories in menu order, each with its chapters in reading order. A chapter's
 * category is where the index lists it; chapter files do not repeat it.
 */
public record TutorialIndex(List<Category> categories) {
    /** Resource path of the tutorial folder inside the mod. */
    public static final String FOLDER = "assets/acoustic_architect/tutorial/";

    /** One menu group. Its heading is the lang key {@code tutorial.acoustic_architect.category.<id>}. */
    public record Category(String id, List<String> chapters) {
        public Category {
            chapters = List.copyOf(chapters);
        }

        public String titleKey() {
            return TutorialParser.KEY_PREFIX + "category." + id;
        }
    }

    public TutorialIndex {
        categories = List.copyOf(categories);
    }

    /** Every chapter id, in reading order. */
    public List<String> chapterIds() {
        List<String> out = new ArrayList<>();
        for (Category c : categories) {
            out.addAll(c.chapters());
        }
        return out;
    }

    private static volatile List<String> builtinIds;

    /**
     * Chapter ids of the index shipped inside the mod jar, for the server's command suggestions (the server has no
     * resource manager for assets). Read once; empty if the file is missing or broken.
     */
    public static List<String> builtinChapterIds() {
        List<String> ids = builtinIds;
        if (ids == null) {
            ids = List.of();
            try (InputStream in = TutorialIndex.class.getResourceAsStream("/" + FOLDER + "index.json")) {
                if (in != null) {
                    try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                        ids = List.copyOf(TutorialParser.parseIndex("index.json", JsonParser.parseReader(reader))
                                .chapterIds());
                    }
                }
            } catch (IOException | RuntimeException e) {
                ids = List.of();
            }
            builtinIds = ids;
        }
        return ids;
    }
}
