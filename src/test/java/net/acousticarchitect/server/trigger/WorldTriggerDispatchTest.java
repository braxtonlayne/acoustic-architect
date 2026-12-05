package net.acousticarchitect.server.trigger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

/** Which world event bindings fire for an event: area, advancement filter, cooldown, group and chance. */
class WorldTriggerDispatchTest {
    private static final ResourceLocation DIAMONDS = CoreCodec.parseId("minecraft:story/mine_diamond");
    private static final ResourceLocation IRON = CoreCodec.parseId("minecraft:story/smelt_iron");
    private static final ResourceLocation RECIPE = CoreCodec.parseId("minecraft:recipes/misc/stick");

    private static AcousticBinding world(BindingTarget.World target, int mask) {
        return AcousticBinding.create(Fixtures.OWNER, "A", target, mask).sanitized();
    }

    private static SoundCueProfile cooldown(SoundCueProfile c, int ticks) {
        return new SoundCueProfile(c.cueName(), c.clips(), c.mode(), c.volume(), c.basePitch(), c.pitchVariance(),
                c.volumeVariance(), ticks, c.minGapTicks(), c.maxGapTicks(), c.analogMapping(), c.scatterRadius(),
                c.tempo(), c.chance());
    }

    private static BindingTarget.World area(int x, int y, int z, int radius) {
        return new BindingTarget.World(BlockPos.asLong(x, y, z), radius);
    }

    private static final class Collector implements WorldTriggerDispatch.WorldSink {
        final List<UUID> fired = new ArrayList<>();
        int count;

        @Override
        public void fire(AcousticBinding binding, BindingTrigger trigger) {
            count++;
            if (fired.size() < 100) {
                fired.add(binding.id());
            }
        }
    }

    @Test
    void dimensionEventsMatchEveryArea() {
        AcousticBinding anywhere = world(BindingTarget.World.dimensionWide(), BindingTrigger.THUNDER_START.bit());
        AcousticBinding village = world(area(100, 64, 100, 32), BindingTrigger.THUNDER_START.bit());
        AcousticBinding other = world(BindingTarget.World.dimensionWide(), BindingTrigger.THUNDER_END.bit());
        for (AcousticBinding b : List.of(anywhere, village)) {
            assertTrue(WorldTriggerDispatch.matches(b, BindingTrigger.THUNDER_START, false, 0, 0, 0, null, false));
        }
        assertFalse(WorldTriggerDispatch.matches(other, BindingTrigger.THUNDER_START, false, 0, 0, 0, null, false));
        assertTrue(WorldTriggerDispatch.matches(other, BindingTrigger.THUNDER_END, false, 0, 0, 0, null, false));
    }

    @Test
    void positionedEventsNeedTheArea() {
        int deaths = BindingTrigger.PLAYER_DEATH.bit();
        AcousticBinding arena = world(area(0, 64, 0, 10), deaths);
        AcousticBinding anywhere = world(BindingTarget.World.dimensionWide(), deaths);
        assertTrue(WorldTriggerDispatch.matches(arena, BindingTrigger.PLAYER_DEATH, true, 5.5, 64.5, 0.5, null, false));
        assertFalse(WorldTriggerDispatch.matches(arena, BindingTrigger.PLAYER_DEATH, true, 20.5, 64.5, 0.5, null, false));
        assertTrue(WorldTriggerDispatch.matches(anywhere, BindingTrigger.PLAYER_DEATH, true, 9000, -40, 9000, null,
                false));
        assertFalse(WorldTriggerDispatch.matches(arena, BindingTrigger.PLAYER_RESPAWN, true, 0.5, 64.5, 0.5, null,
                false), "a trigger the binding does not have");
        AcousticBinding block = AcousticBinding.create(Fixtures.OWNER, "A", new BindingTarget.Block(0L),
                BindingTrigger.BLOCK_INTERACT.bit());
        assertFalse(WorldTriggerDispatch.matches(block, BindingTrigger.PLAYER_DEATH, true, 0, 0, 0, null, false));
    }

    @Test
    void advancementFilter() {
        int adv = BindingTrigger.ADVANCEMENT_EARNED.bit();
        AcousticBinding any = world(BindingTarget.World.dimensionWide(), adv);
        AcousticBinding diamonds = world(new BindingTarget.World(0L, 0, DIAMONDS), adv);
        BindingTrigger t = BindingTrigger.ADVANCEMENT_EARNED;
        assertTrue(WorldTriggerDispatch.matches(any, t, true, 0, 0, 0, IRON, true));
        assertFalse(WorldTriggerDispatch.matches(any, t, true, 0, 0, 0, RECIPE, false),
                "an unfiltered binding ignores recipe unlocks and other hidden advancements");
        assertTrue(WorldTriggerDispatch.matches(diamonds, t, true, 0, 0, 0, DIAMONDS, true));
        assertFalse(WorldTriggerDispatch.matches(diamonds, t, true, 0, 0, 0, IRON, true));
        AcousticBinding stick = world(new BindingTarget.World(0L, 0, RECIPE), adv);
        assertTrue(WorldTriggerDispatch.matches(stick, t, true, 0, 0, 0, RECIPE, false),
                "a binding filtered on a hidden advancement still hears it");
        assertFalse(WorldTriggerDispatch.matches(any, t, true, 0, 0, 0, null, true));
    }

    @Test
    void fireHonoursCooldownGroupAndChance() {
        int thunder = BindingTrigger.THUNDER_START.bit();
        AcousticBinding plain = world(BindingTarget.World.dimensionWide(), thunder);
        AcousticBinding cooled = plain.withCue(cooldown(plain.cue(), 100));
        AcousticBinding grouped = world(BindingTarget.World.dimensionWide(), thunder).withGroup("storm");
        AcousticBinding never = plain.withCue(plain.cue().withChance(0f));
        BindingIndex index = new BindingIndex();
        AcousticBinding[] all = {world(BindingTarget.World.dimensionWide(), thunder), cooled, grouped,
                world(BindingTarget.World.dimensionWide(), thunder).withCue(never.cue())};
        for (AcousticBinding b : all) {
            index.put(b);
        }
        assertTrue(index.hasWorldBindings());
        GroupState groups = new GroupState();
        CooldownTracker cooldowns = new CooldownTracker();
        RandomSource random = RandomSource.create(1L);
        Collector sink = new Collector();
        int fired = WorldTriggerDispatch.fire(index.worldBindings(), BindingTrigger.THUNDER_START, false, 0, 0, 0,
                null, false, groups, 1000L, cooldowns, random, sink);
        assertEquals(3, fired, "all but the chance-0 binding");
        assertFalse(sink.fired.contains(all[3].id()));
        sink.fired.clear();
        groups.setEnabled("storm", false);
        fired = WorldTriggerDispatch.fire(index.worldBindings(), BindingTrigger.THUNDER_START, false, 0, 0, 0, null,
                false, groups, 1050L, cooldowns, random, sink);
        assertEquals(List.of(all[0].id()), sink.fired, "cooled down and group off are skipped");
        assertEquals(1, fired);
        fired = WorldTriggerDispatch.fire(index.worldBindings(), BindingTrigger.THUNDER_END, false, 0, 0, 0, null,
                false, groups, 1060L, cooldowns, random, sink);
        assertEquals(0, fired, "nothing has THUNDER_END");
    }

    @Test
    void sameSeedSameOutcome() {
        AcousticBinding base = world(BindingTarget.World.dimensionWide(), BindingTrigger.NIGHT_SKIPPED.bit());
        ObjectArrayList<AcousticBinding> list = new ObjectArrayList<>();
        for (int i = 0; i < 8; i++) {
            AcousticBinding b = world(BindingTarget.World.dimensionWide(), BindingTrigger.NIGHT_SKIPPED.bit());
            list.add(b.withCue(base.cue().withChance(0.5f)));
        }
        String a = outcomes(list, 11L);
        String b = outcomes(list, 11L);
        assertEquals(a, b);
        assertTrue(a.contains("1") && a.contains("0"), a);
    }

    private static String outcomes(ObjectArrayList<AcousticBinding> list, long seed) {
        RandomSource random = RandomSource.create(seed);
        StringBuilder out = new StringBuilder();
        for (int night = 0; night < 20; night++) {
            Collector sink = new Collector();
            WorldTriggerDispatch.fire(list, BindingTrigger.NIGHT_SKIPPED, false, 0, 0, 0, null, false,
                    new GroupState(), night * 24000L, new CooldownTracker(), random, sink);
            for (AcousticBinding b : list) {
                out.append(sink.fired.contains(b.id()) ? '1' : '0');
            }
        }
        return out.toString();
    }

    /** Mandate: a player death in a dimension with 20 world bindings, none or some matching, allocates nothing. */
    @Test
    void dispatchAllocatesNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        ObjectArrayList<AcousticBinding> list = new ObjectArrayList<>();
        for (int i = 0; i < 20; i++) {
            int mask = i % 3 == 0 ? BindingTrigger.PLAYER_DEATH.bit() : BindingTrigger.ADVANCEMENT_EARNED.bit();
            AcousticBinding b = world(area(i * 40, 64, 0, 16), mask);
            list.add(b.withCue(cooldown(b.cue().withChance(0.5f), i % 2 == 0 ? 0 : 20)).withGroup(i % 4 == 0 ? "g" : ""));
        }
        GroupState groups = new GroupState();
        groups.setEnabled("off", false);
        CooldownTracker cooldowns = new CooldownTracker();
        RandomSource random = RandomSource.create(2L);
        Collector sink = new Collector();
        for (int i = 0; i < 50_000; i++) {
            run(list, groups, cooldowns, random, sink, i);
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 200_000; i++) {
            run(list, groups, cooldowns, random, sink, i);
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        System.out.println("TRIGGER-PERF world dispatch: 200000 events x 20 bindings allocated " + allocated
                + " bytes (" + sink.count + " fired)");
        assertTrue(allocated < 2048, "world dispatch allocated " + allocated + " bytes");
    }

    private static void run(ObjectArrayList<AcousticBinding> list, GroupState groups, CooldownTracker cooldowns,
                            RandomSource random, Collector sink, int i) {
        double x = (i % 20) * 40 + 0.5;
        WorldTriggerDispatch.fire(list, (i & 1) == 0 ? BindingTrigger.PLAYER_DEATH : BindingTrigger.ADVANCEMENT_EARNED,
                true, x, 64.5, 0.5, DIAMONDS, true, groups, i, cooldowns, random, sink);
    }
}
