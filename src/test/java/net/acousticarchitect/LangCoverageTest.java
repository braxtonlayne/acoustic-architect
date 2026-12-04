package net.acousticarchitect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.zone.ShapeType;
import net.acousticarchitect.core.zone.ZoneTrigger;
import org.junit.jupiter.api.Test;

/**
 * Keeps en_us.json in step with the code: every literal translation key used in src/main/java must exist, the
 * runtime-built prefixes must cover every enum value, and the file must stay parseable, sorted and non-empty.
 * Runs with the project root as the working directory. Mirrors tools/check-lang.mjs.
 */
class LangCoverageTest {
    private static final Path LANG = Path.of("src/main/resources/assets/acoustic_architect/lang/en_us.json");
    private static final Path SOURCES = Path.of("src/main/java");
    private static final Pattern LITERAL_KEY = Pattern.compile(
            "\"((?:item|message|error|commands|screen|tooltip|key|itemGroup|subtitles|gui|options)"
                    + "\\.acoustic_architect\\.[a-z0-9_.]+)\"");
    private static final String REEL_TRIGGER_PREFIX = "item.acoustic_architect.acoustic_reel.trigger.";
    private static final String SHAPE_PREFIX = "commands.acoustic_architect.shape.";

    @Test
    void everyLiteralKeyInCodeHasAnEnglishString() throws IOException {
        JsonObject lang = loadLang();
        Map<String, String> missing = new java.util.TreeMap<>();
        List<Path> javaFiles;
        try (Stream<Path> files = Files.walk(SOURCES)) {
            javaFiles = files.filter(f -> f.toString().endsWith(".java")).toList();
        }
        for (Path p : javaFiles) {
            Matcher m = LITERAL_KEY.matcher(Files.readString(p, StandardCharsets.UTF_8));
            while (m.find()) {
                String key = m.group(1);
                if (!key.endsWith(".") && !lang.has(key)) {
                    missing.putIfAbsent(key, p.toString());
                }
            }
        }
        assertTrue(missing.isEmpty(), "Keys used in code but missing from en_us.json: " + missing);
    }

    @Test
    void everyRegisteredItemHasADisplayName() throws IOException {
        JsonObject lang = loadLang();
        Pattern register = Pattern.compile("ITEMS\\.register\\(\"([a-z0-9_]+)\"");
        Matcher m = register.matcher(Files.readString(SOURCES.resolve("net/acousticarchitect/item/AAItems.java"),
                StandardCharsets.UTF_8));
        List<String> absent = new ArrayList<>();
        int items = 0;
        while (m.find()) {
            items++;
            String key = "item." + AcousticArchitect.MOD_ID + "." + m.group(1);
            if (!lang.has(key)) {
                absent.add(key);
            }
        }
        assertTrue(items >= 2, "expected the baton and the reel to be registered in AAItems");
        assertEquals(List.of(), absent, "Item display names missing");
    }

    @Test
    void everyReelTriggerHasAKey() throws IOException {
        JsonObject lang = loadLang();
        List<String> absent = new ArrayList<>();
        for (BindingTrigger t : BindingTrigger.values()) {
            String key = REEL_TRIGGER_PREFIX + t.name().toLowerCase(Locale.ROOT);
            if (!lang.has(key)) {
                absent.add(key);
            }
        }
        for (ZoneTrigger t : ZoneTrigger.values()) {
            String key = REEL_TRIGGER_PREFIX + t.name().toLowerCase(Locale.ROOT);
            if (!lang.has(key)) {
                absent.add(key);
            }
        }
        assertEquals(List.of(), absent, "Reel trigger keys missing");
    }

    @Test
    void everyShapeTypeHasACommandKey() throws IOException {
        JsonObject lang = loadLang();
        List<String> absent = new ArrayList<>();
        for (ShapeType s : ShapeType.values()) {
            String key = SHAPE_PREFIX + s.name().toLowerCase(Locale.ROOT);
            if (!lang.has(key)) {
                absent.add(key);
            }
        }
        assertEquals(List.of(), absent, "Shape keys missing");
    }

    @Test
    void fileIsSortedAndHasNoEmptyValues() throws IOException {
        JsonObject lang = loadLang();
        List<String> keys = new ArrayList<>(lang.keySet());
        List<String> sorted = new ArrayList<>(keys);
        sorted.sort(null);
        assertEquals(sorted, keys, "en_us.json keys must be sorted");
        Set<String> blank = new TreeSet<>();
        for (Map.Entry<String, JsonElement> e : lang.entrySet()) {
            if (!e.getValue().isJsonPrimitive() || e.getValue().getAsString().isBlank()) {
                blank.add(e.getKey());
            }
        }
        assertTrue(blank.isEmpty(), "Keys with empty or non-string values: " + blank);
    }

    /** Parses the file and fails on duplicate keys (JsonObject would silently keep the last one). */
    private static JsonObject loadLang() throws IOException {
        String text = Files.readString(LANG, StandardCharsets.UTF_8);
        JsonObject lang = JsonParser.parseString(text).getAsJsonObject();
        // JsonObject silently keeps the last duplicate, so count keys in the raw text too.
        Matcher m = Pattern.compile("^\\s*\"([^\"]+)\"\\s*:", Pattern.MULTILINE).matcher(text);
        int count = 0;
        Set<String> seen = new TreeSet<>();
        while (m.find()) {
            count++;
            seen.add(m.group(1));
        }
        assertEquals(count, seen.size(), "en_us.json has duplicate keys");
        assertEquals(count, lang.size(), "en_us.json key count mismatch");
        return lang;
    }
}
