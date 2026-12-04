package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.cue.TimeOfDay;
import net.acousticarchitect.core.cue.Weather;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.core.zone.ShapeType;
import net.acousticarchitect.core.zone.ZoneAcoustics;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class MaliciousInputTest {
    private static FriendlyByteBuf buf() {
        return new FriendlyByteBuf(Unpooled.buffer());
    }

    private static void assertRejected(Executable e) {
        Throwable t = assertThrows(RuntimeException.class, e);
        assertTrue(t instanceof DecoderException || t instanceof IllegalArgumentException, "was " + t);
    }

    @Test
    void outOfRangeEnumOrdinals() {
        FriendlyByteBuf b = buf();
        b.writeVarInt(99);
        assertRejected(() -> CoreCodec.readEnum(b, ShapeType.values()));
        FriendlyByteBuf neg = buf();
        neg.writeVarInt(-1);
        assertRejected(() -> CoreCodec.readEnum(neg, ShapeType.values()));
        FriendlyByteBuf shape = buf();
        shape.writeVarInt(4);
        assertRejected(() -> ZoneShape.read(shape));
    }

    @Test
    void cueWithBadModeOrdinal() {
        FriendlyByteBuf b = buf();
        b.writeUtf("cue");
        b.writeVarInt(1);
        Fixtures.richCue().clips().get(0).write(b);
        b.writeVarInt(77); // PlaybackMode ordinal
        assertRejected(() -> SoundCueProfile.read(b));
    }

    @Test
    void oversizedAndEmptyClipLists() {
        FriendlyByteBuf big = buf();
        big.writeUtf("cue");
        big.writeVarInt(33);
        assertRejected(() -> SoundCueProfile.read(big));
        FriendlyByteBuf huge = buf();
        huge.writeUtf("cue");
        huge.writeVarInt(Integer.MAX_VALUE);
        assertRejected(() -> SoundCueProfile.read(huge));
        FriendlyByteBuf empty = buf();
        empty.writeUtf("cue");
        empty.writeVarInt(0);
        assertRejected(() -> SoundCueProfile.read(empty));
        assertThrows(IllegalArgumentException.class, () -> new SoundCueProfile("x", List.of(), PlaybackMode.LOOP, 1f, 1f,
                0f, 0f, 0, 0, 0, AnalogMapping.NONE));
        CompoundTag tag = SoundCueProfile.DEFAULT.save();
        tag.put("clips", new net.minecraft.nbt.ListTag());
        assertRejected(() -> SoundCueProfile.load(tag));
    }

    @Test
    void oversizedNbtClipList() {
        CompoundTag tag = SoundCueProfile.DEFAULT.save();
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < 33; i++) {
            list.add(SoundCueProfile.DEFAULT.clips().get(0).save());
        }
        tag.put("clips", list);
        assertRejected(() -> SoundCueProfile.load(tag));
    }

    @Test
    void badSha256() {
        for (String bad : new String[] {"", "abc", "A".repeat(64), "g".repeat(64), "a".repeat(63), "a".repeat(65),
                "0123456789ABCDEF".repeat(4)}) {
            assertRejected(() -> new AudioSourceRef.Custom(bad, "n", AudioFormat.OGG, 44100, 2, 10L));
            FriendlyByteBuf b = buf();
            b.writeByte(1);
            b.writeUtf(bad);
            b.writeUtf("n");
            b.writeVarInt(0);
            b.writeVarInt(44100);
            b.writeVarInt(2);
            b.writeVarLong(10L);
            assertRejected(() -> AudioSourceRef.read(b));
            CompoundTag tag = new AudioSourceRef.Custom(Fixtures.SHA, "n", AudioFormat.OGG, 44100, 2, 10L).save();
            tag.putString("sha256", bad);
            assertRejected(() -> AudioSourceRef.load(tag));
        }
    }

    private static void assertNull(Object o) {
        org.junit.jupiter.api.Assertions.assertNull(o);
    }

    @Test
    void unknownSourceAndTargetKinds() {
        FriendlyByteBuf b = buf();
        b.writeByte(9);
        assertRejected(() -> AudioSourceRef.read(b));
        FriendlyByteBuf t = buf();
        t.writeByte(9);
        assertRejected(() -> BindingTarget.read(t));
        FriendlyByteBuf rule = buf();
        rule.writeByte(2);
        rule.writeBoolean(false);
        rule.writeBoolean(false);
        assertRejected(() -> BindingTarget.read(rule));
        assertThrows(IllegalArgumentException.class, () -> new BindingTarget.EntityRule(null, null));
    }

    @Test
    void invalidResourceLocations() {
        FriendlyByteBuf b = buf();
        b.writeByte(0);
        b.writeUtf("Not Valid:UPPER case");
        assertRejected(() -> AudioSourceRef.read(b));
        FriendlyByteBuf longId = buf();
        longId.writeByte(0);
        longId.writeUtf("minecraft:" + "a".repeat(400), 32767);
        assertRejected(() -> AudioSourceRef.read(longId));
    }

    @Test
    void tooLongStringsRejected() {
        AcousticZone z = Fixtures.richZone(Fixtures.allShapes().get(0)).withLabel("x".repeat(100));
        FriendlyByteBuf b = buf();
        b.writeUUID(z.id());
        b.writeUUID(z.ownerUuid());
        b.writeUtf("Steve");
        b.writeUtf(z.label()); // 100 chars, limit 48
        assertRejected(() -> AcousticZone.read(b));
        FriendlyByteBuf name = buf();
        name.writeUtf("x".repeat(60));
        name.writeVarInt(1);
        assertRejected(() -> SoundCueProfile.read(name));
        AcousticBinding bind = Fixtures.richBinding(Fixtures.allTargets().get(0)).withLabel("y".repeat(99));
        assertThrows(io.netty.handler.codec.EncoderException.class, () -> bind.write(buf()));
    }

    @Test
    void floodRoomWrongBitLengthOnWire() {
        for (int claimed : new int[] {0, 2, 5, 1_000_000, -1}) {
            FriendlyByteBuf b = buf();
            CoreCodec.writeEnum(b, ShapeType.FLOOD_ROOM);
            b.writeBlockPos(BlockPos.ZERO);
            b.writeVarInt(0);
            b.writeVarInt(0);
            b.writeVarInt(0);
            b.writeVarInt(2);
            b.writeVarInt(2);
            b.writeVarInt(2); // 8 bits -> exactly one word
            b.writeVarInt(3);
            b.writeVarInt(claimed);
            for (int i = 0; i < Math.min(Math.max(claimed, 0), 8); i++) {
                b.writeLong(7L);
            }
            assertRejected(() -> ZoneShape.read(b));
        }
    }

    @Test
    void floodRoomOversizedBoundsOnWire() {
        FriendlyByteBuf b = buf();
        CoreCodec.writeEnum(b, ShapeType.FLOOD_ROOM);
        b.writeBlockPos(BlockPos.ZERO);
        b.writeVarInt(0);
        b.writeVarInt(0);
        b.writeVarInt(0);
        b.writeVarInt(4096);
        b.writeVarInt(4096);
        b.writeVarInt(4096);
        b.writeVarInt(1);
        b.writeVarInt(1);
        b.writeLong(1L);
        assertRejected(() -> ZoneShape.read(b));
        FriendlyByteBuf neg = buf();
        CoreCodec.writeEnum(neg, ShapeType.FLOOD_ROOM);
        neg.writeBlockPos(BlockPos.ZERO);
        for (int i = 0; i < 3; i++) {
            neg.writeVarInt(0);
        }
        neg.writeVarInt(-5);
        neg.writeVarInt(1);
        neg.writeVarInt(1);
        neg.writeVarInt(1);
        neg.writeVarInt(0);
        assertRejected(() -> ZoneShape.read(neg));
    }

    @Test
    void floodRoomBitsMismatchInNbt() {
        CompoundTag tag = Fixtures.allShapes().get(3).save();
        CompoundTag wrongLength = tag.copy();
        wrongLength.put("bits", new LongArrayTag(new long[] {11L, 0L}));
        assertRejected(() -> ZoneShape.load(wrongLength));
        CompoundTag wrongCount = tag.copy();
        wrongCount.putInt("count", 2);
        assertRejected(() -> ZoneShape.load(wrongCount));
        CompoundTag missing = tag.copy();
        missing.remove("bits");
        assertRejected(() -> ZoneShape.load(missing));
        CompoundTag badType = tag.copy();
        badType.putString("type", "TORUS");
        assertRejected(() -> ZoneShape.load(badType));
    }

    @Test
    void clipRangeSanitized() {
        ClipRange r = new ClipRange(-5L, 10L, 100L, 99f, 500).sanitized(50L);
        assertEquals(new ClipRange(0L, 10L, 9L, 24f, 50), r);
        ClipRange pastEnd = new ClipRange(60L, 10L, 0L, -99f, -3).sanitized(50L);
        assertEquals(new ClipRange(49L, 50L, 49L, -24f, 0), pastEnd);
        ClipRange eof = new ClipRange(10L, -1L, 5L, 0f, 0).sanitized(50L);
        assertEquals(new ClipRange(10L, -1L, 10L, 0f, 0), eof);
        ClipRange overEnd = new ClipRange(0L, 500L, 0L, 0f, 0).sanitized(50L);
        assertEquals(50L, overEnd.endSample());
        ClipRange unknown = new ClipRange(-4L, 3L, 9L, Float.NaN, 0).sanitized(-1L);
        assertEquals(0L, unknown.startSample());
        assertEquals(3L, unknown.endSample());
        assertEquals(2L, unknown.loopStartSample());
        assertEquals(-24f, unknown.normalizeGainDb());
        assertEquals(new ClipRange(0L, -1L, 0L, 0f, 0), new ClipRange(7L, 3L, 2L, 0f, 0).sanitized(0L));
        assertEquals(100L, new ClipRange(0L, -1L, 0L, 0f, 0).effectiveEnd(100L));
        assertEquals(80L, new ClipRange(0L, 80L, 0L, 0f, 0).effectiveEnd(100L));
        assertEquals(20L, new ClipRange(20L, -1L, 5L, 0f, 0).effectiveLoopStart());
        assertEquals(30L, new ClipRange(20L, -1L, 30L, 0f, 0).effectiveLoopStart());
    }

    @Test
    void cueSanitizedClamps() {
        List<CueClip> many = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            many.add(new CueClip(new AudioSourceRef.Custom(Fixtures.SHA, "n".repeat(100), AudioFormat.WAV, 5, 9, -4L),
                    new ClipRange(-1L, 99L, 500L, 50f, 80)));
        }
        SoundCueProfile cue = new SoundCueProfile("c".repeat(80), many, PlaybackMode.LOOP, 9f, 0.1f, 5f, -1f, 999999,
                9000, 100, AnalogMapping.VOLUME).sanitized();
        assertEquals(48, cue.cueName().length());
        assertEquals(32, cue.clips().size());
        assertEquals(2f, cue.volume());
        assertEquals(0.5f, cue.basePitch());
        assertEquals(0.25f, cue.pitchVariance());
        assertEquals(0f, cue.volumeVariance());
        assertEquals(72000, cue.cooldownTicks());
        assertEquals(9000, cue.minGapTicks());
        assertEquals(9000, cue.maxGapTicks(), "max gap never below min gap");
        AudioSourceRef.Custom src = (AudioSourceRef.Custom) cue.clips().get(0).source();
        assertEquals(64, src.displayName().length());
        assertEquals(8000, src.sampleRate());
        assertEquals(2, src.channels());
        assertEquals(0L, src.totalSamples());
        assertEquals(50, cue.clips().get(0).range().edgeFadeMs());
        assertThrows(UnsupportedOperationException.class, () -> cue.clips().add(cue.clips().get(0)));
    }

    @Test
    void zoneAndBindingSanitizedClamps() {
        AcousticZone z = new AcousticZone(Fixtures.OWNER, Fixtures.OWNER, "n".repeat(40), "l".repeat(90),
                new ZoneShape.Sphere(new Vec3(1e9, 1e9, Double.NaN), 5000f), net.acousticarchitect.core.zone.Channel.SFX,
                500, -5, 99999, true, true, true, -1, net.acousticarchitect.core.zone.SpatialMode.UI_2D, 1000f, true,
                0xFFFF, SoundCueProfile.DEFAULT, new Conditions(TimeOfDay.ANY, Weather.ANY, 40, 40, null, 0, 0),
                new ZoneAcoustics(ReverbPreset.CAVE, 7f))
                .sanitized();
        assertEquals(16, z.ownerName().length());
        assertEquals(48, z.label().length());
        assertEquals(100, z.priority());
        assertEquals(0, z.fadeInMs());
        assertEquals(15000, z.fadeOutMs());
        assertEquals(AcousticZone.ALL_CATEGORIES_MASK, z.silencedCategoriesMask());
        assertEquals(128f, z.attenuationDistance());
        assertEquals(7, z.triggersMask());
        ZoneShape.Sphere s = (ZoneShape.Sphere) z.shape();
        assertEquals(256f, s.radius());
        assertEquals(30_000_000.0, s.center().x);
        assertEquals(2048.0, s.center().y);
        assertEquals(-30_000_000.0, s.center().z);
        assertEquals(15, z.conditions().maxSkyLight());
        assertEquals(ReverbPreset.CAVE, z.acoustics().reverb());
        assertEquals(1f, z.acoustics().reverbMix(), "reverb mix clamped to 1");

        AcousticBinding b = Fixtures.richBinding(Fixtures.allTargets().get(2)).withProximityRadius(1000f)
                .withRouting(net.acousticarchitect.core.zone.Channel.SFX, -4, 0, 77777)
                .withSpatial(net.acousticarchitect.core.zone.SpatialMode.UI_2D, 0.1f).withTriggersMask(-1)
                .withLabel("q".repeat(70)).sanitized();
        assertEquals(64f, b.proximityRadius());
        assertEquals(0, b.priority());
        assertEquals(15000, b.fadeOutMs());
        assertEquals(4f, b.attenuationDistance());
        assertEquals(2047, b.triggersMask());
        assertEquals(48, b.label().length());
        assertEquals(2f, b.withProximityRadius(-3f).sanitized().proximityRadius());
    }

    @Test
    void shapeSanitizedClamps() {
        ZoneShape.Box box = new ZoneShape.Box(new BlockPos(-40_000_000, -9999, 0), new BlockPos(40_000_000, 9999, 5))
                .sanitized();
        assertEquals(-30_000_000, box.minX());
        assertEquals(30_000_000, box.maxX());
        assertEquals(-2048, box.minY());
        assertEquals(2048, box.maxY());
        ZoneShape.Cylinder cyl = new ZoneShape.Cylinder(new Vec3(0, 0, 0), 0f, 90f, 10f).sanitized();
        assertEquals(0.5f, cyl.radius());
        assertEquals(90f, cyl.bottomY());
        assertEquals(90.5f, cyl.topY());
        ZoneShape.Sphere tiny = new ZoneShape.Sphere(new Vec3(0, 0, 0), -3f).sanitized();
        assertEquals(0.5f, tiny.radius());
    }
}
