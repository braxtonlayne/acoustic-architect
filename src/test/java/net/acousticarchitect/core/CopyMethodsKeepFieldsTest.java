package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.ZoneShape;
import org.junit.jupiter.api.Test;

/**
 * Every {@code withX} copy method of a zone or binding must carry over the fields it does not set. A copy built
 * through an older, shorter constructor silently reset the falloff to LINEAR, so a zone saved by the server (which
 * calls {@code withCue}) lost its curve.
 */
class CopyMethodsKeepFieldsTest {
    private static final Directivity CONE = new Directivity(true, true, 10f, -5f, 60f, 120f, 0.25f);

    @Test
    void zoneCopiesKeepTheFalloff() throws Exception {
        AcousticZone zone = AcousticZone.create(UUID.randomUUID(), "Owner",
                new ZoneShape.Box(new net.minecraft.core.BlockPos(0, 0, 0), new net.minecraft.core.BlockPos(4, 4, 4)))
                .withFalloff(Falloff.SMOOTH);
        List<String> checked = new ArrayList<>();
        for (Method m : copyMethods(AcousticZone.class, "withFalloff")) {
            AcousticZone copy = (AcousticZone) m.invoke(zone, argumentsFor(m, zone));
            assertEquals(Falloff.SMOOTH, copy.falloff(), m.getName() + " reset the falloff");
            checked.add(m.getName());
        }
        assertTrue(checked.contains("withCue") && checked.contains("withConditions"), "copy methods found: " + checked);
    }

    @Test
    void bindingCopiesKeepTheFalloffAndCone() throws Exception {
        AcousticBinding binding = AcousticBinding.create(UUID.randomUUID(), "Owner", new BindingTarget.Block(0L),
                BindingTrigger.REDSTONE_RISING.bit()).withFalloff(Falloff.FLAT).withDirectivity(CONE);
        List<String> checked = new ArrayList<>();
        for (Method m : copyMethods(AcousticBinding.class, "withFalloff", "withDirectivity")) {
            AcousticBinding copy = (AcousticBinding) m.invoke(binding, argumentsFor(m, binding));
            assertEquals(Falloff.FLAT, copy.falloff(), m.getName() + " reset the falloff");
            assertEquals(CONE, copy.directivity(), m.getName() + " reset the sound cone");
            checked.add(m.getName());
        }
        assertTrue(checked.contains("withCue") && checked.contains("withConditions"), "copy methods found: " + checked);
    }

    @Test
    void zoneCopiesKeepTheWaveJFields() throws Exception {
        AcousticZone zone = Fixtures.richZone(Fixtures.allShapes().get(0));
        List<String> checked = new ArrayList<>();
        for (Method m : copyMethods(AcousticZone.class)) {
            AcousticZone copy = (AcousticZone) m.invoke(zone, argumentsFor(m, zone));
            String n = m.getName();
            keeps(n, "withMotion", zone.motion(), copy.motion());
            keeps(n, "withDoppler", zone.doppler(), copy.doppler());
            keeps(n, "withGroup", zone.group(), copy.group());
            keeps(n, "withSyncedStart", zone.syncedStart(), copy.syncedStart());
            keeps(n, "withSyncAnchorTick", zone.syncAnchorTick(), copy.syncAnchorTick());
            keeps(n, "withEditors", zone.editors(), copy.editors());
            keeps(n, "withAcoustics", zone.acoustics(), copy.acoustics());
            keeps(n, "withCue", zone.cue().chance(), copy.cue().chance());
            checked.add(n);
        }
        assertTrue(checked.containsAll(List.of("withMotion", "withDoppler", "withGroup", "withSyncedStart",
                "withSyncAnchorTick", "withEditors", "withOwner")), "copy methods found: " + checked);
    }

    @Test
    void bindingCopiesKeepTheWaveJFields() throws Exception {
        AcousticBinding binding = Fixtures.richBinding(Fixtures.allTargets().get(0));
        List<String> checked = new ArrayList<>();
        for (Method m : copyMethods(AcousticBinding.class)) {
            AcousticBinding copy = (AcousticBinding) m.invoke(binding, argumentsFor(m, binding));
            String n = m.getName();
            keeps(n, "withMotion", binding.motion(), copy.motion());
            keeps(n, "withDoppler", binding.doppler(), copy.doppler());
            keeps(n, "withGroup", binding.group(), copy.group());
            keeps(n, "withEditors", binding.editors(), copy.editors());
            keeps(n, "withCue", binding.cue().chance(), copy.cue().chance());
            checked.add(n);
        }
        assertTrue(checked.containsAll(List.of("withMotion", "withDoppler", "withGroup", "withEditors", "withOwner")),
                "copy methods found: " + checked);
    }

    @Test
    void cueCopiesKeepTheChance() throws Exception {
        SoundCueProfile cue = Fixtures.richCue();
        List<String> checked = new ArrayList<>();
        for (Method m : copyMethods(SoundCueProfile.class)) {
            SoundCueProfile copy = (SoundCueProfile) m.invoke(cue, argumentsFor(m, cue));
            keeps(m.getName(), "withChance", cue.chance(), copy.chance());
            keeps(m.getName(), "withClips", cue.clips(), copy.clips());
            checked.add(m.getName());
        }
        assertTrue(checked.containsAll(List.of("withChance", "withClips")), "copy methods found: " + checked);
    }

    /** Unless {@code method} is the setter of the field, the copy must keep it. */
    private static void keeps(String method, String setter, Object before, Object after) {
        if (!method.equals(setter)) {
            assertEquals(before, after, method + " reset what " + setter + " sets");
        }
    }

    private static List<Method> copyMethods(Class<?> type, String... skip) {
        List<Method> out = new ArrayList<>();
        outer:
        for (Method m : type.getDeclaredMethods()) {
            if (!m.getName().startsWith("with") || !Modifier.isPublic(m.getModifiers()) || Modifier.isStatic(m.getModifiers())
                    || m.getReturnType() != type) {
                continue;
            }
            for (String s : skip) {
                if (m.getName().equals(s)) {
                    continue outer;
                }
            }
            out.add(m);
        }
        return out;
    }

    /** Arguments for a copy method: plain values for primitives and strings, the record's own value for the rest. */
    private static Object[] argumentsFor(Method m, Record source) throws Exception {
        Class<?>[] types = m.getParameterTypes();
        Object[] args = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            args[i] = valueOf(types[i], source);
        }
        return args;
    }

    private static Object valueOf(Class<?> t, Record source) throws Exception {
        if (t == int.class) {
            return 1;
        }
        if (t == long.class) {
            return 99L;
        }
        if (t == float.class) {
            return 8f;
        }
        if (t == boolean.class) {
            return true;
        }
        if (t == String.class) {
            return "Copy";
        }
        for (RecordComponent c : source.getClass().getRecordComponents()) {
            if (t.isAssignableFrom(c.getType())) {
                return c.getAccessor().invoke(source);
            }
        }
        throw new AssertionError("no value of type " + t + " for " + source.getClass().getSimpleName());
    }
}
