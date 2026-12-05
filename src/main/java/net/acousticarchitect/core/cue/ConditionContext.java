package net.acousticarchitect.core.cue;

import net.minecraft.resources.ResourceLocation;

/** The world state a {@link Conditions} check is evaluated against. Implementations must not allocate per call. */
public interface ConditionContext {
    /** Time within the day, 0..23999. */
    long dayTime();

    boolean raining();

    boolean thundering();

    int skyLight();

    int blockLight();

    ResourceLocation dimension();

    double y();

    /**
     * True if the player's current biome is one of {@code biomesOrTags} (ids like {@code minecraft:plains} or tags
     * like {@code #minecraft:is_forest}). Called only with a non-empty list. Must not allocate per call: cache the
     * parsed form per list instance (see {@link BiomeMatcher}).
     */
    boolean biomeMatches(java.util.List<String> biomesOrTags);
}
