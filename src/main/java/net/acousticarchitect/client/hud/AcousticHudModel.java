package net.acousticarchitect.client.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.ShapeType;

/**
 * The acoustic debug panel's text, with no Minecraft or OpenAL in it: plain data in, lines out. The client adapter
 * ({@link AcousticDebugHud}) collects the data and supplies translated strings through {@link Text}; it only calls
 * {@link #build} when {@link #mix} over the same inputs changes, so steady frames reuse the cached lines.
 *
 * <p>Layout: a title, then one block per channel in the order MUSIC, AMBIENT, SFX. Each block lists the zones the
 * camera is inside of on that channel (best priority first) with the audible one marked, then what is playing on
 * that channel with its volume.
 */
public final class AcousticHudModel {
    /** Starting value for {@link #mix}. */
    public static final long SEED = 0x6A09E667F3BCC908L;

    private static final Channel[] CHANNELS = Channel.values();

    private AcousticHudModel() {
    }

    /** Translated strings. The client implementation uses lang keys; tests use plain text. */
    public interface Text {
        String title();

        /** Header for a channel block, e.g. "Music:". */
        String channelHeader(Channel channel);

        String noZones();

        /** A zone row. {@code winner} is true when that zone's sound is the one audible on its channel. */
        String zoneLine(String label, int priority, String shape, boolean winner);

        String nothingPlaying();

        /** A playing sound row; {@code fading} is true while it fades out. */
        String playingLine(String cueName, String clipName, int volumePercent, boolean fading);

        String shape(ShapeType type);
    }

    /** A zone the camera is inside of. {@code id} is the zone's id (what a playing sound reports as its source). */
    public record ZoneEntry(UUID id, String label, int priority, ShapeType shape, Channel channel) {
    }

    /** A sound the sound engine holds. {@code fading} sounds are on their way out and do not win the channel. */
    public record PlayingEntry(UUID sourceId, Channel channel, String cueName, String clipName, float volume,
                               boolean fading) {
    }

    /** Volume as shown: 0 to 100 percent, rounded. */
    public static int volumePercent(float volume) {
        return Math.round(volume * 100f);
    }

    /**
     * Builds the panel lines. Zones are sorted by priority (highest first), then label. A zone is marked as the winner
     * when a non-fading sound with its id is playing on its channel.
     */
    public static List<String> build(List<ZoneEntry> zones, List<PlayingEntry> playing, Text text) {
        List<String> out = new ArrayList<>();
        out.add(text.title());
        List<ZoneEntry> sorted = new ArrayList<>(zones);
        sorted.sort((a, b) -> {
            int byPriority = Integer.compare(b.priority(), a.priority());
            return byPriority != 0 ? byPriority : a.label().compareTo(b.label());
        });
        for (Channel channel : CHANNELS) {
            out.add(text.channelHeader(channel));
            boolean anyZone = false;
            for (ZoneEntry zone : sorted) {
                if (zone.channel() != channel) {
                    continue;
                }
                anyZone = true;
                boolean winner = isAudible(zone.id(), channel, playing);
                out.add(text.zoneLine(zone.label(), zone.priority(), text.shape(zone.shape()), winner));
            }
            if (!anyZone) {
                out.add(text.noZones());
            }
            boolean anyPlaying = false;
            for (PlayingEntry p : playing) {
                if (p.channel() != channel) {
                    continue;
                }
                anyPlaying = true;
                out.add(text.playingLine(p.cueName(), p.clipName(), volumePercent(p.volume()), p.fading()));
            }
            if (!anyPlaying) {
                out.add(text.nothingPlaying());
            }
        }
        return out;
    }

    private static boolean isAudible(UUID sourceId, Channel channel, List<PlayingEntry> playing) {
        for (PlayingEntry p : playing) {
            if (!p.fading() && p.channel() == channel && p.sourceId().equals(sourceId)) {
                return true;
            }
        }
        return false;
    }

    /** Folds one value into a running fingerprint. Allocation-free; the adapter calls it for every input it reads. */
    public static long mix(long hash, long value) {
        long h = (hash ^ value) * 0x9E3779B97F4A7C15L;
        return h ^ (h >>> 29);
    }
}
