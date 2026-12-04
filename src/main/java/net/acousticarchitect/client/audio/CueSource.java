package net.acousticarchitect.client.audio;

import java.util.UUID;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.core.zone.ZoneTrigger;

/**
 * What the mixer needs to know about something that makes sound, whether it is a zone or a binding: an immutable
 * snapshot with routing, spatial settings, conditions and the cue. Built once per zone/binding edit and cached by the
 * mixer, so the planner can compare sources by {@link #origin()} identity.
 *
 * @param origin          the {@link AcousticZone} or {@link AcousticBinding} this was made from (identity is compared)
 * @param binding         true for a binding (event driven), false for a zone
 * @param enter           zone has the ON_ENTER trigger
 * @param exit            zone has the ON_EXIT trigger
 * @param whileInside     zone has the WHILE_INSIDE trigger
 * @param centerX         sound position for POSITIONAL_3D zones (centre of the zone's bounds)
 */
public record CueSource(Object origin, UUID id, UUID ownerUuid, String ownerName, String label, boolean binding,
                        Channel channel, int priority, int fadeInMs, int fadeOutMs, boolean suppressVanillaMusic,
                        SpatialMode spatialMode, float attenuationDistance, boolean occlusion, SoundCueProfile cue,
                        Conditions conditions, boolean enter, boolean exit, boolean whileInside, double centerX,
                        double centerY, double centerZ) {

    public static CueSource of(AcousticZone zone) {
        ZoneShape s = zone.shape();
        return new CueSource(zone, zone.id(), zone.ownerUuid(), zone.ownerName(), zone.label(), false, zone.channel(),
                zone.priority(), zone.fadeInMs(), zone.fadeOutMs(),
                zone.channel() == Channel.MUSIC && zone.suppressVanillaMusic(), zone.spatialMode(),
                zone.attenuationDistance(), zone.occlusion() && zone.spatialMode() == SpatialMode.POSITIONAL_3D,
                zone.cue(), zone.conditions(), zone.hasTrigger(ZoneTrigger.ON_ENTER),
                zone.hasTrigger(ZoneTrigger.ON_EXIT), zone.hasTrigger(ZoneTrigger.WHILE_INSIDE),
                (s.minX() + s.maxX() + 1) * 0.5, (s.minY() + s.maxY() + 1) * 0.5, (s.minZ() + s.maxZ() + 1) * 0.5);
    }

    /**
     * True when {@code other} would play exactly what this source plays, so an edit from one to the other need not
     * restart the sound: everything but the origin object (where the reverb lives), the label and the owner's name
     * matches. Only called after an edit replaced the origin, so the record comparisons here are off the hot path.
     */
    public boolean playsLike(CueSource other) {
        return id.equals(other.id) && ownerUuid.equals(other.ownerUuid) && binding == other.binding
                && channel == other.channel && priority == other.priority && fadeInMs == other.fadeInMs
                && fadeOutMs == other.fadeOutMs && suppressVanillaMusic == other.suppressVanillaMusic
                && spatialMode == other.spatialMode
                && Float.compare(attenuationDistance, other.attenuationDistance) == 0
                && occlusion == other.occlusion && cue.equals(other.cue) && conditions.equals(other.conditions)
                && enter == other.enter && exit == other.exit && whileInside == other.whileInside
                && Double.compare(centerX, other.centerX) == 0 && Double.compare(centerY, other.centerY) == 0
                && Double.compare(centerZ, other.centerZ) == 0;
    }

    /** Bindings never suppress vanilla music and have no occlusion; they play where the trigger fired. */
    public static CueSource of(AcousticBinding b) {
        return new CueSource(b, b.id(), b.ownerUuid(), b.ownerName(), b.label(), true, b.channel(), b.priority(),
                b.fadeInMs(), b.fadeOutMs(), false, b.spatialMode(), b.attenuationDistance(), false, b.cue(),
                b.conditions(), false, false, false, 0.0, 0.0, 0.0);
    }
}
