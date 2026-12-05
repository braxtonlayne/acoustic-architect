package net.acousticarchitect.core;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.acousticarchitect.core.access.Editor;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.LayerRule;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.cue.Tempo;
import net.acousticarchitect.core.cue.TimeOfDay;
import net.acousticarchitect.core.cue.Weather;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.spatial.PathPoint;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.Echo;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.core.zone.ToneFilter;
import net.acousticarchitect.core.zone.ZoneAcoustics;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.core.zone.ZoneTrigger;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Shared test data builders. */
public final class Fixtures {
    public static final UUID OWNER = new UUID(1L, 2L);
    public static final String SHA = "0123456789abcdef".repeat(4);

    private Fixtures() {
    }

    public static SoundCueProfile richCue() {
        List<CueClip> clips = new ArrayList<>();
        clips.add(new CueClip(new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:sounds/music/game/calm1.ogg")),
                ClipRange.FULL));
        clips.add(new CueClip(new AudioSourceRef.Custom(SHA, "My Song", AudioFormat.OGG, 44100, 2, 441000L),
                new ClipRange(100L, 400000L, 5000L, -3.5f, 5)));
        clips.add(new CueClip(new AudioSourceRef.Custom("f".repeat(64), "Beep", AudioFormat.WAV, 22050, 1, 8000L),
                ClipRange.FULL, LayerRule.NIGHT, 140));
        return new SoundCueProfile("Rich cue", clips, PlaybackMode.SHUFFLE_PLAYLIST, 1.5f, 0.8f, 0.1f, 0.05f, 200,
                20, 400, AnalogMapping.PITCH, 12.5f, new Tempo(128f, 3, Tempo.Quantize.BEAT), 0.75f);
    }

    public static Conditions richConditions() {
        return new Conditions(TimeOfDay.NIGHT, Weather.RAIN, 7, 3, CoreCodec.parseId("minecraft:the_nether"), -10,
                200, List.of("minecraft:plains", "#minecraft:is_forest"));
    }

    public static List<ZoneShape> allShapes() {
        long[] bits = new long[1];
        bits[0] = 0b1011L;
        return List.of(new ZoneShape.Box(new BlockPos(10, 64, -20), new BlockPos(-5, 70, 3)),
                new ZoneShape.Sphere(new Vec3(1.5, 65.25, -300.75), 12.5f),
                new ZoneShape.Cylinder(new Vec3(-40.5, 0, 17.5), 9f, 60f, 80.5f),
                new ZoneShape.FloodRoom(new BlockPos(2, 4, 6), 1, 3, 5, 2, 2, 2, bits, 3));
    }

    public static AcousticZone richZone(ZoneShape shape) {
        return AcousticZone.create(OWNER, "Steve", shape).withLabel("Cave").withChannel(Channel.AMBIENT)
                .withPriority(77).withFades(250, 9000).withSuppressVanillaMusic(false).withMuteVanillaSound(true)
                .withSilence(true, 0b1010).withSpatial(SpatialMode.POSITIONAL_3D, 48f, true)
                .withTriggersMask(ZoneTrigger.ON_ENTER.bit() | ZoneTrigger.WHILE_INSIDE.bit()).withCue(richCue())
                .withConditions(richConditions()).withAcoustics(new ZoneAcoustics(ReverbPreset.CAVE, 0.65f,
                        new Echo(0.15f, 0.2f, 0.4f, 0.3f, 0.5f, 0.25f), ToneFilter.MUFFLED, 0.6f)).withFalloff(Falloff.SMOOTH).withMotion(richMotion()).withDoppler(1.5f)
                .withGroup("crypt_lights").withSyncedStart(true).withSyncAnchorTick(123_456L).withEditors(richEditors());
    }

    public static MotionPath richMotion() {
        return new MotionPath(List.of(new PathPoint(0f, 1f, 0f), new PathPoint(4.5f, 1f, 0f),
                new PathPoint(4.5f, 3f, -2.25f)), 3.5f, MotionPath.Mode.PING_PONG);
    }

    public static List<Editor> richEditors() {
        return List.of(new Editor(new UUID(3L, 4L), "Ann"), new Editor(new UUID(5L, 6L), "Bo"));
    }

    public static List<BindingTarget> allTargets() {
        return List.of(new BindingTarget.Block(BlockPos.asLong(-100, 70, 55)), new BindingTarget.Entity(new UUID(9, 8)),
                new BindingTarget.EntityRule(CoreCodec.parseId("minecraft:zombie"), "Bob"),
                new BindingTarget.EntityRule(CoreCodec.parseId("minecraft:wither"), null),
                new BindingTarget.EntityRule(null, "Named"));
    }

    public static AcousticBinding richBinding(BindingTarget target) {
        return AcousticBinding.create(OWNER, "Alex", target,
                BindingTrigger.BLOCK_OPEN.bit() | BindingTrigger.REDSTONE_ANALOG.bit()).withLabel("Door").withCue(richCue())
                .withConditions(richConditions()).withRouting(Channel.MUSIC, 12, 100, 200)
                .withSpatial(SpatialMode.UI_2D, 32f).withMuteVanillaSound(true).withProximityRadius(24f)
                .withDirectivity(new Directivity(true, false, 45f, -20f, 60f, 140f, 0.25f)).withFalloff(Falloff.FLAT)
                .withMotion(richMotion()).withDoppler(0.5f).withGroup("doors").withEditors(richEditors());
    }

    public static <T> T wireRoundTrip(T value, BiConsumer<T, FriendlyByteBuf> writer,
                                      Function<FriendlyByteBuf, T> reader) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        writer.accept(value, buf);
        T out = reader.apply(buf);
        if (buf.readableBytes() != 0) {
            throw new AssertionError("Unread bytes: " + buf.readableBytes());
        }
        return out;
    }
}
