package net.acousticarchitect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** Every file the custom music discs point at exists and is shaped right. Runs from the project root. */
class DiscAssetsTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/acoustic_architect");
    private static final Path DATA = Path.of("src/main/resources/data");
    private static final String NS = "acoustic_architect:";

    private static JsonObject json(Path p) throws IOException {
        assertTrue(Files.isRegularFile(p), "missing " + p);
        return JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Test
    void itemModelsUseSixteenBySixteenTextures() throws IOException {
        for (String item : new String[] {"blank_disc", "custom_disc"}) {
            JsonObject model = json(ASSETS.resolve("models/item/" + item + ".json"));
            assertEquals("minecraft:item/generated", model.get("parent").getAsString());
            assertEquals(NS + "item/" + item, model.getAsJsonObject("textures").get("layer0").getAsString());
            BufferedImage image = ImageIO.read(ASSETS.resolve("textures/item/" + item + ".png").toFile());
            assertEquals(16, image.getWidth(), item);
            assertEquals(16, image.getHeight(), item);
        }
    }

    @Test
    void theTwoDiscsLookDifferent() throws IOException {
        BufferedImage blank = ImageIO.read(ASSETS.resolve("textures/item/blank_disc.png").toFile());
        BufferedImage burned = ImageIO.read(ASSETS.resolve("textures/item/custom_disc.png").toFile());
        int different = 0;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                if (blank.getRGB(x, y) != burned.getRGB(x, y)) {
                    different++;
                }
            }
        }
        assertTrue(different >= 10, "the label colour should tell them apart (" + different + " pixels differ)");
    }

    @Test
    void customDiscIsAMusicDiscAndBlankIsNot() throws IOException {
        String values = json(DATA.resolve("minecraft/tags/items/music_discs.json")).getAsJsonArray("values").toString();
        assertTrue(values.contains(NS + "custom_disc"), "a jukebox only takes items in the music_discs tag");
        assertFalse(values.contains(NS + "blank_disc"));
    }

    @Test
    void blankDiscRecipeUsesVanillaIngredientsOnly() throws IOException {
        JsonObject recipe = json(DATA.resolve("acoustic_architect/recipes/blank_disc.json"));
        assertEquals(NS + "blank_disc", recipe.getAsJsonObject("result").get("item").getAsString());
        JsonObject key = recipe.getAsJsonObject("key");
        String pattern = String.join("", recipe.getAsJsonArray("pattern").asList().stream()
                .map(e -> e.getAsString()).toList());
        for (char c : pattern.toCharArray()) {
            assertTrue(c == ' ' || key.has(String.valueOf(c)), "pattern uses undefined key " + c);
        }
        for (String k : key.keySet()) {
            JsonObject ingredient = key.getAsJsonObject(k);
            String id = ingredient.has("item") ? ingredient.get("item").getAsString() : ingredient.get("tag").getAsString();
            assertTrue(id.startsWith("minecraft:"), id);
        }
    }

    @Test
    void customDiscHasNoRecipe() {
        assertFalse(Files.exists(DATA.resolve("acoustic_architect/recipes/custom_disc.json")),
                "custom discs are only made by burning");
    }

    @Test
    void mixinsAreRegisteredAndExist() throws IOException {
        JsonObject mixins = json(Path.of("src/main/resources/acoustic_architect.mixins.json"));
        String common = mixins.getAsJsonArray("mixins").toString();
        String client = mixins.getAsJsonArray("client").toString();
        assertTrue(common.contains("JukeboxBlockEntityMixin") && common.contains("JukeboxBlockMixin"));
        assertTrue(client.contains("client.LevelRendererMixin"));
        for (String m : new String[] {"JukeboxBlockEntityMixin", "JukeboxBlockMixin", "client/LevelRendererMixin"}) {
            assertTrue(Files.isRegularFile(Path.of("src/main/java/net/acousticarchitect/mixin/" + m + ".java")), m);
        }
    }

    @Test
    void placeholderSoundHasNoSoundsJsonEntry() throws IOException {
        Path sounds = ASSETS.resolve("sounds.json");
        if (Files.exists(sounds)) {
            assertFalse(json(sounds).has("disc_placeholder"), "the placeholder must stay silent and unused");
        }
    }
}
