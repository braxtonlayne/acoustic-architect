package net.acousticarchitect.server;

import net.acousticarchitect.core.spatial.BlockProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * {@link BlockProbe} over a {@link ServerLevel} for flood-room creation. Passable means no collision shape, or an
 * open door, trapdoor or fence gate; solid blocks and closed doors, trapdoors and gates are walls. Chunks that are
 * not loaded are walls: the fill never loads or generates chunks.
 */
final class LevelBlockProbe implements BlockProbe {
    private final ServerLevel level;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private int cachedChunkX = Integer.MIN_VALUE;
    private int cachedChunkZ = Integer.MIN_VALUE;
    private LevelChunk cachedChunk;

    LevelBlockProbe(ServerLevel level) {
        this.level = level;
    }

    @Override
    public boolean isPassable(int x, int y, int z) {
        if (level.isOutsideBuildHeight(y)) {
            return false;
        }
        int cx = x >> 4;
        int cz = z >> 4;
        if (cx != cachedChunkX || cz != cachedChunkZ) {
            cachedChunk = level.getChunkSource().getChunkNow(cx, cz);
            cachedChunkX = cx;
            cachedChunkZ = cz;
        }
        if (cachedChunk == null) {
            return false;
        }
        pos.set(x, y, z);
        BlockState state = cachedChunk.getBlockState(pos);
        if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock
                || state.getBlock() instanceof FenceGateBlock) {
            return state.getValue(BlockStateProperties.OPEN);
        }
        return state.getCollisionShape(cachedChunk, pos).isEmpty();
    }

    @Override
    public boolean inWorld(int y) {
        return !level.isOutsideBuildHeight(y);
    }
}
