package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.access.Editor;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.zone.Echo;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.LayerRule;
import net.acousticarchitect.core.cue.Tempo;
import net.acousticarchitect.core.predicate.ScoreCondition;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The inspector draft's snapshots (what unapplied-change undo is made of) and the setters of the wave I controls. */
class InspectorSnapshotTest {
    private static InspectorState rich() {
        InspectorState s = new InspectorState();
        s.load(Fixtures.richBinding(Fixtures.allTargets().get(0)));
        return s;
    }

    /** Puts a value into {@code field} that differs from the one it holds. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void change(InspectorState s, Field field) throws IllegalAccessException {
        Class<?> type = field.getType();
        Object now = field.get(s);
        if (type == int.class) {
            field.setInt(s, (int) now + 1);
        } else if (type == float.class) {
            field.setFloat(s, (float) now + 0.5f);
        } else if (type == double.class) {
            field.setDouble(s, (double) now + 0.5);
        } else if (type == long.class) {
            field.setLong(s, (long) now + 1L);
        } else if (type == boolean.class) {
            field.setBoolean(s, !(boolean) now);
        } else if (type.isEnum()) {
            Object[] all = type.getEnumConstants();
            field.set(s, all[(((Enum) now).ordinal() + 1) % all.length]);
        } else if (type == String.class) {
            field.set(s, now + "x");
        } else if (type == UUID.class) {
            field.set(s, new UUID(77L, now == null ? 1L : ((UUID) now).getLeastSignificantBits() + 1L));
        } else if (type == BlockPos.class) {
            field.set(s, ((BlockPos) now).above());
        } else if (type == ResourceLocation.class) {
            field.set(s, CoreCodec.parseId("test:other_" + field.getName().toLowerCase(java.util.Locale.ROOT)));
        } else if (type == ZoneShape.FloodRoom.class) {
            field.set(s, Fixtures.allShapes().get(3));
        } else if (type == BindingTarget.class) {
            field.set(s, new BindingTarget.Entity(new UUID(5L, 6L)));
        } else if (type == Directivity.class) {
            Directivity d = (Directivity) now;
            field.set(s, new Directivity(!d.enabled(), d.followFacing(), d.yaw(), d.pitch(), d.innerAngle(),
                    d.outerAngle(), d.outerGain()));
        } else if (type == ScoreCondition.class) {
            field.set(s, new ScoreCondition("other", "", 1, 2));
        } else if (type == Echo.class) {
            field.set(s, ((Echo) now).withMix(((Echo) now).mix() + 0.25f));
        } else if (type == MotionPath.class) {
            field.set(s, ((MotionPath) now).equals(Fixtures.richMotion()) ? MotionPath.NONE : Fixtures.richMotion());
        } else if (type == Tempo.class) {
            field.set(s, new Tempo(((Tempo) now).bpm() == 90f ? 100f : 90f, 4, Tempo.Quantize.BAR));
        } else if (type == List.class) {
            List list = (List) now;
            if (field.getName().equals("biomes")) {
                list.add("minecraft:desert");
            } else if (field.getName().equals("editors")) {
                list.add(new Editor(new UUID(42L, 43L), "Extra"));
            } else {
                list.add(new CueClip(new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:extra")),
                        ClipRange.FULL, LayerRule.ALWAYS, 0));
            }
        } else {
            throw new AssertionError("teach this test to change a " + type.getSimpleName() + " (" + field.getName()
                    + ")");
        }
    }

    @Test
    void aCopyIsEqualButSeparate() {
        InspectorState s = rich();
        InspectorState c = s.copy();
        assertTrue(s.sameAs(c) && c.sameAs(s));
        assertNotSame(s.biomes, c.biomes);
        assertNotSame(s.clips, c.clips);
        assertEquals(s.toBinding(), c.toBinding());
        c.biomes.add("minecraft:desert");
        assertEquals(2, s.biomes.size(), "changing the copy's list leaves the original alone");
        assertFalse(s.sameAs(c));
    }

    @Test
    void everyFieldIsComparedAndCopied() throws IllegalAccessException {
        int fields = 0;
        for (Field field : InspectorState.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                continue;
            }
            field.setAccessible(true);
            fields++;
            InspectorState original = rich();
            InspectorState changed = original.copy();
            change(changed, field);
            assertFalse(original.sameAs(changed), "sameAs misses " + field.getName());
            assertFalse(changed.sameAs(original), "sameAs misses " + field.getName());
            InspectorState target = rich();
            target.copyFrom(changed);
            assertTrue(target.sameAs(changed), "copyFrom misses " + field.getName());
            Object a = field.get(changed), b = field.get(target);
            assertEquals(a, b, "copyFrom misses " + field.getName());
            if (a instanceof List<?>) {
                assertNotSame(a, b, "lists are refilled, never shared: " + field.getName());
            }
        }
        assertTrue(fields >= 60, "the draft has its fields: " + fields);
    }

    @Test
    void zoneDraftsSnapshotTooIncludingTheSolvedRoom() {
        InspectorState s = new InspectorState();
        s.load(Fixtures.richZone(Fixtures.allShapes().get(3)));
        InspectorState c = s.copy();
        assertTrue(s.sameAs(c));
        assertEquals(s.toZone(), c.toZone());
        c.reflood = true;
        assertFalse(s.sameAs(c));
    }

    @Test
    void comparingAndCopyingAllocateNothing() {
        InspectorState a = rich();
        InspectorState b = a.copy();
        com.sun.management.ThreadMXBean bean =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().getId();
        boolean same = true;
        for (int i = 0; i < 20_000; i++) {
            b.copyFrom(a);
            same &= a.sameAs(b);
        }
        int calls = 5_000;
        long before = bean.getThreadAllocatedBytes(thread);
        for (int i = 0; i < calls; i++) {
            b.copyFrom(a);
            same &= a.sameAs(b);
        }
        long perCall = (bean.getThreadAllocatedBytes(thread) - before) / calls;
        assertTrue(same);
        assertEquals(0L, perCall, "bytes allocated per snapshot");
    }

    @Test
    void biomesAreReplacedAndCapped() {
        InspectorState s = new InspectorState();
        List<String> before = s.biomes;
        s.setBiomes(List.of("minecraft:plains", "#minecraft:is_forest"));
        assertEquals(List.of("minecraft:plains", "#minecraft:is_forest"), s.biomes);
        assertTrue(before == s.biomes, "the list object stays, so snapshots can refill it");
        List<String> many = new java.util.ArrayList<>();
        for (int i = 0; i < Conditions.MAX_BIOMES + 3; i++) {
            many.add("minecraft:b" + i);
        }
        s.setBiomes(many);
        assertEquals(Conditions.MAX_BIOMES, s.biomes.size());
        s.setBiomes(List.of());
        assertTrue(s.biomes.isEmpty());
    }

    @Test
    void theSelectedClipsDelayIsClamped() {
        InspectorState s = rich();
        s.selectedClip = 1;
        CueClip untouched = s.clips.get(0);
        s.setSelectedDelay(40);
        assertEquals(40, s.clips.get(1).delayTicks());
        assertTrue(untouched == s.clips.get(0));
        CueClip same = s.clips.get(1);
        s.setSelectedDelay(40);
        assertTrue(same == s.clips.get(1), "an unchanged delay makes no new clip (and so no undo step)");
        s.setSelectedDelay(-5);
        assertEquals(0, s.clips.get(1).delayTicks());
        s.setSelectedDelay(999_999);
        assertEquals(CueClip.MAX_DELAY_TICKS, s.clips.get(1).delayTicks());
    }

    @Test
    void tempoIsOffOrInRange() {
        InspectorState s = new InspectorState();
        s.tempo = new Tempo(120f, 3, Tempo.Quantize.BAR);
        s.setTempoBpm(5f);
        assertEquals(Tempo.MIN_BPM, s.tempo.bpm());
        s.setTempoBpm(1000f);
        assertEquals(Tempo.MAX_BPM, s.tempo.bpm());
        s.setTempoBpm(0f);
        assertEquals(0f, s.tempo.bpm());
        assertEquals(3, s.tempo.beatsPerBar(), "switching the tempo off keeps the bar");
        assertEquals(Tempo.Quantize.BAR, s.tempo.quantize());
        s.setTempoBpm(96f);
        assertEquals(new Tempo(96f, 3, Tempo.Quantize.BAR), s.tempo);
    }

    @Test
    void theScoreConditionSwitchesOnAndOff() {
        InspectorState s = new InspectorState();
        assertNull(s.scoreCondition);
        s.setScoreEnabled(true, "kills");
        assertNotNull(s.scoreCondition);
        assertEquals(new ScoreCondition("kills", "", Integer.MIN_VALUE, Integer.MAX_VALUE), s.scoreCondition);
        s.scoreCondition = new ScoreCondition("kills", "#global", 3, 9);
        s.setScoreEnabled(true, "other");
        assertEquals("kills", s.scoreCondition.objective(), "switching on again keeps what was set");
        s.setScoreEnabled(false, "");
        assertNull(s.scoreCondition);
    }

    @Test
    void theConeKeepsItsInnerAngleInsideTheOuter() {
        InspectorState s = new InspectorState();
        s.directivity = new Directivity(true, false, 10f, 0f, 60f, 120f, 0.5f);
        s.setConeInner(150f);
        assertEquals(150f, s.directivity.innerAngle());
        assertEquals(150f, s.directivity.outerAngle());
        s.setConeOuter(40f);
        assertEquals(40f, s.directivity.innerAngle());
        assertEquals(40f, s.directivity.outerAngle());
        s.setConeOuter(200f);
        assertEquals(40f, s.directivity.innerAngle());
        assertEquals(200f, s.directivity.outerAngle());
        assertEquals(10f, s.directivity.yaw());
        assertEquals(0.5f, s.directivity.outerGain());
    }

    @Test
    void aConeThatWasNeverSetUpStartsAudible() {
        InspectorState s = new InspectorState();
        assertFalse(s.directivity.enabled());
        s.setDirectivityEnabled(true);
        assertTrue(s.directivity.enabled());
        assertEquals(90f, s.directivity.innerAngle());
        assertEquals(180f, s.directivity.outerAngle());
        assertEquals(0.25f, s.directivity.outerGain());
        s.setConeInner(30f);
        s.setDirectivityEnabled(false);
        assertFalse(s.directivity.enabled());
        s.setDirectivityEnabled(true);
        assertEquals(30f, s.directivity.innerAngle(), "a cone that was set up comes back as it was");
    }
}
