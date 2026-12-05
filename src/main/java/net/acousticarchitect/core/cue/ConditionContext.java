package net.acousticarchitect.core.cue;

import net.acousticarchitect.core.predicate.ScoreCondition;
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

    /**
     * True if the listening player satisfies a scoreboard condition. The client cannot read scores, so it answers
     * from the bitset the server syncs; the server evaluates directly. Called only for conditions that have one.
     */
    boolean scoreMatches(ScoreCondition score);

    /**
     * True if the player has completed ({@code done}) or not completed the advancement, as the server last synced
     * it. Called only for conditions that have an advancement.
     */
    boolean advancementMatches(ResourceLocation advancement, boolean done);
}
