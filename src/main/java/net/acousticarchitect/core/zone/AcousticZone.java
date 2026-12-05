package net.acousticarchitect.core.zone;

import java.util.Comparator;
import java.util.Objects;
import java.util.UUID;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.sounds.SoundSource;

/** A volume of the world that plays a sound cue, can silence vanilla sound and gives the sounds in it a reverb. */
public record AcousticZone(UUID id, UUID ownerUuid, String ownerName, String label, ZoneShape shape, Channel channel,
                           int priority, int fadeInMs, int fadeOutMs, boolean suppressVanillaMusic,
                           boolean muteVanillaSound, boolean silenceZone, int silencedCategoriesMask,
                           SpatialMode spatialMode, float attenuationDistance, boolean occlusion, int triggersMask,
                           SoundCueProfile cue, Conditions conditions, ZoneAcoustics acoustics,
                           Falloff falloff) {
    public static final int MAX_OWNER_NAME = 16;
    public static final int MAX_LABEL = 48;
    public static final int MAX_FADE_MS = 15000;
    /** Bit mask covering every {@link SoundSource} ordinal. */
    public static final int ALL_CATEGORIES_MASK = (1 << SoundSource.values().length) - 1;
    private static final int ALL_TRIGGERS_MASK = (1 << ZoneTrigger.values().length) - 1;

    /** Higher priority first, then smaller volume first, then id. A single shared instance. */
    public static final Comparator<AcousticZone> PRIORITY_ORDER = AcousticZone::compareByPriority;

    /** A zone with {@link Falloff#LINEAR}. */
    public AcousticZone(UUID id, UUID ownerUuid, String ownerName, String label, ZoneShape shape, Channel channel,
                        int priority, int fadeInMs, int fadeOutMs, boolean suppressVanillaMusic,
                        boolean muteVanillaSound, boolean silenceZone, int silencedCategoriesMask,
                        SpatialMode spatialMode, float attenuationDistance, boolean occlusion, int triggersMask,
                        SoundCueProfile cue, Conditions conditions, ZoneAcoustics acoustics) {
        this(id, ownerUuid, ownerName, label, shape, channel, priority, fadeInMs, fadeOutMs, suppressVanillaMusic,
                muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode, attenuationDistance, occlusion,
                triggersMask, cue, conditions, acoustics, Falloff.LINEAR);
    }

    public AcousticZone {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(ownerUuid, "ownerUuid");
        Objects.requireNonNull(ownerName, "ownerName");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(shape, "shape");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(spatialMode, "spatialMode");
        Objects.requireNonNull(cue, "cue");
        Objects.requireNonNull(conditions, "conditions");
        Objects.requireNonNull(acoustics, "acoustics");
        Objects.requireNonNull(falloff, "falloff");
    }

    private static int compareByPriority(AcousticZone a, AcousticZone b) {
        int c = Integer.compare(b.priority, a.priority);
        if (c != 0) {
            return c;
        }
        c = Long.compare(a.shape.volumeBlocks(), b.shape.volumeBlocks());
        return c != 0 ? c : a.id.compareTo(b.id);
    }

    /** A new music zone with a random id and sensible defaults. */
    public static AcousticZone create(UUID owner, String ownerName, ZoneShape shape) {
        return new AcousticZone(UUID.randomUUID(), owner, ownerName, "Zone", shape, Channel.MUSIC, 50, 1000, 1000,
                true, false, false, 0, SpatialMode.UI_2D, 16f, false, ZoneTrigger.WHILE_INSIDE.bit(),
                SoundCueProfile.DEFAULT, Conditions.ALWAYS, ZoneAcoustics.NONE);
    }

    public boolean hasTrigger(ZoneTrigger trigger) {
        return (triggersMask & trigger.bit()) != 0;
    }

    /** True if this zone only reacts to events or conditions (rather than plainly playing while inside). */
    public boolean isEventDriven() {
        return !conditions.equals(Conditions.ALWAYS) || (triggersMask & ~ZoneTrigger.WHILE_INSIDE.bit()) != 0;
    }

    public AcousticZone withLabel(String v) {
        return new AcousticZone(id, ownerUuid, ownerName, v, shape, channel, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode,
                attenuationDistance, occlusion, triggersMask, cue, conditions, acoustics, falloff);
    }

    public AcousticZone withShape(ZoneShape v) {
        return new AcousticZone(id, ownerUuid, ownerName, label, v, channel, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode,
                attenuationDistance, occlusion, triggersMask, cue, conditions, acoustics, falloff);
    }

    public AcousticZone withChannel(Channel v) {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape, v, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode,
                attenuationDistance, occlusion, triggersMask, cue, conditions, acoustics, falloff);
    }

    public AcousticZone withPriority(int v) {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape, channel, v, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode,
                attenuationDistance, occlusion, triggersMask, cue, conditions, acoustics, falloff);
    }

    public AcousticZone withFades(int fadeIn, int fadeOut) {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape, channel, priority, fadeIn, fadeOut,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode,
                attenuationDistance, occlusion, triggersMask, cue, conditions, acoustics, falloff);
    }

    public AcousticZone withSuppressVanillaMusic(boolean v) {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape, channel, priority, fadeInMs, fadeOutMs, v,
                muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode, attenuationDistance, occlusion,
                triggersMask, cue, conditions, acoustics, falloff);
    }

    public AcousticZone withMuteVanillaSound(boolean v) {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape, channel, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, v, silenceZone, silencedCategoriesMask, spatialMode, attenuationDistance,
                occlusion, triggersMask, cue, conditions, acoustics, falloff);
    }

    public AcousticZone withSilence(boolean silence, int categoriesMask) {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape, channel, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silence, categoriesMask, spatialMode, attenuationDistance,
                occlusion, triggersMask, cue, conditions, acoustics, falloff);
    }

    public AcousticZone withSpatial(SpatialMode mode, float attenuation, boolean occlude) {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape, channel, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, mode, attenuation,
                occlude, triggersMask, cue, conditions, acoustics, falloff);
    }

    public AcousticZone withTriggersMask(int v) {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape, channel, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode,
                attenuationDistance, occlusion, v, cue, conditions, acoustics, falloff);
    }

    public AcousticZone withCue(SoundCueProfile v) {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape, channel, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode,
                attenuationDistance, occlusion, triggersMask, v, conditions, acoustics, falloff);
    }

    public AcousticZone withConditions(Conditions v) {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape, channel, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode,
                attenuationDistance, occlusion, triggersMask, cue, v, acoustics, falloff);
    }

    public AcousticZone withFalloff(Falloff v) {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape, channel, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode,
                attenuationDistance, occlusion, triggersMask, cue, conditions, acoustics, v);
    }

    public AcousticZone withAcoustics(ZoneAcoustics v) {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape, channel, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode,
                attenuationDistance, occlusion, triggersMask, cue, conditions, v, falloff);
    }

    /** Copy with every field clamped to its legal range; call on all client input. */
    public AcousticZone sanitized() {
        return new AcousticZone(id, ownerUuid, CoreCodec.truncate(ownerName, MAX_OWNER_NAME),
                CoreCodec.truncate(label, MAX_LABEL), shape.sanitized(), channel, CoreCodec.clamp(priority, 0, 100),
                CoreCodec.clamp(fadeInMs, 0, MAX_FADE_MS), CoreCodec.clamp(fadeOutMs, 0, MAX_FADE_MS),
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask & ALL_CATEGORIES_MASK,
                spatialMode, CoreCodec.clamp(attenuationDistance, 4f, 128f), occlusion,
                triggersMask & ALL_TRIGGERS_MASK, cue.sanitized(), conditions.sanitized(), acoustics.sanitized(),
                falloff);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(id);
        buf.writeUUID(ownerUuid);
        buf.writeUtf(ownerName, MAX_OWNER_NAME);
        buf.writeUtf(label, MAX_LABEL);
        shape.write(buf);
        CoreCodec.writeEnum(buf, channel);
        buf.writeVarInt(priority);
        buf.writeVarInt(fadeInMs);
        buf.writeVarInt(fadeOutMs);
        buf.writeBoolean(suppressVanillaMusic);
        buf.writeBoolean(muteVanillaSound);
        buf.writeBoolean(silenceZone);
        buf.writeVarInt(silencedCategoriesMask);
        CoreCodec.writeEnum(buf, spatialMode);
        buf.writeFloat(attenuationDistance);
        buf.writeBoolean(occlusion);
        buf.writeVarInt(triggersMask);
        cue.write(buf);
        conditions.write(buf);
        acoustics.write(buf);
        CoreCodec.writeEnum(buf, falloff);
    }

    public static AcousticZone read(FriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        UUID owner = buf.readUUID();
        String ownerName = buf.readUtf(MAX_OWNER_NAME);
        String label = buf.readUtf(MAX_LABEL);
        ZoneShape shape = ZoneShape.read(buf);
        Channel channel = CoreCodec.readEnum(buf, Channel.values());
        int priority = buf.readVarInt();
        int fadeIn = buf.readVarInt();
        int fadeOut = buf.readVarInt();
        boolean suppress = buf.readBoolean();
        boolean mute = buf.readBoolean();
        boolean silence = buf.readBoolean();
        int silencedMask = buf.readVarInt();
        SpatialMode spatial = CoreCodec.readEnum(buf, SpatialMode.values());
        float attenuation = buf.readFloat();
        boolean occlusion = buf.readBoolean();
        int triggers = buf.readVarInt();
        SoundCueProfile cue = SoundCueProfile.read(buf);
        Conditions conditions = Conditions.read(buf);
        ZoneAcoustics acoustics = ZoneAcoustics.read(buf);
        Falloff falloff = CoreCodec.readEnum(buf, Falloff.values());
        return new AcousticZone(id, owner, ownerName, label, shape, channel, priority, fadeIn, fadeOut, suppress,
                mute, silence, silencedMask, spatial, attenuation, occlusion, triggers, cue, conditions, acoustics, falloff);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putUUID("owner", ownerUuid);
        tag.putString("ownerName", ownerName);
        tag.putString("label", label);
        tag.put("shape", shape.save());
        CoreCodec.saveEnum(tag, "channel", channel);
        tag.putInt("priority", priority);
        tag.putInt("fadeIn", fadeInMs);
        tag.putInt("fadeOut", fadeOutMs);
        tag.putBoolean("suppressMusic", suppressVanillaMusic);
        tag.putBoolean("muteVanilla", muteVanillaSound);
        tag.putBoolean("silence", silenceZone);
        tag.putInt("silencedMask", silencedCategoriesMask);
        CoreCodec.saveEnum(tag, "spatial", spatialMode);
        tag.putFloat("attenuation", attenuationDistance);
        tag.putBoolean("occlusion", occlusion);
        tag.putInt("triggers", triggersMask);
        tag.put("cue", cue.save());
        tag.put("conditions", conditions.save());
        tag.put("acoustics", acoustics.save());
        CoreCodec.saveEnum(tag, "falloff", falloff);
        return tag;
    }

    public static AcousticZone load(CompoundTag tag) {
        return new AcousticZone(CoreCodec.loadUuid(tag, "id"), CoreCodec.loadUuid(tag, "owner"),
                tag.getString("ownerName"), tag.getString("label"), ZoneShape.load(tag.getCompound("shape")),
                CoreCodec.loadEnum(tag, "channel", Channel.values()), tag.getInt("priority"), tag.getInt("fadeIn"),
                tag.getInt("fadeOut"), tag.getBoolean("suppressMusic"), tag.getBoolean("muteVanilla"),
                tag.getBoolean("silence"), tag.getInt("silencedMask"),
                CoreCodec.loadEnum(tag, "spatial", SpatialMode.values()), tag.getFloat("attenuation"),
                tag.getBoolean("occlusion"), tag.getInt("triggers"), SoundCueProfile.load(tag.getCompound("cue")),
                Conditions.load(tag.getCompound("conditions")),
                tag.contains("acoustics", Tag.TAG_COMPOUND) ? ZoneAcoustics.load(tag.getCompound("acoustics"))
                        : ZoneAcoustics.NONE,
                Falloff.byName(tag.getString("falloff")));
    }
}
