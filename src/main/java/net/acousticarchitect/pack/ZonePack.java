package net.acousticarchitect.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.AcousticZone;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;

/**
 * A portable set of zones and block/entity-rule bindings plus the custom audio they use, shared by {@code /acoustic
 * export|import} (a zip) and datapack files ({@code data/<ns>/acoustic_zones/<name>.json}).
 *
 * <p>JSON form (version 1): {@code {"version":1,"origin":[x,y,z],"dimension":"minecraft:overworld","zones":[snbt...],
 * "bindings":[snbt...],"audio":[sha256...]}}. Each zone and binding is the SNBT text of its {@code save()} tag, which
 * keeps every field and tag type exactly (JSON would lose int/long/float). Positions inside zones and bindings are
 * relative to {@code origin}; placing a pack at a block adds that block. {@code dimension} is only read for
 * datapacks. {@code zones} and {@code bindings} in memory are the relative forms.
 */
public record ZonePack(int version, BlockPos origin, @Nullable ResourceLocation dimension, List<AcousticZone> zones,
                       List<AcousticBinding> bindings, List<String> audio) {
    public static final int VERSION = 1;
    public static final int MAX_ENTRIES = 2048;
    public static final int MAX_AUDIO = 256;
    /** Longest SNBT text accepted for one zone or binding. */
    public static final int MAX_SNBT_CHARS = 262_144;

    public ZonePack {
        zones = List.copyOf(zones);
        bindings = List.copyOf(bindings);
        audio = List.copyOf(audio);
    }

    /** Creates id supply for placed copies. */
    public interface IdSource {
        UUID zone(int index);

        UUID binding(int index);
    }

    /** Fresh random ids, so importing the same pack twice never collides. */
    public static final IdSource RANDOM_IDS = new IdSource() {
        @Override
        public UUID zone(int index) {
            return UUID.randomUUID();
        }

        @Override
        public UUID binding(int index) {
            return UUID.randomUUID();
        }
    };

    /** Ids derived from a datapack file key such as {@code "mypack:cave/music"}: stable across reloads. */
    public static IdSource deterministicIds(String key) {
        return new IdSource() {
            @Override
            public UUID zone(int index) {
                return UUID.nameUUIDFromBytes((key + "#" + index).getBytes(StandardCharsets.UTF_8));
            }

            @Override
            public UUID binding(int index) {
                return UUID.nameUUIDFromBytes((key + "#b" + index).getBytes(StandardCharsets.UTF_8));
            }
        };
    }

    /** The zones and bindings of a placed pack. */
    public record Placed(List<AcousticZone> zones, List<AcousticBinding> bindings) {
    }

    /**
     * Builds a pack from world contents: positions are made relative to {@code origin}, bindings to one specific
     * entity are dropped, and the audio list is every custom clip hash the contents reference.
     */
    public static ZonePack fromWorld(BlockPos origin, List<AcousticZone> zones, List<AcousticBinding> bindings) {
        List<AcousticZone> relZones = new ArrayList<>(zones.size());
        for (AcousticZone zone : zones) {
            relZones.add(PackTransform.shift(zone, -origin.getX(), -origin.getY(), -origin.getZ()));
        }
        List<AcousticBinding> relBindings = new ArrayList<>(bindings.size());
        for (AcousticBinding binding : bindings) {
            if (PackTransform.isPortable(binding)) {
                relBindings.add(PackTransform.shift(binding, -origin.getX(), -origin.getY(), -origin.getZ()));
            }
        }
        TreeSet<String> hashes = new TreeSet<>();
        for (AcousticZone zone : relZones) {
            collect(zone.cue(), hashes, null);
        }
        for (AcousticBinding binding : relBindings) {
            collect(binding.cue(), hashes, null);
        }
        return new ZonePack(VERSION, origin.immutable(), null, relZones, relBindings, new ArrayList<>(hashes));
    }

    private static void collect(SoundCueProfile cue, java.util.Set<String> hashes, @Nullable Map<String, String> names) {
        for (CueClip clip : cue.clips()) {
            if (clip.source() instanceof AudioSourceRef.Custom custom) {
                hashes.add(custom.sha256());
                if (names != null) {
                    names.putIfAbsent(custom.sha256(), custom.displayName());
                }
            }
        }
    }

    /** Display names of the custom clips by hash, for the library entries of imported audio. */
    public Map<String, String> audioNames() {
        Map<String, String> names = new TreeMap<>();
        java.util.Set<String> unused = new TreeSet<>();
        for (AcousticZone zone : zones) {
            collect(zone.cue(), unused, names);
        }
        for (AcousticBinding binding : bindings) {
            collect(binding.cue(), unused, names);
        }
        return names;
    }

    /**
     * The zones and bindings moved so the pack's origin lands on {@code dest}, with ids from {@code ids} and the
     * given owner. The original pack is untouched.
     */
    public Placed place(BlockPos dest, IdSource ids, UUID owner, String ownerName) {
        int dx = dest.getX();
        int dy = dest.getY();
        int dz = dest.getZ();
        List<AcousticZone> placedZones = new ArrayList<>(zones.size());
        for (int i = 0; i < zones.size(); i++) {
            placedZones.add(PackTransform.reidentify(PackTransform.shift(zones.get(i), dx, dy, dz), ids.zone(i), owner,
                    ownerName));
        }
        List<AcousticBinding> placedBindings = new ArrayList<>(bindings.size());
        for (int i = 0; i < bindings.size(); i++) {
            placedBindings.add(PackTransform.reidentify(PackTransform.shift(bindings.get(i), dx, dy, dz),
                    ids.binding(i), owner, ownerName));
        }
        return new Placed(placedZones, placedBindings);
    }

    // ---- JSON ----

    public JsonObject toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("version", version);
        JsonArray o = new JsonArray();
        o.add(origin.getX());
        o.add(origin.getY());
        o.add(origin.getZ());
        root.add("origin", o);
        if (dimension != null) {
            root.addProperty("dimension", dimension.toString());
        }
        JsonArray z = new JsonArray();
        for (AcousticZone zone : zones) {
            z.add(new JsonPrimitive(zone.save().toString()));
        }
        root.add("zones", z);
        JsonArray b = new JsonArray();
        for (AcousticBinding binding : bindings) {
            b.add(new JsonPrimitive(binding.save().toString()));
        }
        root.add("bindings", b);
        JsonArray a = new JsonArray();
        for (String sha : audio) {
            a.add(sha);
        }
        root.add("audio", a);
        return root;
    }

    public static ZonePack fromJson(String text) throws PackException {
        JsonElement parsed;
        try {
            parsed = JsonParser.parseString(text);
        } catch (JsonParseException e) {
            throw new PackException("pack.json is not valid JSON", e);
        }
        return fromJson(parsed);
    }

    public static ZonePack fromJson(JsonElement element) throws PackException {
        if (!element.isJsonObject()) {
            throw new PackException("pack.json must be a JSON object");
        }
        JsonObject root = element.getAsJsonObject();
        try {
            int version = root.has("version") ? root.get("version").getAsInt() : 0;
            if (version != VERSION) {
                throw new PackException("Unsupported pack version " + version + " (expected " + VERSION + ")");
            }
            BlockPos origin = BlockPos.ZERO;
            if (root.has("origin")) {
                JsonArray o = root.getAsJsonArray("origin");
                if (o.size() != 3) {
                    throw new PackException("origin needs three numbers");
                }
                origin = new BlockPos(o.get(0).getAsInt(), o.get(1).getAsInt(), o.get(2).getAsInt());
            }
            ResourceLocation dimension = null;
            if (root.has("dimension")) {
                dimension = ResourceLocation.tryParse(root.get("dimension").getAsString());
                if (dimension == null) {
                    throw new PackException("dimension is not a valid id");
                }
            }
            List<AcousticZone> zones = new ArrayList<>();
            for (String snbt : strings(root, "zones", MAX_ENTRIES)) {
                zones.add(AcousticZone.load(compound(snbt)));
            }
            List<AcousticBinding> bindings = new ArrayList<>();
            for (String snbt : strings(root, "bindings", MAX_ENTRIES)) {
                AcousticBinding binding = AcousticBinding.load(compound(snbt));
                if (PackTransform.isPortable(binding)) {
                    bindings.add(binding);
                }
            }
            List<String> audio = new ArrayList<>();
            for (String sha : strings(root, "audio", MAX_AUDIO)) {
                if (!net.acousticarchitect.core.CoreCodec.isLowerHex64(sha)) {
                    throw new PackException("audio entry is not a sha256: " + abbreviate(sha));
                }
                audio.add(sha);
            }
            return new ZonePack(version, origin, dimension, zones, bindings, audio);
        } catch (PackException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new PackException("pack.json is malformed: " + e.getMessage(), e);
        }
    }

    private static List<String> strings(JsonObject root, String key, int max) throws PackException {
        List<String> out = new ArrayList<>();
        if (!root.has(key)) {
            return out;
        }
        JsonArray array = root.getAsJsonArray(key);
        if (array.size() > max) {
            throw new PackException("Too many " + key + " (" + array.size() + ", most " + max + ")");
        }
        for (JsonElement e : array) {
            String s = e.getAsString();
            if (s.length() > MAX_SNBT_CHARS) {
                throw new PackException("An entry of " + key + " is too long");
            }
            out.add(s);
        }
        return out;
    }

    private static CompoundTag compound(String snbt) throws PackException {
        try {
            return TagParser.parseTag(snbt);
        } catch (CommandSyntaxException e) {
            throw new PackException("Bad SNBT in pack.json: " + e.getMessage(), e);
        }
    }

    private static String abbreviate(String s) {
        return s.length() <= 16 ? s : s.substring(0, 16) + "...";
    }
}
