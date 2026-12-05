package net.acousticarchitect.core.predicate;

import net.minecraft.resources.ResourceLocation;

/** What a {@link PredicateEvaluator} asks the game about one player. Implementations must not allocate per call. */
public interface PredicateSource {
    /** True if {@code holder} has a score in {@code objective} and {@code min <= score <= max}. */
    boolean scoreInRange(String objective, String holder, int min, int max);

    /** True if the player has completed the advancement (false if it does not exist). */
    boolean advancementDone(ResourceLocation advancement);
}
