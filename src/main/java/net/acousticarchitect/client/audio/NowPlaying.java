package net.acousticarchitect.client.audio;

import java.util.UUID;
import net.acousticarchitect.core.zone.Channel;

/**
 * One row of the Studio's "Now Playing Custom Audio" drawer: a snapshot of a sound that is playing.
 *
 * @param sourceId  id of the zone or binding that started it (the id the mute buttons act on)
 * @param label     zone/binding label
 * @param ownerName creator's name
 * @param ownerUuid creator's UUID (what [Mute This Creator] blocks)
 * @param channel   MUSIC, AMBIENT or SFX
 * @param distance  blocks from the camera to the sound (0 for non-positional sounds)
 * @param cueName   the cue profile's name
 * @param binding   true for a binding, false for a zone
 * @param fadingOut true while it is fading out
 */
public record NowPlaying(UUID sourceId, String label, String ownerName, UUID ownerUuid, Channel channel,
                         double distance, String cueName, boolean binding, boolean fadingOut) {
}
