package net.acousticarchitect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** Every file the Acoustic Speaker block points at exists and is shaped right. Runs from the project root. */
class SpeakerAssetsTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/acoustic_architect");
    private static final Path DATA = Path.of("src/main/resources/data");
    private static final String NS = "acoustic_architect:";

    private static JsonObject json(Path p) throws IOException {
        assertTrue(Files.isRegularFile(p), "missing " + p);
        return JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Test
    void blockstateCoversEveryStateAndEveryModelExists() throws IOException {
        JsonObject variants = json(ASSETS.resolve("blockstates/speaker.json")).getAsJsonObject("variants");
        List<String> expected = new ArrayList<>();
        for (String facing : List.of("north", "south", "east", "west", "up", "down")) {
            for (String powered : List.of("false", "true")) {
                expected.add("facing=" + facing + ",powered=" + powered);
            }
        }
        for (String key : expected) {
            assertTrue(variants.has(key), "blockstate has no variant " + key);
        }
        assertEquals(expected.size(), variants.size());
        for (var entry : variants.entrySet()) {
            String model = entry.getValue().getAsJsonObject().get("model").getAsString();
            assertTrue(model.startsWith(NS + "block/"), model);
            assertTrue(Files.isRegularFile(ASSETS.resolve("models/" + model.substring(NS.length()) + ".json")),
                    "missing model " + model);
            boolean powered = entry.getKey().endsWith("true");
            assertEquals(powered, model.endsWith("_powered"), entry.getKey());
        }
    }

    @Test
    void modelTexturesAreSixteenBySixteenPngs() throws IOException {
        List<Path> models = List.of(ASSETS.resolve("models/block/speaker.json"),
                ASSETS.resolve("models/block/speaker_powered.json"));
        for (Path model : models) {
            JsonObject o = json(model);
            assertEquals("minecraft:block/cube", o.get("parent").getAsString());
            for (var tex : o.getAsJsonObject("textures").entrySet()) {
                String ref = tex.getValue().getAsString();
                assertTrue(ref.startsWith(NS + "block/"), ref);
                Path png = ASSETS.resolve("textures/" + ref.substring(NS.length()) + ".png");
                assertTrue(Files.isRegularFile(png), "missing texture " + ref);
                BufferedImage image = ImageIO.read(png.toFile());
                assertEquals(16, image.getWidth(), ref);
                assertEquals(16, image.getHeight(), ref);
            }
        }
    }

    @Test
    void itemModelUsesTheBlockModel() throws IOException {
        JsonObject o = json(ASSETS.resolve("models/item/speaker.json"));
        assertEquals(NS + "block/speaker", o.get("parent").getAsString());
    }

    @Test
    void lootTableDropsTheSpeakerItself() throws IOException {
        JsonObject loot = json(DATA.resolve("acoustic_architect/loot_tables/blocks/speaker.json"));
        JsonElement entry = loot.getAsJsonArray("pools").get(0).getAsJsonObject().getAsJsonArray("entries").get(0);
        assertEquals(NS + "speaker", entry.getAsJsonObject().get("name").getAsString());
    }

    @Test
    void recipeCraftsTheSpeakerFromVanillaItems() throws IOException {
        JsonObject recipe = json(DATA.resolve("acoustic_architect/recipes/speaker.json"));
        assertEquals(NS + "speaker", recipe.getAsJsonObject("result").get("item").getAsString());
        JsonObject key = recipe.getAsJsonObject("key");
        String pattern = String.join("", recipe.getAsJsonArray("pattern").asList().stream()
                .map(JsonElement::getAsString).toList());
        for (char c : pattern.toCharArray()) {
            if (c != ' ') {
                assertTrue(key.has(String.valueOf(c)), "pattern uses undefined key " + c);
            }
        }
        for (String k : key.keySet()) {
            assertTrue(key.getAsJsonObject(k).get("item").getAsString().startsWith("minecraft:"));
        }
    }

    @Test
    void speakerIsMineableWithAPickaxe() throws IOException {
        JsonObject tag = json(DATA.resolve("minecraft/tags/blocks/mineable/pickaxe.json"));
        assertTrue(tag.getAsJsonArray("values").toString().contains(NS + "speaker"));
    }
}
