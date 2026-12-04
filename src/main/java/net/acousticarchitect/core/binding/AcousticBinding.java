package net.acousticarchitect.core.binding;

import java.util.Objects;
import java.util.UUID;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.SpatialMode;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** Attaches a sound cue to a block or entity event. */
public record AcousticBinding(UUID id, UUID ownerUuid, String ownerName, String label, BindingTarget target,
                              int triggersMask, SoundCueProfile cue, Conditions conditions, Channel channel,
                              int priority, int fadeInMs, int fadeOutMs, SpatialMode spatialMode,
                              float attenuationDistance, boolean muteVanillaSound, float proximityRadius) {
    private static final int ALL_TRIGGERS_MASK = (1 << BindingTrigger.values().length) - 1;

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
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius);
    }

    public AcousticBinding withTarget(BindingTarget v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, v, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius);
    }

    public AcousticBinding withTriggersMask(int v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, v, cue, conditions, channel, priority,
                fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius);
    }

    public AcousticBinding withCue(SoundCueProfile v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, v, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius);
    }

    public AcousticBinding withConditions(Conditions v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, v, channel, priority,
                fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius);
    }

    public AcousticBinding withRouting(Channel ch, int prio, int fadeIn, int fadeOut) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, ch, prio,
                fadeIn, fadeOut, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius);
    }

    public AcousticBinding withSpatial(SpatialMode mode, float attenuation) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, mode, attenuation, muteVanillaSound, proximityRadius);
    }

    public AcousticBinding withMuteVanillaSound(boolean v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, v, proximityRadius);
    }

    public AcousticBinding withProximityRadius(float v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, v);
    }

    /** Copy with every field clamped to its legal range; call on all client input. */
    public AcousticBinding sanitized() {
        return new AcousticBinding(id, ownerUuid, CoreCodec.truncate(ownerName, AcousticZone.MAX_OWNER_NAME),
                CoreCodec.truncate(label, AcousticZone.MAX_LABEL), target.sanitized(),
                triggersMask & ALL_TRIGGERS_MASK, cue.sanitized(), conditions.sanitized(), channel,
                CoreCodec.clamp(priority, 0, 100), CoreCodec.clamp(fadeInMs, 0, AcousticZone.MAX_FADE_MS),
                CoreCodec.clamp(fadeOutMs, 0, AcousticZone.MAX_FADE_MS), spatialMode,
                CoreCodec.clamp(attenuationDistance, 4f, 128f), muteVanillaSound,
                CoreCodec.clamp(proximityRadius, 2f, 64f));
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
        return new AcousticBinding(id, owner, ownerName, label, target, triggers, cue, conditions, channel, priority,
                fadeIn, fadeOut, spatial, attenuation, mute, radius);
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
        return tag;
    }

    public static AcousticBinding load(CompoundTag tag) {
        return new AcousticBinding(CoreCodec.loadUuid(tag, "id"), CoreCodec.loadUuid(tag, "owner"),
                tag.getString("ownerName"), tag.getString("label"), BindingTarget.load(tag.getCompound("target")),
                tag.getInt("triggers"), SoundCueProfile.load(tag.getCompound("cue")),
                Conditions.load(tag.getCompound("conditions")), CoreCodec.loadEnum(tag, "channel", Channel.values()),
                tag.getInt("priority"), tag.getInt("fadeIn"), tag.getInt("fadeOut"),
                CoreCodec.loadEnum(tag, "spatial", SpatialMode.values()), tag.getFloat("attenuation"),
                tag.getBoolean("muteVanilla"), tag.getFloat("radius"));
    }
}
