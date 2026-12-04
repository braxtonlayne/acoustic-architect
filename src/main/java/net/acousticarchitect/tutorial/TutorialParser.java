package net.acousticarchitect.tutorial;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import net.acousticarchitect.core.CoreCodec;

/**
 * Turns tutorial JSON into {@link TutorialChapter}s and {@link TutorialIndex}. Strict on purpose: an unknown field, a
 * missing field, a value out of range or an action that cannot work (removing a block that is not there, clearing an
 * id nobody kept) is a {@link TutorialFormatException} whose message says which file, which step and action, and
 * which field. No game classes beyond id parsing, so the unit tests run it over every shipped file.
 */
public final class TutorialParser {
    /** Prefix of every tutorial lang key. */
    public static final String KEY_PREFIX = "tutorial.acoustic_architect.";

    public static final int MIN_SIZE = 3, MAX_SIZE = 15;
    /** Highest block layer; the floor is y = 0 and blocks stand on y = 1 and up. */
    public static final int MAX_Y = 8;
    public static final int MAX_STEPS = 12;
    public static final int MIN_STEP_TICKS = 20, MAX_STEP_TICKS = 400;
    public static final int MAX_ACTIONS = 24;
    public static final int MAX_ROWS = 7;
    public static final float MIN_ZOOM = 0.5f, MAX_ZOOM = 2.5f;
    public static final float MIN_PITCH = 5f, MAX_PITCH = 85f;

    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_]{0,39}");
    private static final Pattern FULL_KEY = Pattern.compile("[a-z]+\\.acoustic_architect\\.[a-z0-9_.]+");
    private static final Pattern PROP = Pattern.compile("[a-z0-9_]+");
    private static final List<String> CHANNELS = List.of("music", "ambient", "sfx");

    private TutorialParser() {
    }

    // ---- index --------------------------------------------------------------------------------------------------

    public static TutorialIndex parseIndex(String file, JsonElement json) {
        Node root = Node.root(file, json);
        List<TutorialIndex.Category> categories = new ArrayList<>();
        Set<String> categoryIds = new HashSet<>();
        Set<String> chapterIds = new HashSet<>();
        JsonArray array = root.array("categories", 1, 16);
        for (int i = 0; i < array.size(); i++) {
            Node c = root.child("categories[" + i + "]", array.get(i));
            String id = c.id("id");
            if (!categoryIds.add(id)) {
                throw c.error("id", "category '" + id + "' is listed twice");
            }
            List<String> chapters = new ArrayList<>();
            JsonArray list = c.array("chapters", 0, 64);
            for (int j = 0; j < list.size(); j++) {
                String chapter = string(c, "chapters[" + j + "]", list.get(j));
                if (!ID.matcher(chapter).matches()) {
                    throw c.error("chapters[" + j + "]", "'" + chapter + "' is not a chapter id (a-z, 0-9, _)");
                }
                if (!chapterIds.add(chapter)) {
                    throw c.error("chapters[" + j + "]", "chapter '" + chapter + "' is listed twice in the index");
                }
                chapters.add(chapter);
            }
            c.done();
            categories.add(new TutorialIndex.Category(id, chapters));
        }
        root.done();
        return new TutorialIndex(categories);
    }

    // ---- chapter ------------------------------------------------------------------------------------------------

    /** Parses {@code <id>.json}. {@code file} is the file name, used in errors and checked against the chapter id. */
    public static TutorialChapter parseChapter(String file, JsonElement json) {
        Node root = Node.root(file, json);
        String id = root.id("id");
        if (!file.equals(id + ".json")) {
            throw root.error("id", "is '" + id + "' but the file is " + file + "; they must match (" + id + ".json)");
        }
        if (id.equals("category")) {
            throw root.error("id", "'category' is reserved for the category headings");
        }
        String icon = root.resourceId("icon");
        TutorialChapter.Scene scene = parseScene(root.child("scene", root.object("scene")));
        JsonArray stepArray = root.array("steps", 1, MAX_STEPS);
        List<TutorialChapter.Step> steps = new ArrayList<>();
        for (int i = 0; i < stepArray.size(); i++) {
            steps.add(parseStep(root.child("steps[" + i + "]", stepArray.get(i)), id, scene.size()));
        }
        root.done();
        TutorialChapter chapter = new TutorialChapter(id, icon, scene, steps);
        checkStory(file, chapter);
        return chapter;
    }

    private static TutorialChapter.Scene parseScene(Node n) {
        int size = n.intIn("size", MIN_SIZE, MAX_SIZE);
        BlockSpec floor = new BlockSpec(n.has("floor") ? n.resourceId("floor") : "minecraft:smooth_stone", Map.of());
        float yaw = 35f, pitch = 28f, zoom = 1f;
        if (n.has("camera")) {
            Node cam = n.child("camera", n.object("camera"));
            yaw = cam.has("yaw") ? cam.floatIn("yaw", -360f, 360f) : yaw;
            pitch = cam.has("pitch") ? cam.floatIn("pitch", MIN_PITCH, MAX_PITCH) : pitch;
            zoom = cam.has("zoom") ? cam.floatIn("zoom", MIN_ZOOM, MAX_ZOOM) : zoom;
            cam.done();
        }
        Map<Long, TutorialChapter.Placement> cells = new TreeMap<>();
        List<TutorialChapter.Placement> ordered = new ArrayList<>();
        if (n.has("fill")) {
            JsonArray fills = n.array("fill", 0, 64);
            for (int i = 0; i < fills.size(); i++) {
                Node f = n.child("fill[" + i + "]", fills.get(i));
                int[] a = f.blockPos("from", size), b = f.blockPos("to", size);
                BlockSpec spec = new BlockSpec(f.resourceId("block"), f.has("state") ? f.props("state") : Map.of());
                f.done();
                for (int x = Math.min(a[0], b[0]); x <= Math.max(a[0], b[0]); x++) {
                    for (int y = Math.min(a[1], b[1]); y <= Math.max(a[1], b[1]); y++) {
                        for (int z = Math.min(a[2], b[2]); z <= Math.max(a[2], b[2]); z++) {
                            put(cells, ordered, new TutorialChapter.Placement(x, y, z, spec));
                        }
                    }
                }
            }
        }
        if (n.has("blocks")) {
            JsonArray blocks = n.array("blocks", 0, 512);
            for (int i = 0; i < blocks.size(); i++) {
                Node b = n.child("blocks[" + i + "]", blocks.get(i));
                int[] p = b.blockPos("pos", size);
                boolean air = b.string("block").equals("minecraft:air");
                BlockSpec spec = new BlockSpec(b.resourceId("block"), b.has("state") ? b.props("state") : Map.of());
                b.done();
                if (air) {
                    // "minecraft:air" in blocks cuts a hole in a fill (a doorway, a window).
                    TutorialChapter.Placement old = cells.remove(key(p[0], p[1], p[2]));
                    ordered.remove(old);
                } else {
                    put(cells, ordered, new TutorialChapter.Placement(p[0], p[1], p[2], spec));
                }
            }
        }
        n.done();
        return new TutorialChapter.Scene(size, floor, yaw, pitch, zoom, ordered);
    }

    private static void put(Map<Long, TutorialChapter.Placement> cells, List<TutorialChapter.Placement> ordered,
                            TutorialChapter.Placement p) {
        TutorialChapter.Placement old = cells.put(key(p.x(), p.y(), p.z()), p);
        if (old != null) {
            ordered.remove(old);
        }
        ordered.add(p);
    }

    static long key(int x, int y, int z) {
        return ((long) x << 16) | ((long) y << 8) | z;
    }

    private static TutorialChapter.Step parseStep(Node n, String chapter, int size) {
        String text = n.langKey("text", chapter);
        int duration = n.intIn("duration", MIN_STEP_TICKS, MAX_STEP_TICKS);
        List<TutorialAction> actions = new ArrayList<>();
        if (n.has("actions")) {
            JsonArray array = n.array("actions", 0, MAX_ACTIONS);
            for (int i = 0; i < array.size(); i++) {
                JsonElement e = array.get(i);
                String typeName = e.isJsonObject() && e.getAsJsonObject().has("type")
                        && e.getAsJsonObject().get("type").isJsonPrimitive()
                        ? e.getAsJsonObject().get("type").getAsString() : "?";
                actions.add(parseAction(n.child("actions[" + i + "] (" + typeName + ")", e), chapter, size,
                        duration));
            }
        }
        n.done();
        return new TutorialChapter.Step(text, duration, actions);
    }

    private static TutorialAction parseAction(Node n, String chapter, int size, int stepDuration) {
        TutorialAction.Builder b = new TutorialAction.Builder();
        String typeName = n.string("type");
        b.type = enumOf(n, "type", typeName, TutorialAction.Type.values());
        b.at = n.has("at") ? n.intIn("at", 0, stepDuration - 1) : 0;
        boolean timed = b.type.visual || b.type == TutorialAction.Type.CAMERA;
        if (n.has("for")) {
            if (!timed) {
                throw n.error("for", "'" + typeName + "' is instant and takes no 'for'");
            }
            b.duration = n.intIn("for", 1, MAX_STEP_TICKS);
            if (b.at + b.duration > stepDuration) {
                throw n.error("for", "at " + b.at + " + for " + b.duration + " runs past the step's duration "
                        + stepDuration);
            }
        }
        if (n.has("id")) {
            if (!b.type.visual) {
                throw n.error("id", "only things that are drawn (highlights, callout, item, entity, sound, studio)"
                        + " take an 'id'");
            }
            b.id = n.id("id");
        }
        if (n.has("keep")) {
            if (!b.type.visual) {
                throw n.error("keep", "only things that are drawn can be kept");
            }
            b.keep = n.bool("keep");
            if (b.keep && b.duration >= 0) {
                throw n.error("keep", "use either 'keep' (stays until cleared) or 'for' (fades after N ticks)");
            }
        }
        switch (b.type) {
            case PLACE -> {
                pos(b, n.blockPos("pos", size));
                b.block = new BlockSpec(n.resourceId("block"), n.has("state") ? n.props("state") : Map.of());
            }
            case REMOVE -> pos(b, n.blockPos("pos", size));
            case BLOCKSTATE -> {
                pos(b, n.blockPos("pos", size));
                b.state = n.props("state");
                if (b.state.isEmpty()) {
                    throw n.error("state", "needs at least one property to change");
                }
            }
            case CAMERA -> {
                b.yaw = n.has("yaw") ? n.floatIn("yaw", -360f, 360f) : Float.NaN;
                b.pitch = n.has("pitch") ? n.floatIn("pitch", MIN_PITCH, MAX_PITCH) : Float.NaN;
                b.zoom = n.has("zoom") ? n.floatIn("zoom", MIN_ZOOM, MAX_ZOOM) : Float.NaN;
                if (Float.isNaN(b.yaw) && Float.isNaN(b.pitch) && Float.isNaN(b.zoom)) {
                    throw n.error("yaw", "a camera action needs at least one of yaw, pitch, zoom");
                }
            }
            case CLEAR -> b.target = n.id("target");
            case HIGHLIGHT_BOX, HIGHLIGHT_ROOM -> {
                int[] from = n.blockPos("from", size), to = n.blockPos("to", size);
                b.x = Math.min(from[0], to[0]);
                b.y = Math.min(from[1], to[1]);
                b.z = Math.min(from[2], to[2]);
                b.x1 = Math.max(from[0], to[0]) + 1;
                b.y1 = Math.max(from[1], to[1]) + 1;
                b.z1 = Math.max(from[2], to[2]) + 1;
                b.color = color(n, TutorialColors.MUSIC);
                b.seedX = b.x;
                b.seedY = b.y;
                b.seedZ = b.z;
                if (b.type == TutorialAction.Type.HIGHLIGHT_ROOM && n.has("seed")) {
                    int[] seed = n.blockPos("seed", size);
                    if (seed[0] < b.x || seed[0] >= b.x1 || seed[1] < b.y || seed[1] >= b.y1 || seed[2] < b.z
                            || seed[2] >= b.z1) {
                        throw n.error("seed", "must be inside from..to");
                    }
                    b.seedX = seed[0];
                    b.seedY = seed[1];
                    b.seedZ = seed[2];
                }
            }
            case HIGHLIGHT_SPHERE -> {
                point(b, n.point("center", size));
                b.radius = n.floatIn("radius", 0.5f, MAX_SIZE);
                b.color = color(n, TutorialColors.MUSIC);
            }
            case HIGHLIGHT_CYLINDER -> {
                point(b, n.point("center", size));
                b.radius = n.floatIn("radius", 0.5f, MAX_SIZE);
                b.height = n.floatIn("height", 0.5f, MAX_Y + 2);
                b.color = color(n, TutorialColors.MUSIC);
            }
            case CALLOUT -> {
                point(b, n.point("point", size));
                b.textKey = n.langKey("text", chapter);
                b.color = color(n, TutorialColors.ACCENT);
            }
            case ITEM -> {
                point(b, n.point("point", size));
                b.target = n.resourceId("item");
                b.click = n.has("click") ? enumOf(n, "click", n.string("click"), TutorialAction.Click.values())
                        : TutorialAction.Click.NONE;
            }
            case ENTITY -> {
                point(b, n.point("point", size));
                String entity = n.string("entity");
                b.target = entity.equals("player") ? entity : n.resourceId("entity");
                if (n.has("to")) {
                    float[] to = n.point("to", size);
                    b.x1 = to[0];
                    b.y1 = to[1];
                    b.z1 = to[2];
                    b.hasTo = true;
                    b.walk = n.has("walk") ? n.intIn("walk", 1, MAX_STEP_TICKS) : 40;
                }
                b.yaw = n.has("yaw") ? n.floatIn("yaw", -360f, 360f) : Float.NaN;
            }
            case SOUND -> {
                point(b, n.point("point", size));
                String channel = n.string("channel");
                if (!CHANNELS.contains(channel)) {
                    throw n.error("channel", "is '" + channel + "'; use one of " + CHANNELS);
                }
                b.color = TutorialColors.byName(channel);
                b.target = n.has("play") ? n.resourceId("play") : null;
                b.fade = n.has("fade") ? enumOf(n, "fade", n.string("fade"), TutorialAction.Fade.values())
                        : TutorialAction.Fade.NONE;
            }
            case STUDIO -> {
                b.textKey = n.langKey("title", chapter);
                JsonArray rows = n.array("rows", 1, MAX_ROWS);
                List<TutorialAction.Row> out = new ArrayList<>();
                for (int i = 0; i < rows.size(); i++) {
                    Node r = n.child("rows[" + i + "]", rows.get(i));
                    TutorialAction.RowKind kind = enumOf(r, "kind", r.string("kind"),
                            TutorialAction.RowKind.values());
                    String label = r.langKey("label", chapter);
                    String value = r.has("value") ? r.langKey("value", chapter) : null;
                    r.done();
                    out.add(new TutorialAction.Row(kind, label, value));
                }
                b.rows = out;
                b.pointer = n.has("pointer") ? n.intIn("pointer", 0, out.size() - 1) : -1;
            }
        }
        n.done();
        return new TutorialAction(b);
    }

    private static void pos(TutorialAction.Builder b, int[] p) {
        b.x = p[0];
        b.y = p[1];
        b.z = p[2];
    }

    private static void point(TutorialAction.Builder b, float[] p) {
        b.x = p[0];
        b.y = p[1];
        b.z = p[2];
    }

    private static int color(Node n, int fallback) {
        if (!n.has("color")) {
            return fallback;
        }
        String name = n.string("color");
        int rgb = TutorialColors.byName(name);
        if (rgb < 0) {
            throw n.error("color", "is '" + name + "'; use one of " + TutorialColors.NAMES);
        }
        return rgb;
    }

    private static <E extends Enum<E>> E enumOf(Node n, String field, String name, E[] values) {
        List<String> names = new ArrayList<>();
        for (E v : values) {
            String s = v.name().toLowerCase(Locale.ROOT);
            if (s.equals(name)) {
                return v;
            }
            names.add(s);
        }
        throw n.error(field, "is '" + name + "'; use one of " + names);
    }

    private static String string(Node n, String field, JsonElement e) {
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) {
            throw n.error(field, "must be a string");
        }
        return e.getAsString();
    }

    // ---- whole-chapter checks: the story the actions tell must be possible -----------------------------------------

    private static void checkStory(String file, TutorialChapter chapter) {
        Set<Long> present = new HashSet<>();
        for (TutorialChapter.Placement p : chapter.scene().blocks()) {
            present.add(key(p.x(), p.y(), p.z()));
        }
        Set<String> ids = new HashSet<>();
        Set<String> kept = new HashSet<>();
        Map<String, Integer> studioPerStep = new HashMap<>();
        for (int s = 0; s < chapter.steps().size(); s++) {
            TutorialChapter.Step step = chapter.steps().get(s);
            // Block changes happen in time order; the file may list them in any order.
            List<TutorialAction> ordered = new ArrayList<>(step.actions());
            ordered.sort((a, b) -> Integer.compare(a.at, b.at));
            studioPerStep.clear();
            for (TutorialAction a : ordered) {
                String where = file + ": steps[" + s + "].actions[" + step.actions().indexOf(a) + "] ("
                        + a.type.name().toLowerCase(Locale.ROOT) + "): ";
                long cell = key(a.blockX(), a.blockY(), a.blockZ());
                switch (a.type) {
                    case PLACE -> present.add(cell);
                    case REMOVE -> {
                        if (!present.remove(cell)) {
                            throw new TutorialFormatException(where + "field 'pos': there is no block at ["
                                    + a.blockX() + ", " + a.blockY() + ", " + a.blockZ() + "] to remove");
                        }
                    }
                    case BLOCKSTATE -> {
                        if (!present.contains(cell)) {
                            throw new TutorialFormatException(where + "field 'pos': there is no block at ["
                                    + a.blockX() + ", " + a.blockY() + ", " + a.blockZ() + "] to change");
                        }
                    }
                    case CLEAR -> {
                        if (!kept.remove(a.target)) {
                            throw new TutorialFormatException(where + "field 'target': nothing with id '" + a.target
                                    + "' and \"keep\": true is on screen at this point");
                        }
                    }
                    case STUDIO -> {
                        if (studioPerStep.merge("studio", 1, Integer::sum) > 1) {
                            throw new TutorialFormatException(where + "a step can show one studio panel");
                        }
                    }
                    default -> {
                    }
                }
                if (a.id != null) {
                    if (!ids.add(a.id)) {
                        throw new TutorialFormatException(where + "field 'id': '" + a.id
                                + "' is already used in this chapter; ids must be unique");
                    }
                    if (!a.keep) {
                        throw new TutorialFormatException(where + "field 'id': an id is only for clearing a kept"
                                + " visual later; add \"keep\": true or drop the id");
                    }
                    kept.add(a.id);
                }
            }
        }
    }

    // ---- a JSON object with a path, that knows which of its fields were read ----------------------------------------

    private static final class Node {
        private final String file;
        private final String path;
        private final JsonObject json;
        private final Set<String> read = new HashSet<>();

        private Node(String file, String path, JsonElement json) {
            this.file = file;
            this.path = path;
            if (json == null || !json.isJsonObject()) {
                throw new TutorialFormatException(file + ": " + (path.isEmpty() ? "the file" : path)
                        + " must be a JSON object");
            }
            this.json = json.getAsJsonObject();
        }

        static Node root(String file, JsonElement json) {
            return new Node(file, "", json);
        }

        Node child(String name, JsonElement element) {
            return new Node(file, path.isEmpty() ? name : path + "." + name, element);
        }

        TutorialFormatException error(String field, String problem) {
            return new TutorialFormatException(file + ": " + (path.isEmpty() ? "" : path + ": ") + "field '" + field
                    + "' " + problem);
        }

        boolean has(String field) {
            return json.has(field);
        }

        private JsonElement get(String field) {
            read.add(field);
            JsonElement e = json.get(field);
            if (e == null || e.isJsonNull()) {
                throw error(field, "is missing");
            }
            return e;
        }

        /** Fails on any field nobody asked for: a typo must not be silently ignored. */
        void done() {
            for (String field : json.keySet()) {
                if (!read.contains(field)) {
                    throw error(field, "is not a known field here (known: " + new java.util.TreeSet<>(read) + ")");
                }
            }
        }

        String string(String field) {
            return TutorialParser.string(this, field, get(field));
        }

        boolean bool(String field) {
            JsonElement e = get(field);
            if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) {
                throw error(field, "must be true or false");
            }
            return e.getAsBoolean();
        }

        JsonElement object(String field) {
            JsonElement e = get(field);
            if (!e.isJsonObject()) {
                throw error(field, "must be an object");
            }
            return e;
        }

        JsonArray array(String field, int min, int max) {
            JsonElement e = get(field);
            if (!e.isJsonArray()) {
                throw error(field, "must be an array");
            }
            JsonArray a = e.getAsJsonArray();
            if (a.size() < min || a.size() > max) {
                throw error(field, "has " + a.size() + " entries; allowed " + min + ".." + max);
            }
            return a;
        }

        private float number(String field, JsonElement e) {
            if (!e.isJsonPrimitive() || !((JsonPrimitive) e).isNumber()) {
                throw error(field, "must be a number");
            }
            float v = e.getAsFloat();
            if (Float.isNaN(v) || Float.isInfinite(v)) {
                throw error(field, "must be a finite number");
            }
            return v;
        }

        int intIn(String field, int min, int max) {
            float v = number(field, get(field));
            if (v != (int) v) {
                throw error(field, "must be a whole number, not " + v);
            }
            if (v < min || v > max) {
                throw error(field, "is " + (int) v + "; allowed " + min + ".." + max);
            }
            return (int) v;
        }

        float floatIn(String field, float min, float max) {
            float v = number(field, get(field));
            if (v < min || v > max) {
                throw error(field, "is " + v + "; allowed " + min + ".." + max);
            }
            return v;
        }

        /** {@code [x, y, z]} whole block coordinates on the stage: x and z on the floor, y from 1 to MAX_Y. */
        int[] blockPos(String field, int size) {
            JsonArray a = array(field, 3, 3);
            int[] out = new int[3];
            for (int i = 0; i < 3; i++) {
                float v = number(field, a.get(i));
                if (v != (int) v) {
                    throw error(field, "holds whole block coordinates, not " + v);
                }
                out[i] = (int) v;
            }
            if (out[0] < 0 || out[0] >= size || out[2] < 0 || out[2] >= size) {
                throw error(field, "x and z must be 0.." + (size - 1) + " (the floor is " + size + "x" + size
                        + "), got [" + out[0] + ", " + out[1] + ", " + out[2] + "]");
            }
            if (out[1] < 1 || out[1] > MAX_Y) {
                throw error(field, "y must be 1.." + MAX_Y + " (y 0 is the floor), got " + out[1]);
            }
            return out;
        }

        /** {@code [x, y, z]} a point in block units (a block's centre is +0.5), at most one block off the stage. */
        float[] point(String field, int size) {
            JsonArray a = array(field, 3, 3);
            float[] out = new float[3];
            for (int i = 0; i < 3; i++) {
                out[i] = number(field, a.get(i));
            }
            if (out[0] < -1 || out[0] > size + 1 || out[2] < -1 || out[2] > size + 1 || out[1] < 0
                    || out[1] > MAX_Y + 2) {
                throw error(field, "is off the stage: x and z must be -1.." + (size + 1) + ", y 0.." + (MAX_Y + 2));
            }
            return out;
        }

        String id(String field) {
            String s = string(field);
            if (!ID.matcher(s).matches()) {
                throw error(field, "is '" + s + "'; ids are lower case a-z, 0-9 and _, starting with a letter");
            }
            return s;
        }

        /** A namespaced id such as {@code minecraft:oak_door}; the namespace must be written out. */
        String resourceId(String field) {
            String s = string(field);
            try {
                if (s.indexOf(':') <= 0) {
                    throw new IllegalArgumentException("no namespace");
                }
                return CoreCodec.parseId(s).toString();
            } catch (IllegalArgumentException e) {
                throw error(field, "is '" + s + "'; write a full id like minecraft:oak_door");
            }
        }

        /** Blockstate properties as strings: {@code {"open": "true", "facing": "north"}} (booleans/numbers allowed). */
        Map<String, String> props(String field) {
            JsonElement e = object(field);
            Map<String, String> out = new TreeMap<>();
            for (Map.Entry<String, JsonElement> entry : e.getAsJsonObject().entrySet()) {
                JsonElement v = entry.getValue();
                if (!PROP.matcher(entry.getKey()).matches() || !v.isJsonPrimitive()
                        || !PROP.matcher(v.getAsString()).matches()) {
                    throw error(field, "property '" + entry.getKey() + "' must map to a simple value like \"true\","
                            + " \"north\" or 3");
                }
                out.put(entry.getKey(), v.getAsString());
            }
            return out;
        }

        /**
         * A lang key. A short name ({@code pick_sound}) is the chapter's own key
         * {@code tutorial.acoustic_architect.<chapter>.pick_sound}; a name with dots is a full key of this mod, for
         * reusing the Studio's real widget names.
         */
        String langKey(String field, String chapter) {
            String s = string(field);
            if (s.indexOf('.') >= 0) {
                if (!FULL_KEY.matcher(s).matches()) {
                    throw error(field, "is '" + s + "'; a full key must be one of this mod's"
                            + " (<kind>.acoustic_architect.<...>)");
                }
                return s;
            }
            if (!ID.matcher(s).matches()) {
                throw error(field, "is '" + s + "'; write a short key name (a-z, 0-9, _), not the text itself."
                        + " The text goes in en_us.json under " + KEY_PREFIX + chapter + ".<name>");
            }
            if (s.equals("title")) {
                throw error(field, "'title' is the chapter title's key; pick another name");
            }
            return KEY_PREFIX + chapter + "." + s;
        }
    }
}
