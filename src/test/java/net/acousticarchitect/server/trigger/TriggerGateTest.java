package net.acousticarchitect.server.trigger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.group.GroupState;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

/** The server's group and chance gate on fired bindings: deterministic, one roll per fire, allocation-free. */
class TriggerGateTest {
    private static AcousticBinding binding(float chance, String group) {
        AcousticBinding b = AcousticBinding.create(Fixtures.OWNER, "A", new BindingTarget.Block(0L),
                BindingTrigger.REDSTONE_RISING.bit() | BindingTrigger.REDSTONE_ANALOG.bit());
        return b.withCue(b.cue().withChance(chance)).withGroup(group);
    }

    private static int passes(AcousticBinding b, GroupState groups, RandomSource random, int fires) {
        int n = 0;
        for (int i = 0; i < fires; i++) {
            if (TriggerGate.allows(b, BindingTrigger.REDSTONE_RISING, -1, groups, random)) {
                n++;
            }
        }
        return n;
    }

    @Test
    void zeroNeverFiresAndOneAlwaysFires() {
        GroupState groups = new GroupState();
        RandomSource random = RandomSource.create(1L);
        assertEquals(0, passes(binding(0f, ""), groups, random, 1000));
        assertEquals(1000, passes(binding(1f, ""), groups, random, 1000));
    }

    @Test
    void chanceOneDrawsNoNumber() {
        RandomSource a = RandomSource.create(42L);
        RandomSource b = RandomSource.create(42L);
        passes(binding(1f, ""), new GroupState(), a, 50);
        assertEquals(b.nextLong(), a.nextLong(), "a cue with chance 1 must not advance the random source");
    }

    @Test
    void sameSeedSameOutcomesAndAboutTheRightRate() {
        AcousticBinding half = binding(0.5f, "");
        RandomSource a = RandomSource.create(7L);
        RandomSource b = RandomSource.create(7L);
        StringBuilder sa = new StringBuilder();
        StringBuilder sb = new StringBuilder();
        int hits = 0;
        for (int i = 0; i < 2000; i++) {
            boolean pa = TriggerGate.allows(half, BindingTrigger.REDSTONE_RISING, -1, new GroupState(), a);
            boolean pb = TriggerGate.allows(half, BindingTrigger.REDSTONE_RISING, -1, new GroupState(), b);
            sa.append(pa ? '1' : '0');
            sb.append(pb ? '1' : '0');
            hits += pa ? 1 : 0;
        }
        assertEquals(sa.toString(), sb.toString(), "rolls are deterministic for a seed");
        assertTrue(hits > 850 && hits < 1150, "chance 0.5 passed " + hits + " of 2000");
        int quarter = passes(binding(0.25f, ""), new GroupState(), RandomSource.create(3L), 4000);
        assertTrue(quarter > 850 && quarter < 1150, "chance 0.25 passed " + quarter + " of 4000");
    }

    @Test
    void disabledGroupNeverFiresAndDoesNotRoll() {
        GroupState groups = new GroupState();
        groups.setEnabled("boss", false);
        RandomSource a = RandomSource.create(9L);
        RandomSource b = RandomSource.create(9L);
        assertEquals(0, passes(binding(1f, "boss"), groups, a, 100));
        assertEquals(0, passes(binding(0.5f, "boss"), groups, a, 100));
        assertEquals(b.nextLong(), a.nextLong(), "a disabled group must not roll");
        assertEquals(100, passes(binding(1f, "other"), groups, a, 100), "other groups still fire");
        assertEquals(100, passes(binding(1f, ""), groups, a, 100), "no group still fires");
        groups.setEnabled("boss", true);
        assertEquals(100, passes(binding(1f, "boss"), groups, a, 100), "switched back on");
    }

    @Test
    void analogStopAlwaysGetsThrough() {
        GroupState groups = new GroupState();
        groups.setEnabled("g", false);
        AcousticBinding never = binding(0f, "g");
        RandomSource random = RandomSource.create(1L);
        assertTrue(TriggerGate.allows(never, BindingTrigger.REDSTONE_ANALOG, 0, groups, random));
        assertFalse(TriggerGate.allows(never, BindingTrigger.REDSTONE_ANALOG, 7, groups, random));
        assertFalse(TriggerGate.allows(binding(0f, ""), BindingTrigger.REDSTONE_ANALOG, 7, new GroupState(), random));
    }

    @Test
    void gateAllocatesNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        GroupState groups = new GroupState();
        groups.setEnabled("off", false);
        AcousticBinding[] all = {binding(0.5f, ""), binding(1f, "off"), binding(0.3f, "on"), binding(1f, "")};
        RandomSource random = RandomSource.create(5L);
        int sink = 0;
        for (int i = 0; i < 200_000; i++) {
            sink += TriggerGate.allows(all[i & 3], BindingTrigger.REDSTONE_RISING, -1, groups, random) ? 1 : 0;
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 1_000_000; i++) {
            sink += TriggerGate.allows(all[i & 3], BindingTrigger.REDSTONE_RISING, -1, groups, random) ? 1 : 0;
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        System.out.println("TRIGGER-PERF gate: 1000000 checks allocated " + allocated + " bytes (" + sink + ")");
        assertTrue(allocated < 1024, "gate allocated " + allocated + " bytes over 1000000 checks");
    }
}
