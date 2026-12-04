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
}
