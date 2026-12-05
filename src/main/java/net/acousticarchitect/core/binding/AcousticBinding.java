package net.acousticarchitect.core.binding;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.access.Editor;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.SpatialMode;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Attaches a sound cue to a block, an entity or a world event.
 *
 * @param motion  route the sound travels, relative to the anchor (block binding: the block position; entity binding:
 *                the entity position; world binding: where the event happened); {@link MotionPath#NONE} = stationary
 * @param doppler Doppler factor, {@code 0} (off) .. {@link AcousticZone#MAX_DOPPLER}; 1 is physical
 * @param group   named group ({@code ""} = none); see {@link GroupState}
 * @param editors players the owner lets edit this binding (at most {@link Editor#MAX_EDITORS})
 */
public record AcousticBinding(UUID id, UUID ownerUuid, String ownerName, String label, BindingTarget target,
                              int triggersMask, SoundCueProfile cue, Conditions conditions, Channel channel,
                              int priority, int fadeInMs, int fadeOutMs, SpatialMode spatialMode,
                              float attenuationDistance, boolean muteVanillaSound, float proximityRadius,
                              Directivity directivity, Falloff falloff, MotionPath motion, float doppler,
                              String group, List<Editor> editors) {
    private static final int ALL_TRIGGERS_MASK = (1 << BindingTrigger.values().length) - 1;

    /** A binding with the wave-I fields and no wave-J data (stationary, no Doppler, no group, no editors). */
    public AcousticBinding(UUID id, UUID ownerUuid, String ownerName, String label, BindingTarget target,
                           int triggersMask, SoundCueProfile cue, Conditions conditions, Channel channel,
                           int priority, int fadeInMs, int fadeOutMs, SpatialMode spatialMode,
                           float attenuationDistance, boolean muteVanillaSound, float proximityRadius,
                           Directivity directivity, Falloff falloff) {
        this(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel, priority, fadeInMs,
                fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius, directivity, falloff,
                MotionPath.NONE, 0f, "", List.of());
    }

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
        Objects.requireNonNull(motion, "motion");
        Objects.requireNonNull(group, "group");
        editors = List.copyOf(editors);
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

    /** True if {@code player} owns this binding or is one of its editors. Allocation-free. */
    public boolean isOwnerOrEditor(UUID player) {
        return ownerUuid.equals(player) || Editor.contains(editors, player);
    }

    public AcousticBinding withLabel(String v) {
        return new AcousticBinding(id, ownerUuid, ownerName, v, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                directivity, falloff, motion, doppler, group, editors);
    }

    public AcousticBinding withTarget(BindingTarget v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, v, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                directivity, falloff, motion, doppler, group, editors);
    }

    public AcousticBinding withTriggersMask(int v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, v, cue, conditions, channel, priority,
                fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                directivity, falloff, motion, doppler, group, editors);
    }

    public AcousticBinding withCue(SoundCueProfile v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, v, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                directivity, falloff, motion, doppler, group, editors);
    }

    public AcousticBinding withConditions(Conditions v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, v, channel, priority,
                fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                directivity, falloff, motion, doppler, group, editors);
    }

    public AcousticBinding withRouting(Channel ch, int prio, int fadeIn, int fadeOut) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, ch, prio,
                fadeIn, fadeOut, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius, directivity,
                falloff, motion, doppler, group, editors);
    }

    public AcousticBinding withSpatial(SpatialMode mode, float attenuation) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, mode, attenuation, muteVanillaSound, proximityRadius, directivity,
                falloff, motion, doppler, group, editors);
    }

    public AcousticBinding withMuteVanillaSound(boolean v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, v, proximityRadius, directivity,
                falloff, motion, doppler, group, editors);
    }

    public AcousticBinding withProximityRadius(float v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, v, directivity,
                falloff, motion, doppler, group, editors);
    }

    public AcousticBinding withDirectivity(Directivity v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                v, falloff, motion, doppler, group, editors);
    }

    public AcousticBinding withFalloff(Falloff v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                directivity, v, motion, doppler, group, editors);
    }

    public AcousticBinding withOwner(UUID owner, String name) {
        return new AcousticBinding(id, owner, name, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                directivity, falloff, motion, doppler, group, editors);
    }

    public AcousticBinding withMotion(MotionPath v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                directivity, falloff, v, doppler, group, editors);
    }

    public AcousticBinding withDoppler(float v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                directivity, falloff, motion, v, group, editors);
    }

    public AcousticBinding withGroup(String v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                directivity, falloff, motion, doppler, v, editors);
    }

    public AcousticBinding withEditors(List<Editor> v) {
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, cue, conditions, channel,
                priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound, proximityRadius,
                directivity, falloff, motion, doppler, group, v);
    }

    /**
     * Copy with every field clamped to its legal range; call on all client input. World event triggers are kept only
     * on world targets, and world targets keep nothing else (the server further narrows block and entity targets to
     * their own triggers with {@link BindingTrigger#maskFor}), and a world target's advancement filter is cleared unless the binding has
     * {@link BindingTrigger#ADVANCEMENT_EARNED}.
     */
    public AcousticBinding sanitized() {
        BindingTarget t = target.sanitized();
        int triggers = triggersMask & ALL_TRIGGERS_MASK
                & (t instanceof BindingTarget.World ? BindingTrigger.WORLD_MASK : ~BindingTrigger.WORLD_MASK);
        if (t instanceof BindingTarget.World world && (triggers & BindingTrigger.ADVANCEMENT_EARNED.bit()) == 0) {
            t = world.withoutAdvancement();
        }
        return new AcousticBinding(id, ownerUuid, CoreCodec.truncate(ownerName, AcousticZone.MAX_OWNER_NAME),
                CoreCodec.truncate(label, AcousticZone.MAX_LABEL), t, triggers, cue.sanitized(),
                conditions.sanitized(), channel, CoreCodec.clamp(priority, 0, 100),
                CoreCodec.clamp(fadeInMs, 0, AcousticZone.MAX_FADE_MS),
                CoreCodec.clamp(fadeOutMs, 0, AcousticZone.MAX_FADE_MS), spatialMode,
                CoreCodec.clamp(attenuationDistance, 4f, 128f), muteVanillaSound,
                CoreCodec.clamp(proximityRadius, 2f, 64f), directivity.sanitized(), falloff, motion.sanitized(),
                CoreCodec.clamp(doppler, 0f, AcousticZone.MAX_DOPPLER), GroupState.sanitizeName(group),
                Editor.sanitizeList(editors));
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
        motion.write(buf);
        buf.writeFloat(doppler);
        buf.writeUtf(group, GroupState.MAX_NAME);
        Editor.writeList(buf, editors);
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
        MotionPath motion = MotionPath.read(buf);
        float doppler = buf.readFloat();
        String group = buf.readUtf(GroupState.MAX_NAME);
        return new AcousticBinding(id, owner, ownerName, label, target, triggers, cue, conditions, channel, priority,
                fadeIn, fadeOut, spatial, attenuation, mute, radius, directivity, falloff, motion, doppler, group,
                Editor.readList(buf));
    }

    /** The wave-J keys ({@code motion}, {@code doppler}, {@code group}, {@code editors}) are written only when set. */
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
        if (!motion.equals(MotionPath.NONE)) {
            tag.put("motion", motion.save());
        }
        if (doppler != 0f) {
            tag.putFloat("doppler", doppler);
        }
        if (!group.isEmpty()) {
            tag.putString("group", group);
        }
        if (!editors.isEmpty()) {
            tag.put("editors", Editor.saveList(editors));
        }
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
                Falloff.byName(tag.getString("falloff")),
                tag.contains("motion", Tag.TAG_COMPOUND) ? MotionPath.load(tag.getCompound("motion"))
                        : MotionPath.NONE,
                tag.getFloat("doppler"), tag.getString("group"), Editor.loadList(tag, "editors"));
    }
}
