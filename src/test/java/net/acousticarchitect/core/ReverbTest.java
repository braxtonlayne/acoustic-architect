package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ReverbParams;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.core.zone.ZoneAcoustics;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.lwjgl.openal.EXTEfx;

/** Zone reverb data: preset values, AUTO selection, sanitizing and every serializer (including old saves). */
class ReverbTest {

    @Test
    void everyConcretePresetIsInsideTheEfxRanges() {
        for (ReverbPreset preset : ReverbPreset.values()) {
            ReverbParams p = preset.params();
            if (preset == ReverbPreset.NONE || preset == ReverbPreset.AUTO) {
                assertNull(p, preset.name());
                assertFalse(preset.isConcrete());
                continue;
            }
            assertNotNull(p, preset.name());
            assertTrue(preset.isConcrete());
            assertTrue(p.inEfxRange(), preset + " out of range: " + p);
            // the hand-written ranges agree with the extension's own limits
            between(p.density(), EXTEfx.AL_EAXREVERB_MIN_DENSITY, EXTEfx.AL_EAXREVERB_MAX_DENSITY);
            between(p.diffusion(), EXTEfx.AL_EAXREVERB_MIN_DIFFUSION, EXTEfx.AL_EAXREVERB_MAX_DIFFUSION);
            between(p.gain(), EXTEfx.AL_EAXREVERB_MIN_GAIN, EXTEfx.AL_EAXREVERB_MAX_GAIN);
            between(p.gainHF(), EXTEfx.AL_EAXREVERB_MIN_GAINHF, EXTEfx.AL_EAXREVERB_MAX_GAINHF);
            between(p.gainLF(), EXTEfx.AL_EAXREVERB_MIN_GAINLF, EXTEfx.AL_EAXREVERB_MAX_GAINLF);
            between(p.decayTime(), EXTEfx.AL_EAXREVERB_MIN_DECAY_TIME, EXTEfx.AL_EAXREVERB_MAX_DECAY_TIME);
            between(p.decayHFRatio(), EXTEfx.AL_EAXREVERB_MIN_DECAY_HFRATIO, EXTEfx.AL_EAXREVERB_MAX_DECAY_HFRATIO);
            between(p.decayLFRatio(), EXTEfx.AL_EAXREVERB_MIN_DECAY_LFRATIO, EXTEfx.AL_EAXREVERB_MAX_DECAY_LFRATIO);
            between(p.reflectionsGain(), EXTEfx.AL_EAXREVERB_MIN_REFLECTIONS_GAIN,
                    EXTEfx.AL_EAXREVERB_MAX_REFLECTIONS_GAIN);
            between(p.reflectionsDelay(), EXTEfx.AL_EAXREVERB_MIN_REFLECTIONS_DELAY,
                    EXTEfx.AL_EAXREVERB_MAX_REFLECTIONS_DELAY);
            between(p.lateReverbGain(), EXTEfx.AL_EAXREVERB_MIN_LATE_REVERB_GAIN,
                    EXTEfx.AL_EAXREVERB_MAX_LATE_REVERB_GAIN);
            between(p.lateReverbDelay(), EXTEfx.AL_EAXREVERB_MIN_LATE_REVERB_DELAY,
                    EXTEfx.AL_EAXREVERB_MAX_LATE_REVERB_DELAY);
            between(p.echoTime(), EXTEfx.AL_EAXREVERB_MIN_ECHO_TIME, EXTEfx.AL_EAXREVERB_MAX_ECHO_TIME);
            between(p.echoDepth(), EXTEfx.AL_EAXREVERB_MIN_ECHO_DEPTH, EXTEfx.AL_EAXREVERB_MAX_ECHO_DEPTH);
            between(p.modulationTime(), EXTEfx.AL_EAXREVERB_MIN_MODULATION_TIME,
                    EXTEfx.AL_EAXREVERB_MAX_MODULATION_TIME);
            between(p.modulationDepth(), EXTEfx.AL_EAXREVERB_MIN_MODULATION_DEPTH,
                    EXTEfx.AL_EAXREVERB_MAX_MODULATION_DEPTH);
            between(p.airAbsorptionGainHF(), EXTEfx.AL_EAXREVERB_MIN_AIR_ABSORPTION_GAINHF,
                    EXTEfx.AL_EAXREVERB_MAX_AIR_ABSORPTION_GAINHF);
            between(p.hfReference(), EXTEfx.AL_EAXREVERB_MIN_HFREFERENCE, EXTEfx.AL_EAXREVERB_MAX_HFREFERENCE);
            between(p.lfReference(), EXTEfx.AL_EAXREVERB_MIN_LFREFERENCE, EXTEfx.AL_EAXREVERB_MAX_LFREFERENCE);
            between(p.roomRolloffFactor(), EXTEfx.AL_EAXREVERB_MIN_ROOM_ROLLOFF_FACTOR,
                    EXTEfx.AL_EAXREVERB_MAX_ROOM_ROLLOFF_FACTOR);
        }
    }

    @Test
    void presetsSoundLikeTheirNames() {
        assertTrue(ReverbPreset.SMALL_ROOM.params().decayTime() < ReverbPreset.STONE_ROOM.params().decayTime());
        assertTrue(ReverbPreset.STONE_ROOM.params().decayTime() < ReverbPreset.HALL.params().decayTime());
        assertTrue(ReverbPreset.HALL.params().decayTime() < ReverbPreset.CHAPEL.params().decayTime());
        assertTrue(ReverbPreset.UNDERWATER.params().gainHF() < 0.05f, "underwater is muffled");
        assertFalse(new ReverbParams(2f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 0f, 1f, 0f, 0.1f, 0f, 0.1f, 0f, 1f, 5000f,
                250f, 0f, true).inEfxRange(), "density 2 is rejected");
    }

    @Test
    void autoPicksFromTheVolume() {
        assertEquals(ReverbPreset.SMALL_ROOM, ReverbPreset.forVolume(1));
        assertEquals(ReverbPreset.SMALL_ROOM, ReverbPreset.forVolume(ReverbPreset.AUTO_SMALL_MAX));
        assertEquals(ReverbPreset.STONE_ROOM, ReverbPreset.forVolume(ReverbPreset.AUTO_SMALL_MAX + 1));
        assertEquals(ReverbPreset.STONE_ROOM, ReverbPreset.forVolume(ReverbPreset.AUTO_STONE_MAX));
        assertEquals(ReverbPreset.HALL, ReverbPreset.forVolume(ReverbPreset.AUTO_STONE_MAX + 1));
        assertEquals(ReverbPreset.HALL, ReverbPreset.forVolume(ZoneShape.FloodRoom.MAX_BLOCKS));
        assertEquals(ReverbPreset.CHAPEL, ReverbPreset.forVolume(ReverbPreset.AUTO_HALL_MAX + 1));
        for (long v = 1; v < 100_000; v += 37) {
            assertTrue(ReverbPreset.forVolume(v).isConcrete());
        }
    }

    @Test
    void autoOnAFloodRoomUsesItsFilledBlockCount() {
        ZoneAcoustics auto = new ZoneAcoustics(ReverbPreset.AUTO, 0.5f);
        // 3 filled blocks in a 2x2x2 box: a small room
        ZoneShape.FloodRoom tiny = (ZoneShape.FloodRoom) Fixtures.allShapes().get(3);
        assertEquals(ReverbPreset.SMALL_ROOM, auto.effectivePreset(tiny));
        // 20x10x20 bounds, every block filled = 4000 blocks: a hall
        assertEquals(ReverbPreset.HALL, auto.effectivePreset(fullRoom(20, 10, 20)));
        // 10x5x10 = 500 blocks: a stone room
        assertEquals(ReverbPreset.STONE_ROOM, auto.effectivePreset(fullRoom(10, 5, 10)));
        // a box uses its block volume
        ZoneShape box = new ZoneShape.Box(new BlockPos(0, 0, 0), new BlockPos(99, 99, 99));
        assertEquals(ReverbPreset.CHAPEL, auto.effectivePreset(box));
        // a fixed preset ignores the size; no reverb or no send is NONE
        assertEquals(ReverbPreset.CAVE, new ZoneAcoustics(ReverbPreset.CAVE, 0.2f).effectivePreset(box));
        assertEquals(ReverbPreset.NONE, new ZoneAcoustics(ReverbPreset.CAVE, 0f).effectivePreset(box));
        assertEquals(ReverbPreset.NONE, ZoneAcoustics.NONE.effectivePreset(box));
    }

    @Test
    void sanitizeClampsTheMix() {
        assertEquals(1f, new ZoneAcoustics(ReverbPreset.HALL, 3f).sanitized().reverbMix());
        assertEquals(0f, new ZoneAcoustics(ReverbPreset.HALL, -1f).sanitized().reverbMix());
        assertEquals(0f, new ZoneAcoustics(ReverbPreset.HALL, Float.NaN).sanitized().reverbMix());
        assertEquals(1f, new ZoneAcoustics(ReverbPreset.HALL, Float.POSITIVE_INFINITY).sanitized().reverbMix());
        ZoneAcoustics fine = new ZoneAcoustics(ReverbPreset.CAVE, 0.3f);
        assertSame(fine, fine.sanitized());
        AcousticZone zone = Fixtures.richZone(Fixtures.allShapes().get(0))
                .withAcoustics(new ZoneAcoustics(ReverbPreset.UNDERWATER, 9f)).sanitized();
        assertEquals(new ZoneAcoustics(ReverbPreset.UNDERWATER, 1f), zone.acoustics());
    }

    @Test
    void acousticsRoundTripThroughNbtAndTheWire() {
        for (ReverbPreset preset : ReverbPreset.values()) {
            ZoneAcoustics a = new ZoneAcoustics(preset, 0.25f);
            assertEquals(a, ZoneAcoustics.load(a.save()));
            assertEquals(a, Fixtures.wireRoundTrip(a, ZoneAcoustics::write, ZoneAcoustics::read));
            AcousticZone zone = Fixtures.richZone(Fixtures.allShapes().get(3)).withAcoustics(a);
            assertEquals(zone, AcousticZone.load(zone.save()));
            assertEquals(zone, Fixtures.wireRoundTrip(zone, AcousticZone::write, AcousticZone::read));
        }
    }

    @Test
    void savesFromBeforeReverbLoadDry() {
        AcousticZone zone = Fixtures.richZone(Fixtures.allShapes().get(1));
        CompoundTag tag = zone.save();
        tag.remove("acoustics");
        AcousticZone old = AcousticZone.load(tag);
        assertEquals(ZoneAcoustics.NONE, old.acoustics());
        assertEquals(zone.withAcoustics(ZoneAcoustics.NONE), old);

        CompoundTag unknown = new CompoundTag();
        unknown.putString("reverb", "SPACESHIP");
        unknown.putFloat("mix", 0.5f);
        assertEquals(ZoneAcoustics.NONE, ZoneAcoustics.load(unknown));
        assertEquals(ZoneAcoustics.NONE, ZoneAcoustics.load(new CompoundTag()));

        CompoundTag tooLoud = new CompoundTag();
        tooLoud.putString("reverb", "CAVE");
        tooLoud.putFloat("mix", 4f);
        assertEquals(new ZoneAcoustics(ReverbPreset.CAVE, 1f), ZoneAcoustics.load(tooLoud));
        assertEquals(ZoneAcoustics.NONE, AcousticZone.create(Fixtures.OWNER, "Steve",
                Fixtures.allShapes().get(0)).acoustics(), "new zones are dry");
    }

    @Test
    void byOrdinalIsSafe() {
        assertEquals(ReverbPreset.NONE, ReverbPreset.byOrdinal(-1));
        assertEquals(ReverbPreset.NONE, ReverbPreset.byOrdinal(ReverbPreset.values().length));
        for (ReverbPreset p : ReverbPreset.values()) {
            assertEquals(p, ReverbPreset.byOrdinal(p.ordinal()));
        }
    }

    private static void between(float v, float lo, float hi) {
        assertTrue(v >= lo && v <= hi, v + " not in [" + lo + ", " + hi + "]");
    }

    private static ZoneShape.FloodRoom fullRoom(int sx, int sy, int sz) {
        int volume = sx * sy * sz;
        long[] bits = new long[(volume + 63) >>> 6];
        for (int i = 0; i < volume; i++) {
            bits[i >>> 6] |= 1L << (i & 63);
        }
        return new ZoneShape.FloodRoom(new BlockPos(0, 64, 0), 0, 64, 0, sx, sy, sz, bits, volume);
    }
}
