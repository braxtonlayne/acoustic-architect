package net.acousticarchitect.client.audio;

import net.acousticarchitect.core.cue.ConditionContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LightLayer;

/** {@link ConditionContext} over the client level and the local player (light is read at the player's eyes). */
final class ClientConditions implements ConditionContext {
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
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
