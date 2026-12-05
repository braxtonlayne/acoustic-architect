package net.acousticarchitect.client.audio;

import java.util.IdentityHashMap;
import java.util.List;
import net.acousticarchitect.core.cue.BiomeMatcher;
import net.acousticarchitect.client.ClientPredicates;
import net.acousticarchitect.core.cue.ConditionContext;
import net.acousticarchitect.core.predicate.ScoreCondition;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LightLayer;

/** {@link ConditionContext} over the client level and the local player (light is read at the player's eyes). */
final class ClientConditions implements ConditionContext, BiomeMatcher.Probe {
    /** Parsed biome filters by list instance (a Conditions keeps one immutable list), so evaluating allocates nothing. */
    private static final int MAX_CACHED_MATCHERS = 256;

    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final IdentityHashMap<List<String>, BiomeMatcher> matchers = new IdentityHashMap<>();
    private final IdentityHashMap<ResourceLocation, TagKey<Biome>> tagKeys = new IdentityHashMap<>();
    private Holder<Biome> biome;
    private long dayTime;
    private boolean raining;
    private boolean thundering;
    private int skyLight;
    private int blockLight;
    private ResourceLocation dimension;
    private double y;

    void refresh(ClientLevel level, LocalPlayer player) {
        dayTime = level.getDayTime();
        raining = level.isRaining();
        thundering = level.isThundering();
        pos.set(player.getX(), player.getEyeY(), player.getZ());
        skyLight = level.getBrightness(LightLayer.SKY, pos);
        blockLight = level.getBrightness(LightLayer.BLOCK, pos);
        dimension = level.dimension().location();
        y = player.getY();
        pos.set(player.getX(), player.getY(), player.getZ());
        biome = level.getBiome(pos);
    }

    @Override
    public boolean biomeMatches(List<String> biomesOrTags) {
        if (biome == null) {
            return false;
        }
        BiomeMatcher matcher = matchers.get(biomesOrTags);
        if (matcher == null) {
            if (matchers.size() >= MAX_CACHED_MATCHERS) {
                matchers.clear();
            }
            matcher = BiomeMatcher.compile(biomesOrTags);
            matchers.put(biomesOrTags, matcher);
        }
        return matcher.matches(this);
    }

    @Override
    public boolean isBiome(ResourceLocation id) {
        return biome.is(id);
    }

    @Override
    public boolean isTag(ResourceLocation id) {
        TagKey<Biome> tag = tagKeys.get(id); // ids come from a cached matcher, so the instance is stable
        if (tag == null) {
            if (tagKeys.size() >= MAX_CACHED_MATCHERS * 8) {
                tagKeys.clear();
            }
            tag = TagKey.create(Registries.BIOME, id);
            tagKeys.put(id, tag);
        }
        return biome.is(tag);
    }

    @Override
    public boolean scoreMatches(ScoreCondition score) {
        return ClientPredicates.get().score(score);
    }

    @Override
    public boolean advancementMatches(ResourceLocation advancement, boolean done) {
        return ClientPredicates.get().advancement(advancement, done);
    }

    @Override
    public long dayTime() {
        return dayTime;
    }

    @Override
    public boolean raining() {
        return raining;
    }

    @Override
    public boolean thundering() {
        return thundering;
    }

    @Override
    public int skyLight() {
        return skyLight;
    }

    @Override
    public int blockLight() {
        return blockLight;
    }

    @Override
    public ResourceLocation dimension() {
        return dimension;
    }

    @Override
    public double y() {
        return y;
    }
}
