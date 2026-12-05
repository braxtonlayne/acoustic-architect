package net.acousticarchitect.core.binding;

import java.util.Objects;
import java.util.UUID;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.SpatialMode;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

/** Attaches a sound cue to a block or entity event. */
public record AcousticBinding(UUID id, UUID ownerUuid, String ownerName, String label, BindingTarget target,
                              int triggersMask, SoundCueProfile cue, Conditions conditions, Channel channel,
                              int priority, int fadeInMs, int fadeOutMs, SpatialMode spatialMode,
                              float attenuationDistance, boolean muteVanillaSound, float proximityRadius,
                              Directivity directivity, Falloff falloff) {
    private static final int ALL_TRIGGERS_MASK = (1 << BindingTrigger.values().length) - 1;

    /** A binding with no directivity and {@link Falloff#LINEAR}. */
    public AcousticBinding(UUID id, UUID ownerUuid, String ownerName, String label, BindingTarget target,
                           int triggersMask, SoundCueProfile cue, Conditions conditions, Channel channel,
                           int priority, int fadeInMs, int fadeOutMs, SpatialMode spatialMode,
                           float attenuationDistance, boolean muteVanillaSound, float proximityRadius) {
        this(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel, priority, fadeInMs,
                fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius, Directivity.OFF,
                Falloff.LINEAR);
    }

    public AcousticBinding {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(ownerUuid, "ownerUuid");
        Objects.requireNonNull(ownerName, "ownerName");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(cue, "cue");
        Objects.requireNonNull(conditions, "conditions");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(spatialMode, "spatialMode");
        Objects.requireNonNull(directivity, "directivity");
        Objects.requireNonNull(falloff, "falloff");
    }

    /** A new SFX binding with a random id, 3D playback and default cue. */
    public static AcousticBinding create(UUID owner, String ownerName, BindingTarget target, int triggersMask) {
        return new AcousticBinding(UUID.randomUUID(), owner, ownerName, "Binding", target, triggersMask,
                SoundCueProfile.DEFAULT, Conditions.ALWAYS, Channel.SFX, 50, 0, 0, SpatialMode.POSITIONAL_3D, 16f,
                false, 16f);
    }

    public boolean hasTrigger(BindingTrigger trigger) {
        return (triggersMask & trigger.bit()) != 0;
    }

    public AcousticBinding withLabel(String v) {
        return new AcousticBinding(id, ownerUuid, ownerName, v, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius, directivity, falloff);
    }

    public AcousticBinding withTarget(BindingTarget v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, v, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius, directivity, falloff);
    }

    public AcousticBinding withTriggersMask(int v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, v, cue, conditions, channel, priority,
                fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius, directivity, falloff);
    }

    public AcousticBinding withCue(SoundCueProfile v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, v, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius, directivity, falloff);
    }

    public AcousticBinding withConditions(Conditions v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, v, channel, priority,
                fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius, directivity, falloff);
    }

    public AcousticBinding withRouting(Channel ch, int prio, int fadeIn, int fadeOut) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, ch, prio,
                fadeIn, fadeOut, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius, directivity, falloff);
    }

    public AcousticBinding withSpatial(SpatialMode mode, float attenuation) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, mode, attenuation, muteVanillaSound, proximityRadius, directivity, falloff);
    }

    public AcousticBinding withMuteVanillaSound(boolean v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, v, proximityRadius, directivity, falloff);
    }

    public AcousticBinding withProximityRadius(float v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, v, directivity, falloff);
    }

    public AcousticBinding withDirectivity(Directivity v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                v, falloff);
    }

    public AcousticBinding withFalloff(Falloff v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                directivity, v);
    }

    /** Copy with every field clamped to its legal range; call on all client input. */
    public AcousticBinding sanitized() {
        return new AcousticBinding(id, ownerUuid, CoreCodec.truncate(ownerName, AcousticZone.MAX_OWNER_NAME),
                CoreCodec.truncate(label, AcousticZone.MAX_LABEL), target.sanitized(),
                triggersMask & ALL_TRIGGERS_MASK, cue.sanitized(), conditions.sanitized(), channel,
                CoreCodec.clamp(priority, 0, 100), CoreCodec.clamp(fadeInMs, 0, AcousticZone.MAX_FADE_MS),
                CoreCodec.clamp(fadeOutMs, 0, AcousticZone.MAX_FADE_MS), spatialMode,
                CoreCodec.clamp(attenuationDistance, 4f, 128f), muteVanillaSound,
                CoreCodec.clamp(proximityRadius, 2f, 64f), directivity.sanitized(), falloff);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(id);
        buf.writeUUID(ownerUuid);
        buf.writeUtf(ownerName, AcousticZone.MAX_OWNER_NAME);
        buf.writeUtf(label, AcousticZone.MAX_LABEL);
        target.write(buf);
        buf.writeVarInt(triggersMask);
        cue.write(buf);
        conditions.write(buf);
        CoreCodec.writeEnum(buf, channel);
        buf.writeVarInt(priority);
        buf.writeVarInt(fadeInMs);
        buf.writeVarInt(fadeOutMs);
        CoreCodec.writeEnum(buf, spatialMode);
        buf.writeFloat(attenuationDistance);
        buf.writeBoolean(muteVanillaSound);
        buf.writeFloat(proximityRadius);
        directivity.write(buf);
        CoreCodec.writeEnum(buf, falloff);
    }

    public static AcousticBinding read(FriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        UUID owner = buf.readUUID();
        String ownerName = buf.readUtf(AcousticZone.MAX_OWNER_NAME);
        String label = buf.readUtf(AcousticZone.MAX_LABEL);
        BindingTarget target = BindingTarget.read(buf);
        int triggers = buf.readVarInt();
        SoundCueProfile cue = SoundCueProfile.read(buf);
        Conditions conditions = Conditions.read(buf);
        Channel channel = CoreCodec.readEnum(buf, Channel.values());
        int priority = buf.readVarInt();
        int fadeIn = buf.readVarInt();
        int fadeOut = buf.readVarInt();
        SpatialMode spatial = CoreCodec.readEnum(buf, SpatialMode.values());
        float attenuation = buf.readFloat();
        boolean mute = buf.readBoolean();
        float radius = buf.readFloat();
        Directivity directivity = Directivity.read(buf);
        Falloff falloff = CoreCodec.readEnum(buf, Falloff.values());
        return new AcousticBinding(id, owner, ownerName, label, target, triggers, cue, conditions, channel, priority,
                fadeIn, fadeOut, spatial, attenuation, mute, radius, directivity, falloff);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putUUID("owner", ownerUuid);
        tag.putString("ownerName", ownerName);
        tag.putString("label", label);
        tag.put("target", target.save());
        tag.putInt("triggers", triggersMask);
        tag.put("cue", cue.save());
        tag.put("conditions", conditions.save());
        CoreCodec.saveEnum(tag, "channel", channel);
        tag.putInt("priority", priority);
        tag.putInt("fadeIn", fadeInMs);
        tag.putInt("fadeOut", fadeOutMs);
        CoreCodec.saveEnum(tag, "spatial", spatialMode);
        tag.putFloat("attenuation", attenuationDistance);
        tag.putBoolean("muteVanilla", muteVanillaSound);
        tag.putFloat("radius", proximityRadius);
        if (!directivity.equals(Directivity.OFF)) {
            tag.put("directivity", directivity.save());
        }
        CoreCodec.saveEnum(tag, "falloff", falloff);
        return tag;
    }

    public static AcousticBinding load(CompoundTag tag) {
        return new AcousticBinding(CoreCodec.loadUuid(tag, "id"), CoreCodec.loadUuid(tag, "owner"),
                tag.getString("ownerName"), tag.getString("label"), BindingTarget.load(tag.getCompound("target")),
                tag.getInt("triggers"), SoundCueProfile.load(tag.getCompound("cue")),
                Conditions.load(tag.getCompound("conditions")), CoreCodec.loadEnum(tag, "channel", Channel.values()),
                tag.getInt("priority"), tag.getInt("fadeIn"), tag.getInt("fadeOut"),
                CoreCodec.loadEnum(tag, "spatial", SpatialMode.values()), tag.getFloat("attenuation"),
                tag.getBoolean("muteVanilla"), tag.getFloat("radius"),
                tag.contains("directivity", Tag.TAG_COMPOUND) ? Directivity.load(tag.getCompound("directivity"))
                        : Directivity.OFF,
                Falloff.byName(tag.getString("falloff")));
    }
}
