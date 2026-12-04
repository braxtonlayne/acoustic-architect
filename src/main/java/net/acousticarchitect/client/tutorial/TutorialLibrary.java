package net.acousticarchitect.client.tutorial;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.tutorial.TutorialChapter;
import net.acousticarchitect.tutorial.TutorialIndex;
import net.acousticarchitect.tutorial.TutorialParser;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * The tutorial as loaded from the game's resources (so a resource pack can add or replace chapters): the index and
 * every chapter it lists that parsed. Loaded when the tutorial screen opens; a broken chapter is logged, reported in
 * {@link #errors()} and left out, and the rest still works.
 */
public record TutorialLibrary(TutorialIndex index, Map<String, TutorialChapter> chapters, List<String> errors) {
    private static final String FOLDER = AcousticArchitect.MOD_ID + ":tutorial/";

    public static TutorialLibrary load(ResourceManager resources) {
        List<String> errors = new ArrayList<>();
        Map<String, TutorialChapter> chapters = new LinkedHashMap<>();
        TutorialIndex index = new TutorialIndex(List.of());
        try {
            JsonElement json = read(resources, "index.json");
            if (json == null) {
                errors.add("index.json: not found");
            } else {
                index = TutorialParser.parseIndex("index.json", json);
            }
        } catch (IOException | RuntimeException e) {
            errors.add(e.getMessage() == null ? "index.json: " + e : e.getMessage());
        }
        for (String id : index.chapterIds()) {
            String file = id + ".json";
            try {
                JsonElement json = read(resources, file);
                if (json == null) {
                    errors.add(file + ": listed in index.json but not found");
                } else {
                    chapters.put(id, TutorialParser.parseChapter(file, json));
                }
            } catch (IOException | RuntimeException e) {
                errors.add(e.getMessage() == null ? file + ": " + e : e.getMessage());
            }
        }
        for (String error : errors) {
            AcousticArchitect.LOG.error("Tutorial: {}", error);
        }
        return new TutorialLibrary(index, chapters, errors);
    }

    @Nullable
    private static JsonElement read(ResourceManager resources, String file) throws IOException {
        Optional<Resource> resource = resources.getResource(CoreCodec.parseId(FOLDER + file));
        if (resource.isEmpty()) {
            return null;
        }
        try (Reader reader = resource.get().openAsReader()) {
            return JsonParser.parseReader(reader);
        }
    }
}
