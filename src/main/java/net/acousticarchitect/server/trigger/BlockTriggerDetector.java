package net.acousticarchitect.server.trigger;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/**
 * Turns "a block next to this one was updated" into redstone edge triggers. For a position with a binding it reads
 * the current power, compares it with the last known power, and fires REDSTONE_RISING (0 to above 0),
 * REDSTONE_FALLING (above 0 to 0) and REDSTONE_ANALOG (any change, with the new power).
 *
 * <p>The miss path (a chunk with no bindings, the overwhelming majority of block updates) is one or three primitive
 * map lookups and allocates nothing. Last-known power is kept only for powered positions (unknown means 0).
 */
public final class BlockTriggerDetector {
    /** Reads the current redstone power (0 to 15) at a block position. */
    public interface PowerProbe {
        int power(long pos);
    }

    /** Direction offsets indexed by {@code Direction#get3DDataValue}: down, up, north, south, west, east. */
    private static final int[] DX = {0, 0, 0, 0, -1, 1};
    private static final int[] DY = {-1, 1, 0, 0, 0, 0};
    private static final int[] DZ = {0, 0, -1, 1, 0, 0};
    private static final int REDSTONE_MASK = BindingTrigger.REDSTONE_RISING.bit()
            | BindingTrigger.REDSTONE_FALLING.bit() | BindingTrigger.REDSTONE_ANALOG.bit();
    /** All six sides. */
    public static final int ALL_SIDES = 0b111111;

    private final Long2ByteOpenHashMap lastPower = new Long2ByteOpenHashMap();
    private final CooldownTracker cooldowns;

    public BlockTriggerDetector(CooldownTracker cooldowns) {
        this.cooldowns = cooldowns;
    }

    /**
     * True if a block at (x, z) or any of its horizontal neighbours' chunk columns may hold a binding. Neighbours
     * outside the column are only consulted at the column border.
     */
    public static boolean mayHaveBindings(BindingIndex index, int x, int z) {
        int cx = x >> 4;
        int cz = z >> 4;
        if (index.hasAnyInChunk(ChunkPos.asLong(cx, cz))) {
            return true;
        }
        int lx = x & 15;
        int lz = z & 15;
        if (lx == 0 && index.hasAnyInChunk(ChunkPos.asLong(cx - 1, cz))) {
            return true;
        }
        if (lx == 15 && index.hasAnyInChunk(ChunkPos.asLong(cx + 1, cz))) {
            return true;
        }
        if (lz == 0 && index.hasAnyInChunk(ChunkPos.asLong(cx, cz - 1))) {
            return true;
        }
        return lz == 15 && index.hasAnyInChunk(ChunkPos.asLong(cx, cz + 1));
    }

    /**
     * Handles a neighbour update at (x, y, z) that notified the sides in {@code sideMask} (bit i = direction with
     * 3D data value i): checks the block itself and each notified neighbour.
     */
    public void onNeighborNotify(BindingIndex index, int x, int y, int z, int sideMask, PowerProbe probe,
                                 long gameTime, TriggerSink sink) {
        if (!mayHaveBindings(index, x, z)) {
            return;
        }
        check(index, BlockPos.asLong(x, y, z), probe, gameTime, sink);
        for (int d = 0; d < 6; d++) {
            if ((sideMask & (1 << d)) != 0) {
                check(index, BlockPos.asLong(x + DX[d], y + DY[d], z + DZ[d]), probe, gameTime, sink);
            }
        }
    }

    private void check(BindingIndex index, long pos, PowerProbe probe, long gameTime, TriggerSink sink) {
        @Nullable AcousticBinding[] bindings = index.at(pos);
        if (bindings == null) {
            return;
        }
        int mask = 0;
        for (AcousticBinding b : bindings) {
            mask |= b.triggersMask();
        }
        if ((mask & REDSTONE_MASK) == 0) {
            return;
        }
        int power = probe.power(pos);
        int previous = lastPower.get(pos);
        if (power == previous) {
            return;
        }
        if (power == 0) {
            lastPower.remove(pos);
        } else {
            lastPower.put(pos, (byte) power);
        }
        boolean rising = previous == 0 && power > 0;
        boolean falling = previous > 0 && power == 0;
        for (AcousticBinding b : bindings) {
            boolean analog = b.hasTrigger(BindingTrigger.REDSTONE_ANALOG);
            boolean edge = rising && b.hasTrigger(BindingTrigger.REDSTONE_RISING)
                    || falling && b.hasTrigger(BindingTrigger.REDSTONE_FALLING);
            if (!analog && !edge) {
                continue;
            }
            if (!cooldowns.tryFire(b.id(), gameTime, b.cue().cooldownTicks())) {
                continue;
            }
            if (rising && b.hasTrigger(BindingTrigger.REDSTONE_RISING)) {
                sink.fire(b, BindingTrigger.REDSTONE_RISING, pos, -1);
            }
            if (falling && b.hasTrigger(BindingTrigger.REDSTONE_FALLING)) {
                sink.fire(b, BindingTrigger.REDSTONE_FALLING, pos, -1);
            }
            if (analog) {
                sink.fire(b, BindingTrigger.REDSTONE_ANALOG, pos, power);
            }
        }
    }

    /** Records the current power at a bound position without firing (chunk watch, new binding). */
    public void seed(long pos, int power) {
        if (power <= 0) {
            lastPower.remove(pos);
        } else {
            lastPower.put(pos, (byte) power);
        }
    }

    /** Last recorded power at the position (0 if unknown). */
    public int lastKnownPower(long pos) {
        return lastPower.get(pos);
    }

    public void forget(long pos) {
        lastPower.remove(pos);
    }

    /** Forgets the powered positions of one chunk column (the chunk unloaded). */
    public void forgetChunk(BindingIndex index, long chunkKey) {
        if (lastPower.isEmpty()) {
            return;
        }
        index.forEachInChunk(chunkKey, b -> {
            if (b.target() instanceof net.acousticarchitect.core.binding.BindingTarget.Block block) {
                lastPower.remove(block.pos());
            }
        });
    }

    public boolean isTrackingNothing() {
        return lastPower.isEmpty();
    }
}
