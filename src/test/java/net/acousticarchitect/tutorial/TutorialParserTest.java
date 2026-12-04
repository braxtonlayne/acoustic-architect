package net.acousticarchitect.tutorial;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The parser's rules and error messages, the timeline's block and visual animation, the camera and the progress file. */
class TutorialParserTest {
    private static final String HEAD = "{\"id\":\"demo\",\"icon\":\"minecraft:stone\",\"scene\":{\"size\":5,"
            + "\"blocks\":[{\"pos\":[2,1,2],\"block\":\"minecraft:oak_door\",\"state\":{\"half\":\"lower\"}}]},"
            + "\"steps\":[";

    private static TutorialChapter parse(String steps) {
        return TutorialParser.parseChapter("demo.json", JsonParser.parseString(HEAD + steps + "]}"));
    }

    private static String errorOf(String steps) {
        return assertThrows(TutorialFormatException.class, () -> parse(steps)).getMessage();
    }

    @Test
    void shortKeysBelongToTheChapterAndDottedKeysAreFull() {
        TutorialChapter c = parse("{\"text\":\"hello\",\"duration\":40,\"actions\":[{\"type\":\"callout\","
                + "\"point\":[1,1,1],\"text\":\"screen.acoustic_architect.inspector.create\"}]}");
        assertEquals("tutorial.acoustic_architect.demo.hello", c.steps().get(0).textKey());
        assertEquals("screen.acoustic_architect.inspector.create", c.steps().get(0).actions().get(0).textKey);
        assertEquals("tutorial.acoustic_architect.demo.title", c.titleKey());
        assertTrue(c.langKeys().contains("tutorial.acoustic_architect.demo.hello"));
    }

    @Test
    void errorsNameFileStepActionAndField() {
        assertEquals("demo.json: steps[0].actions[0] (highlight_box): field 'to' is missing",
                errorOf("{\"text\":\"a\",\"duration\":40,\"actions\":[{\"type\":\"highlight_box\",\"from\":[1,1,1]}]}"));
        assertTrue(errorOf("{\"text\":\"a\",\"duration\":40,\"actions\":[{\"type\":\"explode\"}]}")
                .startsWith("demo.json: steps[0].actions[0] (explode): field 'type' is 'explode'; use one of [place,"));
        assertTrue(errorOf("{\"text\":\"a\",\"duration\":40,\"actions\":[{\"type\":\"remove\",\"pos\":[1,1,1],"
                + "\"colour\":\"music\"}]}").contains("field 'colour' is not a known field here"));
        assertTrue(errorOf("{\"text\":\"Hello there\",\"duration\":40}").contains("write a short key name"));
        assertTrue(errorOf("{\"text\":\"a\",\"duration\":5}").contains("field 'duration' is 5; allowed 20..400"));
        assertTrue(errorOf("{\"text\":\"a\",\"duration\":40,\"actions\":[{\"type\":\"place\",\"pos\":[5,1,1],"
                + "\"block\":\"minecraft:stone\"}]}").contains("x and z must be 0..4"));
        assertTrue(errorOf("{\"text\":\"a\",\"duration\":40,\"actions\":[{\"type\":\"place\",\"pos\":[1,1,1],"
                + "\"block\":\"stone\"}]}").contains("write a full id like minecraft:oak_door"));
        assertTrue(errorOf("{\"text\":\"a\",\"duration\":40,\"actions\":[{\"type\":\"sound\",\"point\":[1,1,1],"
                + "\"channel\":\"loud\"}]}").contains("use one of [music, ambient, sfx]"));
        assertTrue(errorOf("{\"text\":\"a\",\"duration\":40,\"actions\":[{\"type\":\"callout\",\"at\":30,\"for\":20,"
                + "\"point\":[1,1,1],\"text\":\"b\"}]}").contains("runs past the step's duration 40"));
    }

    @Test
    void theStoryMustBePossible() {
        assertTrue(errorOf("{\"text\":\"a\",\"duration\":40,\"actions\":[{\"type\":\"remove\",\"pos\":[1,1,1]}]}")
                .contains("there is no block at [1, 1, 1] to remove"));
        assertTrue(errorOf("{\"text\":\"a\",\"duration\":40,\"actions\":[{\"type\":\"blockstate\",\"pos\":[1,1,1],"
                + "\"state\":{\"open\":true}}]}").contains("there is no block at [1, 1, 1] to change"));
        assertTrue(errorOf("{\"text\":\"a\",\"duration\":40,\"actions\":[{\"type\":\"clear\",\"target\":\"zone\"}]}")
                .contains("nothing with id 'zone'"));
        String box = "{\"type\":\"highlight_box\",\"from\":[1,1,1],\"to\":[2,2,2],\"id\":\"zone\",\"keep\":true}";
        assertTrue(errorOf("{\"text\":\"a\",\"duration\":40,\"actions\":[" + box + "]},{\"text\":\"b\","
                + "\"duration\":40,\"actions\":[" + box + "]}").contains("'zone' is already used"));
        assertTrue(assertThrows(TutorialFormatException.class, () -> TutorialParser.parseChapter("other.json",
                JsonParser.parseString(HEAD + "{\"text\":\"a\",\"duration\":40}]}"))).getMessage()
                .contains("they must match"));
    }

    /** docs/TUTORIAL_FORMAT.md is what chapter authors copy from, so its complete example must be a valid chapter. */
    @Test
    void theDocumentedExampleParses() throws IOException {
        String doc = Files.readString(Path.of("docs/TUTORIAL_FORMAT.md")).replace("\r\n", "\n");
        int section = doc.indexOf("## A complete example");
        int start = doc.indexOf("```json\n", section) + 8;
        int end = doc.indexOf("\n```", start);
        assertTrue(section > 0 && start > 8 && end > start, "the example block is in the doc");
        TutorialChapter c = TutorialParser.parseChapter("lever_lamp.json",
                JsonParser.parseString(doc.substring(start, end)));
        assertEquals(3, c.steps().size());
        for (TutorialAction.Type type : TutorialAction.Type.values()) {
            assertTrue(doc.contains("`" + type.name().toLowerCase(java.util.Locale.ROOT) + "`"),
                    "the doc describes the action " + type);
        }
        SceneTimeline t = new SceneTimeline();
        t.enter(c, 2);
        assertEquals(1f, t.visualAlpha(0, 0f), 0f, "the kept box is still there when step 3 starts");
        assertEquals(0f, t.visualAlpha(0, 20f), 0f, "and cleared soon after");
    }

    @Test
    void indexRejectsDuplicates() {

        TutorialIndex index = TutorialParser.parseIndex("index.json", JsonParser.parseString(
                "{\"categories\":[{\"id\":\"basics\",\"chapters\":[\"a\",\"b\"]},{\"id\":\"zones\",\"chapters\":[]}]}"));
        assertEquals(java.util.List.of("a", "b"), index.chapterIds());
        assertEquals("tutorial.acoustic_architect.category.basics", index.categories().get(0).titleKey());
        assertTrue(assertThrows(TutorialFormatException.class, () -> TutorialParser.parseIndex("index.json",
                JsonParser.parseString("{\"categories\":[{\"id\":\"basics\",\"chapters\":[\"a\"]},{\"id\":\"zones\","
                        + "\"chapters\":[\"a\"]}]}"))).getMessage().contains("chapter 'a' is listed twice"));
        assertFalse(TutorialIndex.builtinChapterIds().isEmpty(), "the shipped index is on the classpath");
    }

    @Test
    void blocksDropInChangeStateAndShrinkAway() {
        TutorialChapter c = parse("{\"text\":\"a\",\"duration\":60,\"actions\":["
                + "{\"type\":\"place\",\"at\":10,\"pos\":[1,1,1],\"block\":\"minecraft:stone\"},"
                + "{\"type\":\"blockstate\",\"at\":20,\"pos\":[2,1,2],\"state\":{\"open\":true}},"
                + "{\"type\":\"remove\",\"at\":30,\"pos\":[2,1,2]}]},"
                + "{\"text\":\"b\",\"duration\":40}");
        SceneTimeline t = new SceneTimeline();
        t.enter(c, 0);
        assertEquals(2, t.cellCount());
        int door = t.cellX(0) == 2 ? 0 : 1, stone = 1 - door;
        assertNull(t.cellSpec(stone, 9f));
        assertEquals("minecraft:stone", t.cellSpec(stone, 10f).block());
        assertEquals(SceneTimeline.DROP_HEIGHT, t.cellDrop(stone, 10f), 1e-4f);
        assertEquals(0f, t.cellDrop(stone, 10f + SceneTimeline.DROP_TICKS), 1e-4f);
        assertEquals("lower", t.cellSpec(door, 0f).props().get("half"));
        assertNull(t.cellSpec(door, 0f).props().get("open"));
        assertEquals("true", t.cellSpec(door, 25f).props().get("open"));
        assertEquals("lower", t.cellSpec(door, 25f).props().get("half"));
        assertNotNull(t.cellSpec(door, 32f), "still drawn while it shrinks");
        assertTrue(t.cellScale(door, 32f) < 1f && t.cellScale(door, 32f) > 0f);
        assertNull(t.cellSpec(door, 36f));
        // The next step starts from where this one ended.
        t.enter(c, 1);
        assertEquals(1, t.cellCount());
        assertEquals("minecraft:stone", t.cellSpec(0, 0f).block());
        assertEquals(0f, t.cellDrop(0, 0f), 0f);
    }

    @Test
    void keptVisualsCarryOverUntilCleared() {
        TutorialChapter c = parse("{\"text\":\"a\",\"duration\":40,\"actions\":["
                + "{\"type\":\"highlight_box\",\"at\":10,\"from\":[1,1,1],\"to\":[2,2,2],\"id\":\"zone\",\"keep\":true},"
                + "{\"type\":\"callout\",\"at\":0,\"for\":20,\"point\":[1,1,1],\"text\":\"x\"}]},"
                + "{\"text\":\"b\",\"duration\":40,\"actions\":[{\"type\":\"camera\",\"at\":0,\"for\":10,\"yaw\":90}]},"
                + "{\"text\":\"c\",\"duration\":40,\"actions\":[{\"type\":\"clear\",\"at\":10,\"target\":\"zone\"}]},"
                + "{\"text\":\"d\",\"duration\":40}");
        SceneTimeline t = new SceneTimeline();
        t.enter(c, 0);
        assertEquals(2, t.visualCount());
        int box = t.visual(0).type == TutorialAction.Type.HIGHLIGHT_BOX ? 0 : 1, callout = 1 - box;
        assertEquals(0f, t.visualAlpha(box, 10f), 0f);
        assertEquals(1f, t.visualAlpha(box, 10f + SceneTimeline.FADE_TICKS), 1e-4f);
        assertEquals(1f, t.visualAlpha(box, 500f), 0f);
        assertEquals(1f, t.visualAlpha(callout, 10f), 0f);
        assertEquals(0f, t.visualAlpha(callout, 20f), 0f);
        assertEquals(3f, t.visual(box).x1, 0f);
        t.enter(c, 1);
        assertEquals(1, t.visualCount());
        assertEquals(1f, t.visualAlpha(0, 0f), 0f);
        assertEquals(35f, t.yaw(0f), 1e-3f);
        assertEquals(90f, t.yaw(10f), 1e-3f);
        t.enter(c, 2);
        assertEquals(90f, t.yaw(0f), 1e-3f);
        assertEquals(1f, t.visualAlpha(0, 9f), 0f);
        assertEquals(0f, t.visualAlpha(0, 10f + SceneTimeline.FADE_TICKS), 1e-4f);
        t.enter(c, 3);
        assertEquals(0, t.visualCount());
    }

    @Test
    void cameraLooksDownOnTheStage() {
        SceneCamera cam = new SceneCamera();
        cam.set(100, 50, 300, 200, 7, 0f, 30f, 1f);
        cam.project(3.5f, SceneCamera.LOOK_AT_Y, 3.5f);
        assertEquals(250f, cam.sx, 1e-3f);
        assertEquals(150f, cam.sy, 1e-3f);
        cam.project(3.5f, 4f, 3.5f);
        assertTrue(cam.sy < 150f, "higher points are higher on screen");
        float highDepth = cam.depth;
        cam.project(4.5f, SceneCamera.LOOK_AT_Y, 3.5f);
        assertTrue(cam.sx > 250f, "+x is to the right at yaw 0");
        cam.project(3.5f, SceneCamera.LOOK_AT_Y, 6f);
        assertTrue(cam.sy > 150f && cam.depth > 0f, "+z is toward the viewer and lower on screen");
        assertTrue(highDepth > 0f, "the tops of blocks face the viewer");
        assertTrue(SceneCamera.fitScale(640, 200, 9) < SceneCamera.fitScale(1280, 400, 9));
    }

    @Test
    void progressSurvivesAReloadAndABrokenFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("sub").resolve("tutorial.txt");
        TutorialProgress p = TutorialProgress.load(file);
        assertFalse(p.isDone("box_zone"));
        assertTrue(p.sounds());
        assertTrue(p.markDone("box_zone"));
        assertFalse(p.markDone("box_zone"));
        p.setSounds(false);
        TutorialProgress again = TutorialProgress.load(file);
        assertTrue(again.isDone("box_zone"));
        assertFalse(again.sounds());
        assertEquals(1, again.doneCount());
        Files.write(file, new byte[] {(byte) 0xFF, (byte) 0xFE, 0, 1, 2});
        assertEquals(0, TutorialProgress.load(file).doneCount());
    }
}
