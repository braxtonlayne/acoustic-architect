package net.acousticarchitect.server.trigger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class BlockTriggerDetectorTest {
    private static final BlockPos POS = new BlockPos(100, 64, 100);
    private static final long KEY = POS.asLong();

    private record Fired(BindingTrigger trigger, long pos, int analog) {
    }

    private final List<Fired> fired = new ArrayList<>();
    private final TriggerSink sink = (b, t, pos, analog) -> fired.add(new Fired(t, pos, analog));
    private final Long2IntOpenHashMap power = new Long2IntOpenHashMap();
    private final BlockTriggerDetector.PowerProbe probe = power::get;
    private final CooldownTracker cooldowns = new CooldownTracker();
    private final BlockTriggerDetector detector = new BlockTriggerDetector(cooldowns);
    private final BindingIndex index = new BindingIndex();

    private static SoundCueProfile cueWithCooldown(int cooldown) {
        SoundCueProfile c = Fixtures.richCue();
        return new SoundCueProfile(c.cueName(), c.clips(), c.mode(), c.volume(), c.basePitch(), c.pitchVariance(),
                c.volumeVariance(), cooldown, c.minGapTicks(), c.maxGapTicks(), c.analogMapping());
    }

    private AcousticBinding bind(int mask, int cooldown) {
        AcousticBinding b = AcousticBinding.create(Fixtures.OWNER, "Alex", new BindingTarget.Block(KEY), mask)
                .withCue(cueWithCooldown(cooldown));
        index.put(b);
        return b;
    }

    private void update(long gameTime, int newPower) {
        power.put(KEY, newPower);
        detector.onNeighborNotify(index, POS.getX(), POS.getY(), POS.getZ(), 0, probe, gameTime, sink);
    }

    @Test
    void risingFallingAndAnalogSequence() {
        bind(BindingTrigger.REDSTONE_RISING.bit() | BindingTrigger.REDSTONE_FALLING.bit()
                | BindingTrigger.REDSTONE_ANALOG.bit(), 0);
        update(1, 0);
        assertTrue(fired.isEmpty(), "no change, no trigger");
        update(2, 15);
        assertEquals(List.of(new Fired(BindingTrigger.REDSTONE_RISING, KEY, -1),
                new Fired(BindingTrigger.REDSTONE_ANALOG, KEY, 15)), fired);
        fired.clear();
        update(3, 7);
        assertEquals(List.of(new Fired(BindingTrigger.REDSTONE_ANALOG, KEY, 7)), fired);
        fired.clear();
        update(4, 7);
        assertTrue(fired.isEmpty());
        update(5, 0);
        assertEquals(List.of(new Fired(BindingTrigger.REDSTONE_FALLING, KEY, -1),
                new Fired(BindingTrigger.REDSTONE_ANALOG, KEY, 0)), fired);
        assertTrue(detector.isTrackingNothing());
    }

    @Test
    void onlyRequestedEdgesFire() {
        bind(BindingTrigger.REDSTONE_FALLING.bit(), 0);
        update(1, 9);
        assertTrue(fired.isEmpty());
        update(2, 0);
        assertEquals(1, fired.size());
        assertEquals(BindingTrigger.REDSTONE_FALLING, fired.get(0).trigger());
    }

    @Test
    void eachEdgeCoolsDownOnItsOwnAndPowerIsStillTracked() {
        bind(BindingTrigger.REDSTONE_RISING.bit() | BindingTrigger.REDSTONE_FALLING.bit(), 100);
        update(1, 15);
        assertEquals(1, fired.size());
        update(2, 0);
        assertEquals(2, fired.size(), "the falling edge has its own cooldown, so a rising edge does not hold it back");
        assertEquals(BindingTrigger.REDSTONE_FALLING, fired.get(1).trigger());
        assertEquals(0, detector.lastKnownPower(KEY));
        update(50, 15);
        assertEquals(2, fired.size(), "rising edge still cooling down");
        assertEquals(15, detector.lastKnownPower(KEY), "power is tracked even while suppressed");
        update(60, 0);
        assertEquals(2, fired.size(), "falling edge still cooling down");
        update(101, 15);
        assertEquals(3, fired.size(), "rising cooldown of 100 ticks is over at tick 101");
        assertEquals(BindingTrigger.REDSTONE_RISING, fired.get(2).trigger());
        update(102, 0);
        assertEquals(4, fired.size(), "falling cooldown is over at tick 102");
    }

    @Test
    void firstEdgeAfterSeedIsCorrect() {
        bind(BindingTrigger.REDSTONE_RISING.bit() | BindingTrigger.REDSTONE_FALLING.bit(), 0);
        detector.seed(KEY, 12);
        update(1, 12);
        assertTrue(fired.isEmpty(), "already powered when seeded: no rising edge");
        update(2, 0);
        assertEquals(BindingTrigger.REDSTONE_FALLING, fired.get(0).trigger());
    }

    @Test
    void neighbourSideMaskChecksTheNeighbourBlock() {
        bind(BindingTrigger.REDSTONE_RISING.bit(), 0);
        power.put(KEY, 5);
        // The update happened one block west of the bound block and notified its east side (direction 5).
        detector.onNeighborNotify(index, POS.getX() - 1, POS.getY(), POS.getZ(), 1 << 5, probe, 1, sink);
        assertEquals(1, fired.size());
    }

    @Test
    void bindingWithoutRedstoneTriggersIsIgnored() {
        bind(BindingTrigger.BLOCK_OPEN.bit(), 0);
        update(1, 15);
        assertTrue(fired.isEmpty());
        assertTrue(detector.isTrackingNothing());
    }

    @Test
    void chunkWithoutBindingsMisses() {
        bind(BindingTrigger.REDSTONE_RISING.bit(), 0);
        assertTrue(BlockTriggerDetector.mayHaveBindings(index, 100, 100));
        assertFalse(BlockTriggerDetector.mayHaveBindings(index, 1000, 1000));
        // 96..111 is the bound chunk column (6); x=95 is its western neighbour border block? 95 is chunk 5 local 15.
        assertTrue(BlockTriggerDetector.mayHaveBindings(index, 95, 100));
        assertFalse(BlockTriggerDetector.mayHaveBindings(index, 80, 100));
    }

    @Test
    void forgetChunkDropsTrackedPower() {
        bind(BindingTrigger.REDSTONE_RISING.bit(), 0);
        update(1, 8);
        assertFalse(detector.isTrackingNothing());
        detector.forgetChunk(index, net.minecraft.world.level.ChunkPos.asLong(POS.getX() >> 4, POS.getZ() >> 4));
        assertTrue(detector.isTrackingNothing());
    }
}
