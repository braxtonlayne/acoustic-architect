package net.acousticarchitect.server.trigger;

import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.server.AcousticSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Everything the trigger hooks need for one dimension: its saved data, the redstone edge detector, and the probe
 * and sink the detector calls (reused objects, so the hook allocates nothing when nothing fires).
 */
public final class LevelTriggerState implements BlockTriggerDetector.PowerProbe, TriggerSink {
    private static final Direction[] DIRECTIONS = Direction.values();

    final ServerLevel level;
    final AcousticSavedData data;
    final BlockTriggerDetector detector;
    private final BooleanEdge thunder = new BooleanEdge();
    private final BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos around = new BlockPos.MutableBlockPos();

    LevelTriggerState(ServerLevel level, AcousticSavedData data, CooldownTracker cooldowns) {
        this.level = level;
        this.data = data;
        this.detector = new BlockTriggerDetector(cooldowns);
    }

    public ServerLevel level() {
        return level;
    }

    public AcousticSavedData data() {
        return data;
    }

    public BlockTriggerDetector detector() {
        return detector;
    }

    /** Records whether the dimension is thundering now; true on a change (never on the first tick seen). */
    boolean thunderEdge(boolean thundering) {
        return thunder.update(thundering);
    }

    /**
     * Current redstone power at a bound position: the strongest signal arriving from a neighbour or, for a
     * signal source such as a lever, the block's own output. Positions in unloaded chunks read as 0.
     */
    @Override
    public int power(long pos) {
        mutable.set(pos);
        int x = mutable.getX();
        int y = mutable.getY();
        int z = mutable.getZ();
        if (level.isOutsideBuildHeight(y) || !columnsLoaded(x - 1, z - 1, x + 1, z + 1)) {
            return 0;
        }
        int power = bestNeighborSignal(mutable);
        BlockState state = level.getBlockState(mutable);
        if (state.isSignalSource()) {
            for (Direction d : DIRECTIONS) {
                power = Math.max(power, state.getSignal(level, mutable, d));
            }
        }
        return Math.min(15, power);
    }

    /**
     * Same result as {@code Level#getBestNeighborSignal}, without the {@code BlockPos} that vanilla allocates per side
     * (and per side again for conductor blocks): this runs on every block update next to a redstone binding.
     */
    private int bestNeighborSignal(BlockPos pos) {
        int best = 0;
        for (Direction d : DIRECTIONS) {
            neighbor.setWithOffset(pos, d);
            BlockState state = level.getBlockState(neighbor);
            int signal = state.getSignal(level, neighbor, d);
            if (signal < 15 && state.shouldCheckWeakPower(level, neighbor, d)) {
                signal = Math.max(signal, directSignalInto(neighbor));
            }
            if (signal >= 15) {
                return 15;
            }
            best = Math.max(best, signal);
        }
        return best;
    }

    /** Same result as {@code Level#getDirectSignalTo}: the strongest direct (strong) power into a conductor block. */
    private int directSignalInto(BlockPos pos) {
        int best = 0;
        for (Direction d : DIRECTIONS) {
            around.setWithOffset(pos, d);
            best = Math.max(best, level.getBlockState(around).getDirectSignal(level, around, d));
            if (best >= 15) {
                return 15;
            }
        }
        return best;
    }

    /** Fires a block binding: sound at the block centre (unless its group is off or its chance roll fails). */
    @Override
    public void fire(AcousticBinding binding, BindingTrigger trigger, long pos, int analogPower) {
        CueSender.fire(level, data.groups(), binding, trigger, BlockPos.getX(pos) + 0.5, BlockPos.getY(pos) + 0.5,
                BlockPos.getZ(pos) + 0.5, -1, analogPower);
    }

    /** Records the current power at a bound block (no event). */
    public void seed(long pos) {
        detector.seed(pos, power(pos));
    }

    /** Seeds every bound block of a chunk column. */
    public void seedChunk(long chunkKey) {
        data.bindings().forEachInChunk(chunkKey, b -> {
            if (b.target() instanceof net.acousticarchitect.core.binding.BindingTarget.Block block) {
                seed(block.pos());
            }
        });
    }

    /** True when every chunk column covering the block rectangle is loaded (never loads chunks, allocation-free). */
    private boolean columnsLoaded(int x0, int z0, int x1, int z1) {
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                if (!level.getChunkSource().hasChunk(cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }
}
