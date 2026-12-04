package net.acousticarchitect.server;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.UUID;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.acousticarchitect.server.trigger.BlockTriggerDetector;
import net.acousticarchitect.server.trigger.CooldownTracker;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** The NeighborNotify miss path (a block update in a chunk without bindings) must not allocate. */
class AllocationMissPathTest {
    private static long allocated() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
                .getThreadAllocatedBytes(Thread.currentThread().getId());
    }

    @Test
    void missPathAllocatesNothing() {
        BindingIndex index = new BindingIndex();
        index.put(AcousticBinding.create(UUID.randomUUID(), "A", new BindingTarget.Block(BlockPos.asLong(5000, 64, 5000)),
                BindingTrigger.REDSTONE_RISING.bit()).withCue(Fixtures.richCue()));
        BlockTriggerDetector detector = new BlockTriggerDetector(new CooldownTracker());
        BlockTriggerDetector.PowerProbe probe = pos -> 0;
        net.acousticarchitect.server.trigger.TriggerSink sink = (b, t, p, a) -> { };
        for (int i = 0; i < 20_000; i++) {
            detector.onNeighborNotify(index, i & 255, 64, (i >> 3) & 255, BlockTriggerDetector.ALL_SIDES, probe, i, sink);
        }
        long before = allocated();
        for (int i = 0; i < 100_000; i++) {
            detector.onNeighborNotify(index, i & 255, 64, (i >> 3) & 255, BlockTriggerDetector.ALL_SIDES, probe, i, sink);
        }
        long used = allocated() - before;
        assertTrue(used < 4096, "miss path allocated " + used + " bytes over 100000 calls");
    }
}
