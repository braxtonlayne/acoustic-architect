package net.acousticarchitect.core.cue;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

/**
 * A {@link Conditions#biomes()} list parsed once into resource locations, so evaluating it every tick allocates
 * nothing. Entries are biome ids ({@code minecraft:plains}) or tags ({@code #minecraft:is_forest}); unparseable ones
 * are skipped. The player's actual biome is reached through a {@link Probe}.
 */
public final class BiomeMatcher {
    /** The biome being tested (the client wraps a {@code Holder<Biome>}; tests use a fake). */
    public interface Probe {
        boolean isBiome(ResourceLocation id);

        /** True if the biome is in the biome tag {@code id}. Implementations should cache the tag key per instance. */
        boolean isTag(ResourceLocation id);
    }

    private final List<ResourceLocation> biomes;
    private final List<ResourceLocation> tags;

    private BiomeMatcher(List<ResourceLocation> biomes, List<ResourceLocation> tags) {
        this.biomes = biomes;
        this.tags = tags;
    }

    /** Parses {@code entries}; call once per list and keep the result. */
    public static BiomeMatcher compile(List<String> entries) {
        List<ResourceLocation> biomes = new ArrayList<>();
        List<ResourceLocation> tags = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            String s = entries.get(i);
            boolean tag = s.startsWith("#");
            ResourceLocation id = parse(tag ? s.substring(1) : s);
            if (id == null) {
                continue;
            }
            if (tag) {
                tags.add(id);
            } else {
                biomes.add(id);
            }
        }
        return new BiomeMatcher(biomes, tags);
    }

    /** The canonical form of one entry (trimmed, lower-case id, optional leading {@code #}), or null if invalid. */
    @Nullable
    public static String normalize(String entry) {
        String s = entry.trim();
        boolean tag = s.startsWith("#");
        ResourceLocation id = parse(tag ? s.substring(1) : s);
        return id == null ? null : tag ? "#" + id : id.toString();
    }

    @Nullable
    private static ResourceLocation parse(String s) {
        return s.isEmpty() || s.length() > 256 ? null : ResourceLocation.tryParse(s);
    }

    /** True if the probe's biome is one of the listed biomes or in one of the listed tags. Allocation-free. */
    public boolean matches(Probe probe) {
        for (int i = 0; i < biomes.size(); i++) {
            if (probe.isBiome(biomes.get(i))) {
                return true;
            }
        }
        for (int i = 0; i < tags.size(); i++) {
            if (probe.isTag(tags.get(i))) {
                return true;
            }
        }
        return false;
    }
}
