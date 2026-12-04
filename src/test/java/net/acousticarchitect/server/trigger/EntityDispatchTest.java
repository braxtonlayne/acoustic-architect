package net.acousticarchitect.server.trigger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Entity trigger matching: which bindings fire for a hurt, and that deciding it costs no allocation. */
class EntityDispatchTest {
    private static final ResourceLocation PIG = CoreCodec.parseId("minecraft:pig");
    private static final ResourceLocation HUSK = CoreCodec.parseId("minecraft:husk");

    private record Mob(UUID uuid, @Nullable ResourceLocation type, @Nullable String name)
            implements TriggerDispatch.EntityView {
        @Override
        public ResourceLocation typeId() {
            return type;
        }

        @Override
        public String customName() {
            return name;
        }
    }

    private static final class Collector implements TriggerDispatch.EntitySink {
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

    private static AcousticBinding bind(BindingTarget target, int mask, int cooldown) {
        SoundCueProfile base = Fixtures.richCue();
        SoundCueProfile cue = new SoundCueProfile(base.cueName(), base.clips(), base.mode(), base.volume(),
                base.basePitch(), base.pitchVariance(), base.volumeVariance(), cooldown, base.minGapTicks(),
                base.maxGapTicks(), base.analogMapping());
        return AcousticBinding.create(Fixtures.OWNER, "A", target, mask).withCue(cue);
    }

    @Test
    void matchesByUuidTypeAndName() {
        UUID mob = UUID.randomUUID();
        BindingIndex index = new BindingIndex();
        AcousticBinding direct = bind(new BindingTarget.Entity(mob), BindingTrigger.ENTITY_HURT.bit(), 0);
        AcousticBinding byType = bind(new BindingTarget.EntityRule(PIG, null), BindingTrigger.ENTITY_HURT.bit(), 0);
        AcousticBinding byName = bind(new BindingTarget.EntityRule(null, "Bossy"), BindingTrigger.ENTITY_HURT.bit(), 0);
        AcousticBinding byBoth = bind(new BindingTarget.EntityRule(PIG, "Bossy"), BindingTrigger.ENTITY_HURT.bit(), 0);
        AcousticBinding deathOnly = bind(new BindingTarget.EntityRule(PIG, null), BindingTrigger.ENTITY_DEATH.bit(), 0);
        for (AcousticBinding b : List.of(direct, byType, byName, byBoth, deathOnly)) {
            index.put(b);
        }
        CooldownTracker cooldowns = new CooldownTracker();

        Collector named = new Collector();
        assertEquals(4, TriggerDispatch.fireEntity(index, mob, new Mob(mob, PIG, "Bossy"), BindingTrigger.ENTITY_HURT, 1,
                cooldowns, named));
        assertTrue(named.fired.containsAll(List.of(direct.id(), byType.id(), byName.id(), byBoth.id())));

        Collector unnamed = new Collector();
        UUID other = UUID.randomUUID();
        assertEquals(1, TriggerDispatch.fireEntity(index, other, new Mob(other, PIG, null), BindingTrigger.ENTITY_HURT, 1,
                cooldowns, unnamed));
        assertEquals(List.of(byType.id()), unnamed.fired);

        Collector cow = new Collector();
        assertEquals(1, TriggerDispatch.fireEntity(index, other, new Mob(other, CoreCodec.parseId("minecraft:cow"), "Bossy"),
                BindingTrigger.ENTITY_HURT, 1, cooldowns, cow));
        assertEquals(List.of(byName.id()), cow.fired);

        Collector husk = new Collector();
        assertEquals(0, TriggerDispatch.fireEntity(index, other, new Mob(other, HUSK, "Other"), BindingTrigger.ENTITY_HURT, 1,
                cooldowns, husk));
    }

    @Test
    void cooldownIsPerBindingAndSuppressesTheSecondFire() {
        UUID mob = UUID.randomUUID();
        BindingIndex index = new BindingIndex();
        AcousticBinding cooling = bind(new BindingTarget.Entity(mob), BindingTrigger.ENTITY_HURT.bit(), 60);
        AcousticBinding free = bind(new BindingTarget.EntityRule(PIG, null), BindingTrigger.ENTITY_HURT.bit(), 0);
        index.put(cooling);
        index.put(free);
        CooldownTracker cooldowns = new CooldownTracker();
        Mob pig = new Mob(mob, PIG, null);
        assertEquals(2, TriggerDispatch.fireEntity(index, mob, pig, BindingTrigger.ENTITY_HURT, 100, cooldowns, new Collector()));
        assertEquals(1, TriggerDispatch.fireEntity(index, mob, pig, BindingTrigger.ENTITY_HURT, 140, cooldowns, new Collector()));
        assertEquals(2, TriggerDispatch.fireEntity(index, mob, pig, BindingTrigger.ENTITY_HURT, 160, cooldowns, new Collector()));
    }

    @Test
    void nameIsOnlyReadWhenARuleNeedsIt() {
        UUID mob = UUID.randomUUID();
        BindingIndex index = new BindingIndex();
        index.put(bind(new BindingTarget.EntityRule(HUSK, null), BindingTrigger.ENTITY_HURT.bit(), 0));
        int[] reads = new int[2];
        TriggerDispatch.EntityView view = new TriggerDispatch.EntityView() {
            @Override
            public ResourceLocation typeId() {
                reads[0]++;
                return PIG;
            }

            @Override
            public String customName() {
                reads[1]++;
                return "x";
            }
        };
        TriggerDispatch.fireEntity(index, mob, view, BindingTrigger.ENTITY_HURT, 1, new CooldownTracker(), new Collector());
        TriggerDispatch.fireEntity(index, mob, view, BindingTrigger.ENTITY_DEATH, 1, new CooldownTracker(), new Collector());
        assertEquals(1, reads[0], "type read once for the one rule with the trigger, not for the other trigger");
        assertEquals(1, reads[1]);
    }

    private static long allocated() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
                .getThreadAllocatedBytes(Thread.currentThread().getId());
    }

    /** The hurt handler runs for every damage event in the world once any entity binding exists: no allocation. */
    @Test
    void unmatchedEntityAllocatesNothing() {
        BindingIndex index = new BindingIndex();
        index.put(bind(new BindingTarget.EntityRule(HUSK, null), BindingTrigger.ENTITY_HURT.bit(), 0));
        for (int i = 0; i < 20; i++) {
            index.put(bind(new BindingTarget.Entity(UUID.randomUUID()), BindingTrigger.ENTITY_HURT.bit(), 0));
        }
        index.put(bind(new BindingTarget.EntityRule(PIG, null), BindingTrigger.ENTITY_HURT.bit(), 72_000));
        UUID mob = UUID.randomUUID();
        Mob pig = new Mob(mob, PIG, null);
        Mob cow = new Mob(mob, CoreCodec.parseId("minecraft:cow"), "Named");
        CooldownTracker cooldowns = new CooldownTracker();
        Collector sink = new Collector();
        for (int i = 0; i < 20_000; i++) {
            TriggerDispatch.fireEntity(index, mob, pig, BindingTrigger.ENTITY_HURT, 5, cooldowns, sink);
            TriggerDispatch.fireEntity(index, mob, cow, BindingTrigger.ENTITY_DEATH, 5, cooldowns, sink);
        }
        sink.fired.clear();
        long before = allocated();
        for (int i = 0; i < 100_000; i++) {
            TriggerDispatch.fireEntity(index, mob, pig, BindingTrigger.ENTITY_HURT, 5, cooldowns, sink);
            TriggerDispatch.fireEntity(index, mob, cow, BindingTrigger.ENTITY_HURT, 5, cooldowns, sink);
        }
        long used = allocated() - before;
        assertTrue(used < 4096, "entity dispatch allocated " + used + " bytes over 200000 calls");
    }
}
