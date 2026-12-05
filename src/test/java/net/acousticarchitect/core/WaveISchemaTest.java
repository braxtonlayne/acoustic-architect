package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.LongSupplier;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.BiomeMatcher;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.cue.Tempo;
import net.acousticarchitect.core.spatial.ScatterPoint;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Wave I schema additions: round trips, defaults for old data, clamps and the pure helpers. */
class WaveISchemaTest {
    private static long allocated() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
                .getThreadAllocatedBytes(Thread.currentThread().getId());
    }

    // ---- round trips -------------------------------------------------------------------------------------------

    @Test
    void cueFieldsRoundTripOnWireAndNbt() {
        SoundCueProfile cue = Fixtures.richCue();
        assertEquals(12.5f, cue.scatterRadius());
        assertEquals(140, cue.clips().get(2).delayTicks());
        assertEquals(cue, Fixtures.wireRoundTrip(cue, SoundCueProfile::write, SoundCueProfile::read));
        assertEquals(cue, SoundCueProfile.load(cue.save()));
        SoundCueProfile scatter = new SoundCueProfile(cue.cueName(), cue.clips(), PlaybackMode.SCATTER, 1f, 1f, 0f,
                0f, 0, 10, 20, cue.analogMapping(), 3f, Tempo.OFF);
        assertEquals(scatter, SoundCueProfile.load(scatter.save()));
        assertEquals(scatter, Fixtures.wireRoundTrip(scatter, SoundCueProfile::write, SoundCueProfile::read));
    }

    @Test
    void conditionsBiomesRoundTrip() {
        Conditions c = Fixtures.richConditions();
        assertEquals(List.of("minecraft:plains", "#minecraft:is_forest"), c.biomes());
        assertEquals(c, Fixtures.wireRoundTrip(c, Conditions::write, Conditions::read));
        assertEquals(c, Conditions.load(c.save()));
    }

    @Test
    void zoneAndBindingRoundTripNewFields() {
        AcousticZone zone = Fixtures.richZone(Fixtures.allShapes().get(0));
        assertEquals(Falloff.SMOOTH, zone.falloff());
        assertEquals(zone, Fixtures.wireRoundTrip(zone, AcousticZone::write, AcousticZone::read));
        assertEquals(zone, AcousticZone.load(zone.save()));
        AcousticBinding binding = Fixtures.richBinding(Fixtures.allTargets().get(0));
        assertEquals(Falloff.FLAT, binding.falloff());
        assertTrue(binding.directivity().enabled());
        assertEquals(binding, Fixtures.wireRoundTrip(binding, AcousticBinding::write, AcousticBinding::read));
        assertEquals(binding, AcousticBinding.load(binding.save()));
    }

    @Test
    void oldNbtLoadsDefaults() {
        CompoundTag zoneTag = Fixtures.richZone(Fixtures.allShapes().get(1)).save();
        zoneTag.remove("falloff");
        CompoundTag cue = zoneTag.getCompound("cue");
        cue.remove("scatterRadius");
        cue.remove("tempo");
        zoneTag.getCompound("conditions").remove("biomes");
        cue.getList("clips", 10).getCompound(2).remove("delay");
        AcousticZone zone = AcousticZone.load(zoneTag);
        assertEquals(Falloff.LINEAR, zone.falloff());
        assertEquals(SoundCueProfile.DEFAULT_SCATTER_RADIUS, zone.cue().scatterRadius());
        assertEquals(Tempo.OFF, zone.cue().tempo());
        assertTrue(zone.conditions().biomes().isEmpty());
        assertEquals(0, zone.cue().clips().get(2).delayTicks());

        CompoundTag bindingTag = Fixtures.richBinding(Fixtures.allTargets().get(0)).save();
        bindingTag.remove("falloff");
        bindingTag.remove("directivity");
        AcousticBinding binding = AcousticBinding.load(bindingTag);
        assertEquals(Directivity.OFF, binding.directivity());
        assertEquals(Falloff.LINEAR, binding.falloff());
        bindingTag.putString("falloff", "FROM_THE_FUTURE");
        assertEquals(Falloff.LINEAR, AcousticBinding.load(bindingTag).falloff());
    }

    @Test
    void oldConstructorsKeepTodaysBehavior() {
        AcousticZone zone = AcousticZone.create(Fixtures.OWNER, "a", Fixtures.allShapes().get(0));
        assertEquals(Falloff.LINEAR, zone.falloff());
        AcousticBinding b = AcousticBinding.create(Fixtures.OWNER, "a", new BindingTarget.Block(0L),
                BindingTrigger.BLOCK_OPEN.bit());
        assertEquals(Falloff.LINEAR, b.falloff());
        assertEquals(Directivity.OFF, b.directivity());
        assertTrue(Conditions.ALWAYS.biomes().isEmpty());
        assertTrue(Conditions.ALWAYS.isAlways());
    }

    // ---- sanitizing --------------------------------------------------------------------------------------------

    @Test
    void sanitizeClampsNewFields() {
        SoundCueProfile base = Fixtures.richCue();
        List<CueClip> clips = List.of(base.clips().get(0).withDelayTicks(99999), base.clips().get(1).withDelayTicks(-5));
        SoundCueProfile cue = new SoundCueProfile("x", clips, PlaybackMode.SEQUENCE, 1f, 1f, 0f, 0f, 0, 0, 0,
                base.analogMapping(), 1000f, new Tempo(5000f, 99, Tempo.Quantize.BEAT)).sanitized();
        assertEquals(CueClip.MAX_DELAY_TICKS, cue.clips().get(0).delayTicks());
        assertEquals(0, cue.clips().get(1).delayTicks());
        assertEquals(SoundCueProfile.MAX_SCATTER_RADIUS, cue.scatterRadius());
        assertEquals(Tempo.MAX_BPM, cue.tempo().bpm());
        assertEquals(Tempo.MAX_BEATS_PER_BAR, cue.tempo().beatsPerBar());
        assertEquals(SoundCueProfile.MIN_SCATTER_RADIUS,
                new SoundCueProfile("x", clips, PlaybackMode.SCATTER, 1f, 1f, 0f, 0f, 0, 0, 0, base.analogMapping(),
                        -3f, Tempo.OFF).sanitized().scatterRadius());
        assertEquals(0f, new Tempo(Float.NaN, 4, Tempo.Quantize.BAR).sanitized().bpm());
        assertEquals(20f, new Tempo(3f, 0, Tempo.Quantize.BAR).sanitized().bpm());
        assertEquals(1, new Tempo(3f, 0, Tempo.Quantize.BAR).sanitized().beatsPerBar());
        assertEquals(0f, Tempo.OFF.sanitized().bpm());
        List<CueClip> many = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            many.add(base.clips().get(0));
        }
        for (PlaybackMode m : new PlaybackMode[] {PlaybackMode.SCATTER, PlaybackMode.SEQUENCE}) {
            assertEquals(SoundCueProfile.MAX_CLIPS, new SoundCueProfile("m", many, m, 1f, 1f, 0f, 0f, 0, 0, 0,
                    base.analogMapping()).sanitized().clips().size());
        }
    }

    @Test
    void sanitizeBiomesDropsInvalidDedupsAndCaps() {
        List<String> raw = new ArrayList<>(List.of("minecraft:plains", " minecraft:plains ", "Not Valid!", "#bad tag",
                "#minecraft:is_forest", "", "#"));
        for (int i = 0; i < 12; i++) {
            raw.add("mod:biome" + i);
        }
        Conditions c = Conditions.ALWAYS.withBiomes(raw).sanitized();
        assertEquals(Conditions.MAX_BIOMES, c.biomes().size());
        assertEquals("minecraft:plains", c.biomes().get(0));
        assertEquals("#minecraft:is_forest", c.biomes().get(1));
        assertEquals("mod:biome0", c.biomes().get(2));
        assertFalse(c.biomes().contains("Not Valid!"));
    }

    @Test
    void sanitizeDirectivity() {
        Directivity d = new Directivity(true, true, 400f, -200f, 300f, 100f, 5f).sanitized();
        assertEquals(180f, d.yaw());
        assertEquals(-90f, d.pitch());
        assertEquals(300f, d.innerAngle());
        assertEquals(300f, d.outerAngle(), "outer is raised to inner");
        assertEquals(1f, d.outerGain());
        Directivity e = new Directivity(true, false, -400f, 99f, -4f, 999f, -1f).sanitized();
        assertEquals(-180f, e.yaw());
        assertEquals(90f, e.pitch());
        assertEquals(0f, e.innerAngle());
        assertEquals(360f, e.outerAngle());
        assertEquals(0f, e.outerGain());
        AcousticBinding b = Fixtures.richBinding(Fixtures.allTargets().get(0))
                .withDirectivity(new Directivity(true, false, 999f, 0f, 10f, 20f, 0.5f));
        assertEquals(180f, b.sanitized().directivity().yaw());
    }

    // ---- tempo -------------------------------------------------------------------------------------------------

    @Test
    void tempoBoundaries() {
        Tempo bar = new Tempo(120f, 4, Tempo.Quantize.BAR);
        assertEquals(0L, bar.nextBoundaryFrame(0L, 48000));
        assertEquals(96000L, bar.nextBoundaryFrame(1L, 48000));
        assertEquals(96000L, bar.nextBoundaryFrame(96000L, 48000));
        assertEquals(192000L, bar.nextBoundaryFrame(96001L, 48000));
        Tempo beat = new Tempo(120f, 4, Tempo.Quantize.BEAT);
        assertEquals(24000L, beat.nextBoundaryFrame(1L, 48000));
        assertEquals(48000L, beat.nextBoundaryFrame(24001L, 48000));
        assertEquals(12345L, Tempo.OFF.nextBoundaryFrame(12345L, 48000));
        Tempo odd = new Tempo(100f, 3, Tempo.Quantize.BAR); // 3 * 0.6 s = 1.8 s = 79380 frames at 44.1 kHz
        assertEquals(79380L, odd.nextBoundaryFrame(1L, 44100));
        for (long f = 0; f < 500_000L; f += 777L) {
            long next = bar.nextBoundaryFrame(f, 48000);
            assertTrue(next >= f && next - f < 96000L && next % 96000L == 0L);
        }
        long before = allocated();
        long sink = 0;
        for (int i = 0; i < 100_000; i++) {
            sink += bar.nextBoundaryFrame(i * 13L, 48000);
        }
        assertTrue(allocated() - before < 4096, "nextBoundaryFrame allocated (sink " + sink + ")");
    }

    // ---- directivity -------------------------------------------------------------------------------------------

    @Test
    void directivityConeGains() {
        // yaw 0 looks along +Z; 60 degree inner cone, 180 degree outer cone, outer gain 0.2
        Directivity d = new Directivity(true, false, 0f, 0f, 60f, 180f, 0.2f);
        assertEquals(1f, d.gainToward(0, 0, 5), 1e-5f, "dead ahead");
        assertEquals(1f, d.gainToward(Math.sin(Math.toRadians(25)), 0, Math.cos(Math.toRadians(25))), 1e-5f);
        assertEquals(0.2f, d.gainToward(0, 0, -5), 1e-5f, "behind");
        assertEquals(0.2f, d.gainToward(5, 0, 0), 1e-4f, "exactly at the outer half-angle");
        // halfway between 30 and 90 degrees (60 degrees): gain halfway between 1 and 0.2
        assertEquals(0.6f, d.gainToward(Math.sin(Math.toRadians(60)), 0, Math.cos(Math.toRadians(60))), 1e-4f);
        assertEquals(1f, Directivity.OFF.gainToward(0, 0, -1), 1e-6f);
        assertEquals(1f, d.gainToward(0, 0, 0), "listener on the source");
        // yaw -90 looks along +X, pitch -90 straight up
        Directivity east = new Directivity(true, false, -90f, 0f, 10f, 20f, 0f);
        assertEquals(1f, east.gainToward(3, 0, 0), 1e-5f);
        assertEquals(0f, east.gainToward(-3, 0, 0), 1e-5f);
        Directivity up = new Directivity(true, false, 0f, -90f, 10f, 20f, 0f);
        assertEquals(1f, up.gainToward(0, 3, 0), 1e-5f);
        assertEquals(0f, up.gainToward(0, -3, 0), 1e-5f);
        // follow-facing style explicit axis
        assertEquals(1f, d.gainAlong(0, 1, 0, 0, 2, 0), 1e-5f);
        assertEquals(0.2f, d.gainAlong(0, 1, 0, 0, -2, 0), 1e-5f);
        float[] out = new float[3];
        Directivity.directionFor(-90f, 0f, out);
        assertEquals(1f, out[0], 1e-5f);
        assertEquals(0f, out[1], 1e-5f);
        assertEquals(0f, out[2], 1e-5f);
        Directivity.directionFor(0f, -90f, out);
        assertEquals(1f, out[1], 1e-5f);
        long before = allocated();
        float sink = 0;
        for (int i = 0; i < 100_000; i++) {
            sink += d.gainToward(i, 1, -i) + d.gainAlong(0, 1, 0, i, 1, 2);
            Directivity.directionFor(i, 10f, out);
        }
        assertTrue(allocated() - before < 4096, "directivity allocated (sink " + sink + ")");
    }

    // ---- falloff -----------------------------------------------------------------------------------------------

    @Test
    void falloffCurves() {
        for (Falloff f : Falloff.values()) {
            assertEquals(1f, f.gainAt(0f, 16f), 1e-6f);
            assertEquals(0f, f.gainAt(16f, 16f), 1e-6f);
            assertEquals(0f, f.gainAt(40f, 16f), 1e-6f);
            float prev = 1f;
            for (float d = 0f; d <= 16f; d += 0.25f) {
                float g = f.gainAt(d, 16f);
                assertTrue(g <= prev + 1e-6f && g >= 0f && g <= 1f, f + " not monotonic at " + d);
                prev = g;
            }
        }
        assertEquals(0.5f, Falloff.LINEAR.gainAt(8f, 16f), 1e-6f);
        assertEquals(0.5f, Falloff.SMOOTH.gainAt(8f, 16f), 1e-6f);
        assertEquals(0.84375f, Falloff.SMOOTH.gainAt(4f, 16f), 1e-5f);
        assertEquals(1f, Falloff.FLAT.gainAt(14.4f, 16f), 1e-6f);
        assertEquals(0.5f, Falloff.FLAT.gainAt(15.2f, 16f), 1e-5f);
        assertEquals(Falloff.LINEAR, Falloff.byName("nope"));
        assertEquals(Falloff.LINEAR, Falloff.byName(""));
        assertEquals(Falloff.FLAT, Falloff.byName("FLAT"));
        assertEquals(0, Falloff.LINEAR.ordinal());
        long before = allocated();
        float sink = 0;
        for (int i = 0; i < 100_000; i++) {
            for (Falloff f : FALLOFFS) {
                sink += f.gainAt(i % 20, 16f);
            }
        }
        assertTrue(allocated() - before < 4096, "falloff allocated (sink " + sink + ")");
    }

    private static final Falloff[] FALLOFFS = Falloff.values();

    // ---- scatter point -----------------------------------------------------------------------------------------

    private static final class Rng implements LongSupplier {
        private final SplittableRandom r = new SplittableRandom(42L);

        @Override
        public long getAsLong() {
            return r.nextLong();
        }
    }

    @Test
    void scatterPointStaysInsideEveryShape() {
        Rng rng = new Rng();
        double[] out = new double[3];
        for (ZoneShape shape : Fixtures.allShapes()) {
            Set<Long> seen = new HashSet<>();
            for (int i = 0; i < 5000; i++) {
                ScatterPoint.inShape(shape, rng, out);
                assertTrue(shape.contains(out[0], out[1], out[2]), shape.type() + " point outside: " + out[0] + ","
                        + out[1] + "," + out[2]);
                seen.add(BlockPos.asLong((int) Math.floor(out[0]), (int) Math.floor(out[1]), (int) Math.floor(out[2])));
            }
            assertTrue(seen.size() > 1 || shape.volumeBlocks() <= 3, shape.type() + " never varied");
        }
    }

    @Test
    void scatterPointFloodRoomIsUniformOverSetBits() {
        long[] bits = {0b1011L}; // blocks 0, 1 and 3 of a 2x2x2 room
        ZoneShape.FloodRoom room = new ZoneShape.FloodRoom(new BlockPos(2, 4, 6), 1, 3, 5, 2, 2, 2, bits, 3);
        Rng rng = new Rng();
        double[] out = new double[3];
        int[] counts = new int[8];
        for (int i = 0; i < 30000; i++) {
            ScatterPoint.inShape(room, rng, out);
            int x = (int) Math.floor(out[0]) - 1;
            int y = (int) Math.floor(out[1]) - 3;
            int z = (int) Math.floor(out[2]) - 5;
            counts[(y * 2 + z) * 2 + x]++;
        }
        assertEquals(0, counts[2] + counts[4] + counts[5] + counts[6] + counts[7], "only set bits are chosen");
        for (int i : new int[] {0, 1, 3}) {
            assertTrue(Math.abs(counts[i] - 10000) < 600, "block " + i + " got " + counts[i]);
        }
    }

    @Test
    void scatterPointAroundPointAndFallback() {
        Rng rng = new Rng();
        double[] out = new double[3];
        for (int i = 0; i < 3000; i++) {
            ScatterPoint.aroundPoint(10, 64, -5, 8, rng, out);
            double dx = out[0] - 10;
            double dy = out[1] - 64;
            double dz = out[2] + 5;
            assertTrue(dx * dx + dy * dy + dz * dz <= 64.0 + 1e-9);
        }
        LongSupplier never = () -> -1L; // unit() ~ 1.0, so every rejection attempt lands in a corner
        ScatterPoint.aroundPoint(1, 2, 3, 4, never, out);
        assertEquals(1.0, out[0]);
        assertEquals(2.0, out[1]);
        assertEquals(3.0, out[2]);
        ZoneShape sphere = new ZoneShape.Sphere(new net.minecraft.world.phys.Vec3(5, 6, 7), 3f);
        ScatterPoint.inShape(sphere, never, out);
        assertEquals(5.0, out[0]);
        assertEquals(6.0, out[1]);
        assertEquals(7.0, out[2]);
    }

    @Test
    void scatterPointAllocatesNothing() {
        Rng rng = new Rng();
        double[] out = new double[3];
        List<ZoneShape> shapes = Fixtures.allShapes();
        for (int warm = 0; warm < 2000; warm++) {
            for (int s = 0; s < shapes.size(); s++) {
                ScatterPoint.inShape(shapes.get(s), rng, out);
            }
        }
        long before = allocated();
        for (int i = 0; i < 20_000; i++) {
            for (int s = 0; s < shapes.size(); s++) {
                ScatterPoint.inShape(shapes.get(s), rng, out);
            }
            ScatterPoint.aroundPoint(0, 0, 0, 8, rng, out);
        }
        long per = (allocated() - before) / 20_000;
        assertTrue(per <= 8, "ScatterPoint allocated ~" + per + " bytes per round");
    }

    // ---- biome matcher -----------------------------------------------------------------------------------------

    private static final class FakeProbe implements BiomeMatcher.Probe {
        ResourceLocation biome;
        final Set<ResourceLocation> tags = new HashSet<>();

        @Override
        public boolean isBiome(ResourceLocation id) {
            return id.equals(biome);
        }

        @Override
        public boolean isTag(ResourceLocation id) {
            return tags.contains(id);
        }
    }

    private static ResourceLocation biomeKey(String id) {
        return CoreCodec.parseId(id);
    }

    @Test
    void biomeMatcherMatchesIdsAndTags() {
        BiomeMatcher m = BiomeMatcher.compile(List.of("minecraft:plains", "#minecraft:is_forest", "garbage id!"));
        FakeProbe p = new FakeProbe();
        p.biome = biomeKey("minecraft:desert");
        assertFalse(m.matches(p));
        p.biome = biomeKey("minecraft:plains");
        assertTrue(m.matches(p));
        p.biome = biomeKey("minecraft:desert");
        p.tags.add(CoreCodec.parseId("minecraft:is_forest"));
        assertTrue(m.matches(p));
        assertFalse(BiomeMatcher.compile(List.of("not valid")).matches(p));
        assertNotNull(BiomeMatcher.normalize("minecraft:plains"));
        assertEquals("#minecraft:is_forest", BiomeMatcher.normalize("#minecraft:is_forest"));
    }

    @Test
    void biomeMatcherAllocatesNothing() {
        BiomeMatcher m = BiomeMatcher.compile(List.of("minecraft:plains", "minecraft:forest", "#minecraft:is_forest",
                "#minecraft:is_taiga"));
        FakeProbe p = new FakeProbe();
        p.biome = biomeKey("minecraft:desert");
        for (int i = 0; i < 5000; i++) {
            m.matches(p);
        }
        long before = allocated();
        int hits = 0;
        for (int i = 0; i < 100_000; i++) {
            hits += m.matches(p) ? 1 : 0;
        }
        assertEquals(0, hits);
        assertTrue(allocated() - before < 4096, "BiomeMatcher allocated " + (allocated() - before));
    }

    @Test
    void conditionsTestUsesBiomeContext() {
        record Ctx(boolean biome) implements net.acousticarchitect.core.cue.ConditionContext {
            public long dayTime() {
                return 0;
            }

            public boolean raining() {
                return false;
            }

            public boolean thundering() {
                return false;
            }

            public int skyLight() {
                return 0;
            }

            public int blockLight() {
                return 0;
            }

            public net.minecraft.resources.ResourceLocation dimension() {
                return CoreCodec.parseId("minecraft:overworld");
            }

            public double y() {
                return 64;
            }

            public boolean scoreMatches(net.acousticarchitect.core.predicate.ScoreCondition score) {
                return true;
            }

            public boolean advancementMatches(net.minecraft.resources.ResourceLocation advancement, boolean done) {
                return true;
            }

            public boolean biomeMatches(List<String> biomesOrTags) {
                return biome;
            }
        }
        Conditions filtered = Conditions.ALWAYS.withBiomes(List.of("minecraft:plains"));
        assertTrue(filtered.test(new Ctx(true)));
        assertFalse(filtered.test(new Ctx(false)));
        assertTrue(Conditions.ALWAYS.test(new Ctx(false)), "no filter never consults the biome");
        assertFalse(filtered.isAlways());
    }
}
