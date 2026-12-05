package net.acousticarchitect.core.cue;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * What to play and how: clips, playback mode, volume/pitch and timing modifiers.
 *
 * @param chance probability {@code 0..1} that a trigger actually plays (default 1 = always). It is rolled once per
 *               fire of a binding, once per ON_ENTER/ON_EXIT sting of a zone, and once per voice of the gaps of
 *               SHUFFLE_PLAYLIST and SCATTER (a failed roll skips that voice and waits for the next gap). Continuous
 *               LOOP and LAYERED playback ignores it. See {@link #passesChance(float)}.
 */
public record SoundCueProfile(String cueName, List<CueClip> clips, PlaybackMode mode, float volume, float basePitch,
                              float pitchVariance, float volumeVariance, int cooldownTicks, int minGapTicks,
                              int maxGapTicks, AnalogMapping analogMapping, float scatterRadius,
                              Tempo tempo, float chance) {
    public static final int MAX_NAME = 48;
    public static final int MAX_CLIPS = 32;
    public static final int MAX_COOLDOWN_TICKS = 72000;
    public static final int MAX_GAP_TICKS = 12000;
    /**
     * Most stems a {@link PlaybackMode#LAYERED} cue keeps: all of them stream at once, and the client has only ~8
     * streaming channels (the mixer keeps at most 4 for itself), so extra clips are dropped by {@link #sanitized()}.
     */
    public static final int MAX_LAYERS = 4;
    public static final float MIN_SCATTER_RADIUS = 0.5f;
    public static final float MAX_SCATTER_RADIUS = 64f;
    public static final float DEFAULT_SCATTER_RADIUS = 8f;

    /** Always play: {@link #chance()} default. */
    public static final float ALWAYS = 1f;

    /** One vanilla harp note, one shot, unmodified. */
    public static final SoundCueProfile DEFAULT = new SoundCueProfile("Default",
            List.of(new CueClip(new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:block.note_block.harp")),
                    ClipRange.FULL)),
            PlaybackMode.ONE_SHOT, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);

    /** A cue with the default scatter radius and no tempo. */
    public SoundCueProfile(String cueName, List<CueClip> clips, PlaybackMode mode, float volume, float basePitch,
                           float pitchVariance, float volumeVariance, int cooldownTicks, int minGapTicks,
                           int maxGapTicks, AnalogMapping analogMapping) {
        this(cueName, clips, mode, volume, basePitch, pitchVariance, volumeVariance, cooldownTicks, minGapTicks,
                maxGapTicks, analogMapping, DEFAULT_SCATTER_RADIUS, Tempo.OFF, ALWAYS);
    }

    /** A cue that always plays (chance 1). */
    public SoundCueProfile(String cueName, List<CueClip> clips, PlaybackMode mode, float volume, float basePitch,
                           float pitchVariance, float volumeVariance, int cooldownTicks, int minGapTicks,
                           int maxGapTicks, AnalogMapping analogMapping, float scatterRadius, Tempo tempo) {
        this(cueName, clips, mode, volume, basePitch, pitchVariance, volumeVariance, cooldownTicks, minGapTicks,
                maxGapTicks, analogMapping, scatterRadius, tempo, ALWAYS);
    }

    public SoundCueProfile {
        Objects.requireNonNull(cueName, "cueName");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(analogMapping, "analogMapping");
        Objects.requireNonNull(tempo, "tempo");
        clips = List.copyOf(clips);
        if (clips.isEmpty()) {
            throw new IllegalArgumentException("A cue needs at least one clip");
        }
    }

    public SoundCueProfile sanitized() {
        int n = Math.min(clips.size(), mode == PlaybackMode.LAYERED ? MAX_LAYERS : MAX_CLIPS);
        List<CueClip> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            out.add(clips.get(i).sanitized());
        }
        int minGap = CoreCodec.clamp(minGapTicks, 0, MAX_GAP_TICKS);
        int maxGap = Math.max(minGap, CoreCodec.clamp(maxGapTicks, 0, MAX_GAP_TICKS));
        return new SoundCueProfile(CoreCodec.truncate(cueName, MAX_NAME), out, mode,
                CoreCodec.clamp(volume, 0f, 2f), CoreCodec.clamp(basePitch, 0.5f, 2f),
                CoreCodec.clamp(pitchVariance, 0f, 0.25f), CoreCodec.clamp(volumeVariance, 0f, 0.25f),
                CoreCodec.clamp(cooldownTicks, 0, MAX_COOLDOWN_TICKS), minGap, maxGap, analogMapping,
                CoreCodec.clamp(scatterRadius, MIN_SCATTER_RADIUS, MAX_SCATTER_RADIUS), tempo.sanitized(),
                Float.isNaN(chance) ? ALWAYS : CoreCodec.clamp(chance, 0f, 1f));
    }

    /**
     * True if a trigger with this random {@code roll} in {@code [0, 1)} plays: always at chance 1, never at 0.
     * Allocation-free.
     */
    public boolean passesChance(float roll) {
        return chance >= 1f || roll < chance;
    }

    /** True when the chance can skip a trigger. */
    public boolean isChancy() {
        return chance < 1f;
    }

    public SoundCueProfile withChance(float v) {
        return new SoundCueProfile(cueName, clips, mode, volume, basePitch, pitchVariance, volumeVariance,
                cooldownTicks, minGapTicks, maxGapTicks, analogMapping, scatterRadius, tempo, v);
    }

    public SoundCueProfile withClips(List<CueClip> v) {
        return new SoundCueProfile(cueName, v, mode, volume, basePitch, pitchVariance, volumeVariance,
                cooldownTicks, minGapTicks, maxGapTicks, analogMapping, scatterRadius, tempo, chance);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(cueName, MAX_NAME);
        buf.writeVarInt(clips.size());
        for (int i = 0; i < clips.size(); i++) {
            clips.get(i).write(buf);
        }
        CoreCodec.writeEnum(buf, mode);
        buf.writeFloat(volume);
        buf.writeFloat(basePitch);
        buf.writeFloat(pitchVariance);
        buf.writeFloat(volumeVariance);
        buf.writeVarInt(cooldownTicks);
        buf.writeVarInt(minGapTicks);
        buf.writeVarInt(maxGapTicks);
        CoreCodec.writeEnum(buf, analogMapping);
        buf.writeFloat(scatterRadius);
        tempo.write(buf);
        buf.writeFloat(chance);
    }

    public static SoundCueProfile read(FriendlyByteBuf buf) {
        String name = buf.readUtf(MAX_NAME);
        int count = CoreCodec.readCount(buf, 1, MAX_CLIPS);
        List<CueClip> clips = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            clips.add(CueClip.read(buf));
        }
        PlaybackMode mode = CoreCodec.readEnum(buf, PlaybackMode.values());
        float volume = buf.readFloat();
        float pitch = buf.readFloat();
        float pitchVar = buf.readFloat();
        float volVar = buf.readFloat();
        int cooldown = buf.readVarInt();
        int minGap = buf.readVarInt();
        int maxGap = buf.readVarInt();
        AnalogMapping analog = CoreCodec.readEnum(buf, AnalogMapping.values());
        float scatter = buf.readFloat();
        Tempo tempo = Tempo.read(buf);
        float chance = buf.readFloat();
        return new SoundCueProfile(name, clips, mode, volume, pitch, pitchVar, volVar, cooldown, minGap, maxGap,
                analog, scatter, tempo, chance);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("name", cueName);
        ListTag list = new ListTag();
        for (int i = 0; i < clips.size(); i++) {
            list.add(clips.get(i).save());
        }
        tag.put("clips", list);
        CoreCodec.saveEnum(tag, "mode", mode);
        tag.putFloat("volume", volume);
        tag.putFloat("pitch", basePitch);
        tag.putFloat("pitchVar", pitchVariance);
        tag.putFloat("volumeVar", volumeVariance);
        tag.putInt("cooldown", cooldownTicks);
        tag.putInt("minGap", minGapTicks);
        tag.putInt("maxGap", maxGapTicks);
        CoreCodec.saveEnum(tag, "analog", analogMapping);
        tag.putFloat("scatterRadius", scatterRadius);
        if (!tempo.isOff()) {
            tag.put("tempo", tempo.save());
        }
        if (chance != ALWAYS) {
            tag.putFloat("chance", chance);
        }
        return tag;
    }

    public static SoundCueProfile load(CompoundTag tag) {
        ListTag list = tag.getList("clips", Tag.TAG_COMPOUND);
        if (list.isEmpty() || list.size() > MAX_CLIPS) {
            throw new IllegalArgumentException("Cue clip count " + list.size() + " out of range 1.." + MAX_CLIPS);
        }
        List<CueClip> clips = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            clips.add(CueClip.load(list.getCompound(i)));
        }
        return new SoundCueProfile(tag.getString("name"), clips, CoreCodec.loadEnum(tag, "mode", PlaybackMode.values()),
                tag.getFloat("volume"), tag.getFloat("pitch"), tag.getFloat("pitchVar"), tag.getFloat("volumeVar"),
                tag.getInt("cooldown"), tag.getInt("minGap"), tag.getInt("maxGap"),
                CoreCodec.loadEnum(tag, "analog", AnalogMapping.values()),
                tag.contains("scatterRadius") ? tag.getFloat("scatterRadius") : DEFAULT_SCATTER_RADIUS,
                tag.contains("tempo", Tag.TAG_COMPOUND) ? Tempo.load(tag.getCompound("tempo")) : Tempo.OFF,
                tag.contains("chance") ? tag.getFloat("chance") : ALWAYS);
    }
}
