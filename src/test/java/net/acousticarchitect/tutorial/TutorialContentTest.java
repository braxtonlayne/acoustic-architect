package net.acousticarchitect.tutorial;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Checks every shipped tutorial file: this is the test a chapter author runs. It loads the index and every chapter
 * through the real parser, matches them against each other and against en_us.json, and walks every step through
 * the animation state. Failure messages name the file, the step and the field. Runs from the project root.
 */
class TutorialContentTest {
    private static final Path FOLDER = Path.of("src/main/resources", TutorialIndex.FOLDER);
    private static final Path LANG = Path.of("src/main/resources/assets/acoustic_architect/lang/en_us.json");
    /** Longest caption that still fits three lines at 640x360. */
    private static final int MAX_STEP_TEXT = 200;
    private static final int MAX_CALLOUT_TEXT = 40;
    private static final int MAX_TITLE_TEXT = 28;
    private static final int MAX_ROW_TEXT = 26;

    private static TutorialIndex index;
    private static final Map<String, TutorialChapter> chapters = new LinkedHashMap<>();
    private static final List<String> loadErrors = new ArrayList<>();
    private static JsonObject lang;

    @BeforeAll
    static void load() throws IOException {
        lang = JsonParser.parseString(Files.readString(LANG, StandardCharsets.UTF_8)).getAsJsonObject();
        index = TutorialParser.parseIndex("index.json",
                JsonParser.parseString(Files.readString(FOLDER.resolve("index.json"), StandardCharsets.UTF_8)));
        List<Path> files;
        try (Stream<Path> list = Files.list(FOLDER)) {
            files = list.filter(p -> p.getFileName().toString().endsWith(".json")
                    && !p.getFileName().toString().equals("index.json")).sorted().toList();
        }
        for (Path file : files) {
            String name = file.getFileName().toString();
            try {
                TutorialChapter chapter = TutorialParser.parseChapter(name,
                        JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)));
                chapters.put(chapter.id(), chapter);
            } catch (RuntimeException e) {
                loadErrors.add(e instanceof TutorialFormatException ? e.getMessage() : name + ": " + e);
            }
        }
    }

    @Test
    void everyChapterFileParses() {
        assertEquals(List.of(), loadErrors, "tutorial files with format errors (see docs/TUTORIAL_FORMAT.md)");
        assertTrue(chapters.size() >= 3, "the three model chapters are present");
    }

    @Test
    void indexAndFilesListTheSameChapters() {
        List<String> problems = new ArrayList<>();
        Set<String> listed = new TreeSet<>(index.chapterIds());
        for (String id : listed) {
            if (!Files.isRegularFile(FOLDER.resolve(id + ".json"))) {
                problems.add("index.json lists '" + id + "' but tutorial/" + id + ".json does not exist");
            }
        }
        try (Stream<Path> list = Files.list(FOLDER)) {
            list.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json") && !n.equals("index.json"))
                    .map(n -> n.substring(0, n.length() - 5)).filter(id -> !listed.contains(id)).sorted()
                    .forEach(id -> problems.add("tutorial/" + id + ".json is not listed in index.json: add \"" + id
                            + "\" to a category's chapters"));
        } catch (IOException e) {
            problems.add("cannot list " + FOLDER + ": " + e);
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void everyLangKeyExistsAndFits() {
        List<String> problems = new ArrayList<>();
        for (TutorialIndex.Category category : index.categories()) {
            requireText(problems, "index.json: category '" + category.id() + "'", category.titleKey(),
                    MAX_TITLE_TEXT);
        }
        for (TutorialChapter chapter : chapters.values()) {
            String file = chapter.id() + ".json";
            requireText(problems, file + ": chapter title", chapter.titleKey(), MAX_TITLE_TEXT);
            for (int s = 0; s < chapter.steps().size(); s++) {
                TutorialChapter.Step step = chapter.steps().get(s);
                requireText(problems, file + ": steps[" + s + "] text", step.textKey(), MAX_STEP_TEXT);
                for (int a = 0; a < step.actions().size(); a++) {
                    TutorialAction action = step.actions().get(a);
                    String where = file + ": steps[" + s + "].actions[" + a + "]";
                    if (action.textKey != null) {
                        requireText(problems, where + " text", action.textKey, MAX_CALLOUT_TEXT);
                    }
                    for (TutorialAction.Row row : action.rows) {
                        requireText(problems, where + " row label", row.labelKey(), MAX_ROW_TEXT);
                        if (row.valueKey() != null) {
                            requireText(problems, where + " row value", row.valueKey(), MAX_ROW_TEXT);
                        }
                    }
                }
            }
        }
        assertEquals(List.of(), problems, "lang problems (add the keys to en_us.json, keep it sorted)");
    }

    private static void requireText(List<String> problems, String where, String key, int maxLength) {
        if (!lang.has(key) || !lang.get(key).isJsonPrimitive() || lang.get(key).getAsString().isBlank()) {
            problems.add(where + ": lang key '" + key + "' is missing from en_us.json");
            return;
        }
        String text = lang.get(key).getAsString();
        if (text.length() > maxLength) {
            problems.add(where + ": '" + key + "' is " + text.length() + " characters; at most " + maxLength
                    + " fit on a small screen");
        }
    }

    /** The screen builds its own keys from prefixes, so LangCoverageTest's literal scan does not see them. */
    @Test
    void theScreensOwnKeysExist() {
        List<String> problems = new ArrayList<>();
        for (String key : List.of("title", "back", "next", "next_chapter", "replay", "chapters", "step", "progress",
                "sounds", "drag_hint", "empty", "toggle.on")) {
            requireText(problems, "tutorial screen", "screen.acoustic_architect.tutorial." + key, 80);
        }
        for (TutorialAction.Click click : TutorialAction.Click.values()) {
            if (click != TutorialAction.Click.NONE) {
                requireText(problems, "click hint", "screen.acoustic_architect.tutorial.click."
                        + click.name().toLowerCase(java.util.Locale.ROOT), 24);
            }
        }
        for (String key : List.of("tooltip.acoustic_architect.tutorial.open",
                "tooltip.acoustic_architect.tutorial.replay", "tooltip.acoustic_architect.tutorial.sounds",
                "key.acoustic_architect.tutorial", "commands.acoustic_architect.tutorial.unknown",
                "screen.acoustic_architect.toast.tutorial_unsaved",
                "screen.acoustic_architect.toast.tutorial_unsaved.detail")) {
            requireText(problems, "tutorial entry points", key, 120);
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void noTutorialLangKeyIsLeftOver() {
        Set<String> used = new TreeSet<>();
        for (TutorialIndex.Category category : index.categories()) {
            used.add(category.titleKey());
        }
        for (TutorialChapter chapter : chapters.values()) {
            used.addAll(chapter.langKeys());
        }
        Set<String> unused = new TreeSet<>();
        for (String key : lang.keySet()) {
            if (key.startsWith(TutorialParser.KEY_PREFIX) && !used.contains(key)) {
                unused.add(key);
            }
        }
        assertEquals(Set.of(), unused, "tutorial.* keys in en_us.json that no chapter uses (typo, or delete them)");
    }

    @Test
    void everyStepAnimatesSanely() {
        SceneTimeline timeline = new SceneTimeline();
        SceneCamera camera = new SceneCamera();
        List<String> problems = new ArrayList<>();
        for (TutorialChapter chapter : chapters.values()) {
            for (int s = 0; s < chapter.steps().size(); s++) {
                String where = chapter.id() + ".json: steps[" + s + "]";
                timeline.enter(chapter, s);
                int duration = timeline.stepDuration();
                boolean[] everShown = new boolean[timeline.visualCount()];
                float[] times = {0f, 0.5f, 1f, duration * 0.25f, duration * 0.5f, duration * 0.75f, duration - 1f,
                        duration, duration + 40f};
                for (float t : times) {
                    for (int i = 0; i < timeline.cellCount(); i++) {
                        float scale = timeline.cellScale(i, t), drop = timeline.cellDrop(i, t);
                        if (!(scale >= 0f && scale <= 1f) || !(drop >= 0f && drop <= SceneTimeline.DROP_HEIGHT)) {
                            problems.add(where + ": block at [" + timeline.cellX(i) + ", " + timeline.cellY(i) + ", "
                                    + timeline.cellZ(i) + "] has scale " + scale + " drop " + drop + " at t=" + t);
                        }
                    }
                    for (int i = 0; i < timeline.visualCount(); i++) {
                        float alpha = timeline.visualAlpha(i, t), progress = timeline.visualProgress(i, t);
                        everShown[i] |= alpha > 0.99f;
                        if (!(alpha >= 0f && alpha <= 1f) || !(progress >= 0f && progress <= 1f)) {
                            problems.add(where + ": visual " + i + " has alpha " + alpha + " progress " + progress
                                    + " at t=" + t);
                        }
                    }
                    float yaw = timeline.yaw(t), pitch = timeline.pitch(t), zoom = timeline.zoom(t);
                    if (!(pitch >= TutorialParser.MIN_PITCH && pitch <= TutorialParser.MAX_PITCH)
                            || !(zoom >= TutorialParser.MIN_ZOOM && zoom <= TutorialParser.MAX_ZOOM)
                            || Float.isNaN(yaw)) {
                        problems.add(where + ": camera yaw " + yaw + " pitch " + pitch + " zoom " + zoom + " at t="
                                + t);
                    }
                    camera.set(0, 0, 400, 220, chapter.scene().size(), yaw, pitch, zoom);
                    camera.project(chapter.scene().size() * 0.5f, SceneCamera.LOOK_AT_Y,
                            chapter.scene().size() * 0.5f);
                    if (Math.abs(camera.sx - 200f) > 0.01f || Math.abs(camera.sy - 110f) > 0.01f) {
                        problems.add(where + ": the stage centre is not in the middle of the view at t=" + t);
                    }
                }
                for (int i = 0; i < everShown.length; i++) {
                    TutorialAction a = timeline.visual(i);
                    if (!everShown[i] && a.duration < 0) {
                        problems.add(where + ": a " + a.type + " that starts at " + a.at
                                + " never becomes fully visible; start it earlier");
                    }
                }
            }
        }

        assertEquals(List.of(), problems);
    }

    @Test
    void timelineQueriesDoNotAllocate() {
        TutorialChapter chapter = chapters.get("box_zone");
        assertNotNull(chapter, "box_zone is one of the model chapters");
        SceneTimeline timeline = new SceneTimeline();
        SceneCamera camera = new SceneCamera();
        timeline.enter(chapter, chapter.steps().size() - 1);
        float[] sink = new float[1];
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().getId();
        long before = 0;
        int calls = 20_000;
        for (int round = 0; round < 2; round++) {
            before = bean.getThreadAllocatedBytes(thread);
            for (int n = 0; n < calls; n++) {
                float t = n % 150;
                camera.set(0, 0, 400, 220, chapter.scene().size(), timeline.yaw(t), timeline.pitch(t),
                        timeline.zoom(t));
                for (int i = 0; i < timeline.cellCount(); i++) {
                    if (timeline.cellSpec(i, t) != null) {
                        camera.project(timeline.cellX(i), timeline.cellY(i) + timeline.cellDrop(i, t),
                                timeline.cellZ(i));
                        sink[0] += camera.sx * timeline.cellScale(i, t);
                    }
                }
                for (int i = 0; i < timeline.visualCount(); i++) {
                    sink[0] += timeline.visualAlpha(i, t) + timeline.visualAge(i, t) + timeline.visualProgress(i, t)
                            + timeline.visual(i).x;
                }
            }
        }
        long perFrame = (bean.getThreadAllocatedBytes(thread) - before) / calls;
        assertEquals(0L, perFrame, "bytes allocated per simulated frame");
        assertFalse(Float.isNaN(sink[0]));
    }
}
