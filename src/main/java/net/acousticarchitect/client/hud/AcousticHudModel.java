package net.acousticarchitect.client.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.client.audio.ZoneFxRouting;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.ShapeType;
import net.acousticarchitect.core.zone.ToneFilter;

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

        /** An indented line under a zone or a playing sound with a non-default falloff. Default: no line. */
        default String falloffLine(Falloff falloff) {
            return "";
        }

        /** An indented line under a sound with an active cone. Default: no line. */
        default String coneLine(Directivity cone) {
            return "";
        }

        /**
         * An indented line under an occluded sound: {@code pathBlocks} is 0 when it is heard straight through the wall
         * ("direct") or the length of the way around the corner. Default: no line.
         */
        default String routeLine(int pathBlocks) {
            return "";
        }

        /** An indented line under a sound routed to a zone echo. Default: no line. */
        default String echoLine(int delayMs, int feedbackPercent, int mixPercent) {
            return "";
        }

        /** An indented line under a sound routed to a zone tone filter. Default: no line. */
        default String filterLine(ToneFilter filter, int amountPercent) {
            return "";
        }

        /**
         * An indented line under a moving or Doppler sound: route speed and mode (speed 0 and a null mode when it only
         * has Doppler), the Doppler factor (0 = off) and the current pitch shift in percent. Default: no line.
         */
        default String motionLine(float speed, @Nullable MotionPath.Mode mode, float doppler, int pitchPercent) {
            return "";
        }
    }

    /**
     * Wave J state of a playing sound for the panel: {@code speed}/{@code mode} of its route ({@code mode} null when it
     * does not move), its Doppler factor and the pitch multiplier the shift gives now.
     */
    public record MotionInfo(float speed, @Nullable MotionPath.Mode mode, float doppler, float pitch) {
        /** Neither moving nor Doppler: no line. */
        public static final MotionInfo NONE = new MotionInfo(0f, null, 0f, 1f);

        public boolean shown() {
            return mode != null || doppler > 0f;
        }

        /** Pitch shift as shown and fingerprinted: percent, rounded (100 = no shift). */
        public int pitchPercent() {
            return Math.round(pitch * 100f);
        }
    }

    /** A zone the camera is inside of. {@code id} is the zone's id (what a playing sound reports as its source). */
    public record ZoneEntry(UUID id, String label, int priority, ShapeType shape, Channel channel, Falloff falloff) {
        public ZoneEntry(UUID id, String label, int priority, ShapeType shape, Channel channel) {
            this(id, label, priority, shape, channel, Falloff.LINEAR);
        }
    }

    /**
     * A sound the sound engine holds. {@code fading} sounds are on their way out and do not win the channel.
     * {@code route} is -1 when the sound is not occluded, 0 when it is heard through a wall, else the path length.
     * {@code echoKey} and {@code toneKey} are the {@link ZoneFxRouting} keys the sound is routed to (0 for none).
     */
    public record PlayingEntry(UUID sourceId, Channel channel, String cueName, String clipName, float volume,
                               boolean fading, Falloff falloff, Directivity cone, int route, long echoKey,
                               int toneKey, MotionInfo motion) {
        public PlayingEntry(UUID sourceId, Channel channel, String cueName, String clipName, float volume,
                            boolean fading, Falloff falloff, Directivity cone, int route, long echoKey, int toneKey) {
            this(sourceId, channel, cueName, clipName, volume, fading, falloff, cone, route, echoKey, toneKey,
                    MotionInfo.NONE);
        }

        public PlayingEntry(UUID sourceId, Channel channel, String cueName, String clipName, float volume,
                            boolean fading, Falloff falloff, Directivity cone, int route, MotionInfo motion) {
            this(sourceId, channel, cueName, clipName, volume, fading, falloff, cone, route, ZoneFxRouting.NO_ECHO,
                    ZoneFxRouting.NO_TONE, motion);
        }

        public PlayingEntry(UUID sourceId, Channel channel, String cueName, String clipName, float volume,
                            boolean fading, Falloff falloff, Directivity cone, int route) {
            this(sourceId, channel, cueName, clipName, volume, fading, falloff, cone, route, ZoneFxRouting.NO_ECHO,
                    ZoneFxRouting.NO_TONE, MotionInfo.NONE);
        }

        public PlayingEntry(UUID sourceId, Channel channel, String cueName, String clipName, float volume,
                            boolean fading, Falloff falloff, Directivity cone) {
            this(sourceId, channel, cueName, clipName, volume, fading, falloff, cone, -1);
        }

        public PlayingEntry(UUID sourceId, Channel channel, String cueName, String clipName, float volume,
                            boolean fading) {
            this(sourceId, channel, cueName, clipName, volume, fading, Falloff.LINEAR, Directivity.OFF, -1);
        }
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
                addFalloff(out, text, zone.falloff());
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
                addFalloff(out, text, p.falloff());
                if (p.route() >= 0) {
                    String line = text.routeLine(p.route());
                    if (!line.isEmpty()) {
                        out.add(line);
                    }
                }
                if (p.cone().enabled()) {
                    String line = text.coneLine(p.cone());
                    if (!line.isEmpty()) {
                        out.add(line);
                    }
                }
                addZoneFx(out, text, p.echoKey(), p.toneKey());
                MotionInfo m = p.motion();
                if (m.shown()) {
                    String line = text.motionLine(m.speed(), m.mode(), m.doppler(), m.pitchPercent());
                    if (!line.isEmpty()) {
                        out.add(line);
                    }
                }
            }
            if (!anyPlaying) {
                out.add(text.nothingPlaying());
            }
        }
        return out;
    }

    private static void addZoneFx(List<String> out, Text text, long echoKey, int toneKey) {
        if (echoKey != ZoneFxRouting.NO_ECHO) {
            String line = text.echoLine(Math.round(ZoneFxRouting.echoDelay(echoKey) * 1000f),
                    Math.round(ZoneFxRouting.echoFeedback(echoKey) * 100f),
                    Math.round(ZoneFxRouting.echoMix(echoKey) * 100f));
            if (!line.isEmpty()) {
                out.add(line);
            }
        }
        if (toneKey != ZoneFxRouting.NO_TONE) {
            String line = text.filterLine(ZoneFxRouting.tone(toneKey),
                    Math.round(ZoneFxRouting.toneAmount(toneKey) * 100f));
            if (!line.isEmpty()) {
                out.add(line);
            }
        }
    }

    private static void addFalloff(List<String> out, Text text, Falloff falloff) {
        if (falloff != Falloff.LINEAR) {
            String line = text.falloffLine(falloff);
            if (!line.isEmpty()) {
                out.add(line);
            }
        }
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
