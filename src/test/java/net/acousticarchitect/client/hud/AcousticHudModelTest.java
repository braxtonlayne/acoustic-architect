package net.acousticarchitect.client.hud;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.client.audio.ZoneFxRouting;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.Echo;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.ShapeType;
import net.acousticarchitect.core.zone.ToneFilter;
import org.junit.jupiter.api.Test;

class AcousticHudModelTest {
    private static final UUID ZONE_A = new UUID(1, 1);
    private static final UUID ZONE_B = new UUID(2, 2);
    private static final UUID ZONE_C = new UUID(3, 3);

    /** Plain text so the tests can read the output. */
    private static final AcousticHudModel.Text TEXT = new AcousticHudModel.Text() {
        @Override
        public String title() {
            return "TITLE";
        }

        @Override
        public String channelHeader(Channel channel) {
            return "[" + channel + "]";
        }

        @Override
        public String noZones() {
            return "no zones";
        }

        @Override
        public String zoneLine(String label, int priority, String shape, boolean winner) {
            return (winner ? "*" : "-") + label + " p" + priority + " " + shape;
        }

        @Override
        public String nothingPlaying() {
            return "idle";
        }

        @Override
        public String playingLine(String cueName, String clipName, int volumePercent, boolean fading) {
            return "play " + cueName + "/" + clipName + " " + volumePercent + "%" + (fading ? " fading" : "");
        }

        @Override
        public String shape(ShapeType type) {
            return type.name().toLowerCase();
        }
    };

    private static AcousticHudModel.ZoneEntry zone(UUID id, String label, int priority, Channel channel) {
        return new AcousticHudModel.ZoneEntry(id, label, priority, ShapeType.BOX, channel);
    }

    private static AcousticHudModel.PlayingEntry playing(UUID source, Channel channel, float volume, boolean fading) {
        return new AcousticHudModel.PlayingEntry(source, channel, "cue", "clip.ogg", volume, fading);
    }

    @Test
    void emptyPanelHasTitleAndEveryChannelBlock() {
        List<String> lines = AcousticHudModel.build(List.of(), List.of(), TEXT);
        assertEquals(List.of(
                "TITLE",
                "[MUSIC]", "no zones", "idle",
                "[AMBIENT]", "no zones", "idle",
                "[SFX]", "no zones", "idle"), lines);
    }

    @Test
    void zonesAreListedUnderTheirChannelByPriorityThenLabel() {
        List<AcousticHudModel.ZoneEntry> zones = List.of(
                zone(ZONE_A, "low", 1, Channel.MUSIC),
                zone(ZONE_B, "beta", 9, Channel.MUSIC),
                zone(ZONE_C, "alpha", 9, Channel.MUSIC),
                zone(UUID.randomUUID(), "ambient", 50, Channel.AMBIENT));
        List<String> lines = AcousticHudModel.build(zones, List.of(), TEXT);
        assertEquals(List.of(
                "TITLE",
                "[MUSIC]", "-alpha p9 box", "-beta p9 box", "-low p1 box", "idle",
                "[AMBIENT]", "-ambient p50 box", "idle",
                "[SFX]", "no zones", "idle"), lines);
    }

    @Test
    void audibleZoneIsMarkedAndFadingOrOtherChannelDoNotWin() {
        List<AcousticHudModel.ZoneEntry> zones = List.of(
                zone(ZONE_A, "hall", 10, Channel.MUSIC),
                zone(ZONE_B, "cave", 5, Channel.MUSIC),
                zone(ZONE_C, "field", 3, Channel.AMBIENT));
        List<AcousticHudModel.PlayingEntry> playing = List.of(
                playing(ZONE_A, Channel.MUSIC, 0.5f, true),    // hall is fading out: not the winner
                playing(ZONE_B, Channel.AMBIENT, 0.8f, false), // cave's sound is on the wrong channel
                playing(ZONE_C, Channel.AMBIENT, 0.25f, false));
        List<String> lines = AcousticHudModel.build(zones, playing, TEXT);
        assertEquals(List.of(
                "TITLE",
                "[MUSIC]", "-hall p10 box", "-cave p5 box", "play cue/clip.ogg 50% fading",
                "[AMBIENT]", "*field p3 box", "play cue/clip.ogg 80%", "play cue/clip.ogg 25%",
                "[SFX]", "no zones", "idle"), lines);
    }

    @Test
    void winnerIsMarkedWhenItsSoundIsAudible() {
        List<AcousticHudModel.ZoneEntry> zones = List.of(
                zone(ZONE_A, "hall", 10, Channel.MUSIC),
                zone(ZONE_B, "cave", 5, Channel.MUSIC));
        List<AcousticHudModel.PlayingEntry> playing = List.of(playing(ZONE_A, Channel.MUSIC, 1f, false));
        List<String> lines = AcousticHudModel.build(zones, playing, TEXT);
        assertEquals("*hall p10 box", lines.get(2));
        assertEquals("-cave p5 box", lines.get(3));
        assertEquals("play cue/clip.ogg 100%", lines.get(4));
    }

    @Test
    void fadingPlayingLineIsFlagged() {
        List<AcousticHudModel.PlayingEntry> playing = List.of(playing(ZONE_A, Channel.SFX, 0.4f, true));
        List<String> lines = AcousticHudModel.build(List.of(), playing, TEXT);
        assertEquals("play cue/clip.ogg 40% fading", lines.get(lines.size() - 1));
    }

    @Test
    void volumePercentRoundsToWholePercent() {
        assertEquals(0, AcousticHudModel.volumePercent(0f));
        assertEquals(50, AcousticHudModel.volumePercent(0.5f));
        assertEquals(80, AcousticHudModel.volumePercent(0.8f));
        assertEquals(100, AcousticHudModel.volumePercent(1f));
        assertEquals(200, AcousticHudModel.volumePercent(2f));
    }

    @Test
    void fingerprintIsStableForSameInputsAndChangesWithState() {
        long base = fingerprintOf(7L, 80, false, ZONE_A);
        assertEquals(base, fingerprintOf(7L, 80, false, ZONE_A));
        assertNotEquals(base, fingerprintOf(8L, 80, false, ZONE_A), "zone revision");
        assertNotEquals(base, fingerprintOf(7L, 79, false, ZONE_A), "volume");
        assertNotEquals(base, fingerprintOf(7L, 80, true, ZONE_A), "fading");
        assertNotEquals(base, fingerprintOf(7L, 80, false, ZONE_B), "source");
    }

    @Test
    void fingerprintFoldingAllocatesNothingOnceWarm() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported());
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        long sink = 0;
        for (int i = 0; i < 10_000; i++) {
            sink = foldOnce(sink, i);
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 100_000; i++) {
            sink = foldOnce(sink, i);
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        assertTrue(allocated < 4096, "steady-state fingerprint allocated " + allocated + " bytes");
        assertNotEquals(0L, sink);
    }

    private static long foldOnce(long h, int i) {
        long r = AcousticHudModel.mix(h, i);
        r = AcousticHudModel.mix(r, AcousticHudModel.volumePercent(i * 0.001f));
        return AcousticHudModel.mix(r, i & 1);
    }

    /** Fingerprint of a one-zone, one-sound state, folded the same way the adapter does. */
    private static long fingerprintOf(long revision, int volumePercent, boolean fading, UUID source) {
        long h = AcousticHudModel.mix(AcousticHudModel.SEED, revision);
        h = AcousticHudModel.mix(h, 1);
        h = AcousticHudModel.mix(h, source.getMostSignificantBits());
        h = AcousticHudModel.mix(h, source.getLeastSignificantBits());
        h = AcousticHudModel.mix(h, 1);
        h = AcousticHudModel.mix(h, source.getMostSignificantBits());
        h = AcousticHudModel.mix(h, source.getLeastSignificantBits());
        h = AcousticHudModel.mix(h, volumePercent);
        return AcousticHudModel.mix(h, fading ? 1 : 0);
    }

    @Test
    void nonDefaultFalloffAndConeGetTheirOwnLines() {
        AcousticHudModel.Text text = new AcousticHudModel.Text() {
            @Override public String title() { return "T"; }
            @Override public String channelHeader(Channel c) { return "[" + c + "]"; }
            @Override public String noZones() { return "nz"; }
            @Override public String zoneLine(String l, int p, String sh, boolean w) { return "z " + l; }
            @Override public String nothingPlaying() { return "idle"; }
            @Override public String playingLine(String c, String clip, int v, boolean f) { return "play " + c; }
            @Override public String shape(ShapeType t) { return "s"; }
            @Override public String falloffLine(Falloff f) { return "  falloff " + f; }
            @Override public String coneLine(Directivity d) { return "  cone " + d.innerAngle(); }
        };
        Directivity cone = new Directivity(true, true, 0f, 0f, 40f, 120f, 0.3f);
        List<String> lines = AcousticHudModel.build(
                List.of(new AcousticHudModel.ZoneEntry(ZONE_A, "smooth zone", 1, ShapeType.BOX, Channel.SFX, Falloff.SMOOTH),
                        new AcousticHudModel.ZoneEntry(ZONE_B, "plain zone", 1, ShapeType.BOX, Channel.SFX, Falloff.LINEAR)),
                List.of(new AcousticHudModel.PlayingEntry(ZONE_A, Channel.SFX, "cue", "clip", 1f, false, Falloff.FLAT, cone),
                        new AcousticHudModel.PlayingEntry(ZONE_B, Channel.AMBIENT, "plain", "clip", 1f, false)),
                text);
        assertTrue(lines.contains("  falloff SMOOTH"));
        assertTrue(lines.contains("  falloff FLAT"));
        assertTrue(lines.contains("  cone 40.0"));
        assertEquals(1, lines.stream().filter(l -> l.startsWith("  cone")).count(), "default entries add no lines");
        assertEquals(2, lines.stream().filter(l -> l.startsWith("  falloff")).count());
        // a Text that does not override the new methods adds nothing
        assertEquals(10, AcousticHudModel.build(List.of(), List.of(
                new AcousticHudModel.PlayingEntry(ZONE_A, Channel.SFX, "c", "k", 1f, false, Falloff.SMOOTH, cone)), TEXT)
                .size() - 0);
    }

    @Test
    void routeLineShowsDirectOrPathOnlyForOccludedSounds() {
        AcousticHudModel.Text text = new AcousticHudModel.Text() {
            @Override public String title() { return "T"; }
            @Override public String channelHeader(Channel c) { return "[" + c + "]"; }
            @Override public String noZones() { return "nz"; }
            @Override public String zoneLine(String l, int p, String sh, boolean w) { return "z " + l; }
            @Override public String nothingPlaying() { return "idle"; }
            @Override public String playingLine(String c, String clip, int v, boolean f) { return "play " + c; }
            @Override public String shape(ShapeType t) { return "s"; }
            @Override public String routeLine(int blocks) { return blocks == 0 ? "  direct" : "  path " + blocks + " blocks"; }
        };
        List<String> lines = AcousticHudModel.build(List.of(), List.of(
                new AcousticHudModel.PlayingEntry(ZONE_A, Channel.SFX, "open", "clip", 1f, false, Falloff.LINEAR, Directivity.OFF, -1),
                new AcousticHudModel.PlayingEntry(ZONE_A, Channel.SFX, "wall", "clip", 1f, false, Falloff.LINEAR, Directivity.OFF, 0),
                new AcousticHudModel.PlayingEntry(ZONE_B, Channel.SFX, "door", "clip", 1f, false, Falloff.LINEAR, Directivity.OFF, 9)),
                text);
        assertEquals(1, lines.stream().filter(l -> l.equals("  direct")).count());
        assertTrue(lines.contains("  path 9 blocks"));
        assertEquals(2, lines.stream().filter(l -> l.startsWith("  ") && !l.startsWith("  nz")).count());
        // the default Text adds nothing, and the old constructors mean "not occluded"
        assertEquals(AcousticHudModel.build(List.of(), List.of(
                new AcousticHudModel.PlayingEntry(ZONE_A, Channel.SFX, "c", "k", 1f, false)), TEXT),
                AcousticHudModel.build(List.of(), List.of(
                        new AcousticHudModel.PlayingEntry(ZONE_A, Channel.SFX, "c", "k", 1f, false, Falloff.LINEAR, Directivity.OFF, 5)), TEXT));
    }

    /** A Text with plain words for every optional line of the panel. */
    private static final AcousticHudModel.Text FULL = new AcousticHudModel.Text() {
        @Override public String title() { return "T"; }
        @Override public String channelHeader(Channel c) { return "[" + c + "]"; }
        @Override public String noZones() { return "nz"; }
        @Override public String zoneLine(String l, int p, String sh, boolean w) { return "z " + l; }
        @Override public String nothingPlaying() { return "idle"; }
        @Override public String playingLine(String c, String clip, int v, boolean f) { return "play " + c; }
        @Override public String shape(ShapeType t) { return "s"; }
        @Override public String echoLine(int ms, int fb, int mix) { return "  echo " + ms + " " + fb + " " + mix; }
        @Override public String filterLine(ToneFilter f, int amount) { return "  filter " + f + " " + amount; }
        @Override public String motionLine(float speed, MotionPath.Mode mode, float doppler, int pitch) {
            return "  motion " + speed + " " + mode + " x" + doppler + " " + pitch + "%";
        }
    };

    @Test
    void echoAndFilterLinesFollowTheRoutedKeys() {
        long echo = ZoneFxRouting.echoKey(new Echo(0.12f, 0.1f, 0.5f, 0.4f, -1f, 0.35f));
        int tone = ZoneFxRouting.toneKey(ToneFilter.RADIO, 0.7f);
        List<String> lines = AcousticHudModel.build(List.of(), List.of(
                new AcousticHudModel.PlayingEntry(ZONE_A, Channel.MUSIC, "fx", "clip", 1f, false, Falloff.LINEAR,
                        Directivity.OFF, -1, echo, tone),
                new AcousticHudModel.PlayingEntry(ZONE_B, Channel.MUSIC, "dry", "clip", 1f, false, Falloff.LINEAR,
                        Directivity.OFF, -1)), FULL);
        int at = lines.indexOf("play fx");
        assertEquals("  echo 120 40 35", lines.get(at + 1));
        assertEquals("  filter RADIO 70", lines.get(at + 2));
        assertEquals("play dry", lines.get(at + 3));
        // the default Text adds no lines
        assertEquals(AcousticHudModel.build(List.of(), List.of(
                new AcousticHudModel.PlayingEntry(ZONE_A, Channel.SFX, "c", "k", 1f, false)), TEXT),
                AcousticHudModel.build(List.of(), List.of(new AcousticHudModel.PlayingEntry(ZONE_A, Channel.SFX, "c", "k",
                        1f, false, Falloff.LINEAR, Directivity.OFF, -1, echo, tone)), TEXT));
    }

    @Test
    void motionLineShowsOnlyForMovingOrDopplerSounds() {
        List<String> lines = AcousticHudModel.build(List.of(), List.of(
                new AcousticHudModel.PlayingEntry(ZONE_A, Channel.SFX, "train", "clip", 1f, false, Falloff.LINEAR,
                        Directivity.OFF, -1, new AcousticHudModel.MotionInfo(4f, MotionPath.Mode.LOOP, 1f, 1.034f)),
                new AcousticHudModel.PlayingEntry(ZONE_B, Channel.SFX, "mob", "clip", 1f, false, Falloff.LINEAR,
                        Directivity.OFF, -1, new AcousticHudModel.MotionInfo(0f, null, 2f, 0.97f)),
                new AcousticHudModel.PlayingEntry(ZONE_C, Channel.SFX, "still", "clip", 1f, false)),
                FULL);
        assertTrue(lines.contains("  motion 4.0 LOOP x1.0 103%"), lines.toString());
        assertTrue(lines.contains("  motion 0.0 null x2.0 97%"), lines.toString());
        assertEquals(2, lines.stream().filter(l -> l.startsWith("  motion")).count());
        // the default Text adds no line
        assertEquals(AcousticHudModel.build(List.of(), List.of(
                new AcousticHudModel.PlayingEntry(ZONE_A, Channel.SFX, "c", "k", 1f, false)), TEXT),
                AcousticHudModel.build(List.of(), List.of(new AcousticHudModel.PlayingEntry(ZONE_A, Channel.SFX, "c", "k",
                        1f, false, Falloff.LINEAR, Directivity.OFF, -1,
                        new AcousticHudModel.MotionInfo(2f, MotionPath.Mode.ONCE, 1f, 1f))), TEXT));
    }

    @Test
    void zoneFxLinesComeBeforeTheMotionLine() {
        long echo = ZoneFxRouting.echoKey(new Echo(0.12f, 0.1f, 0.5f, 0.4f, -1f, 0.35f));
        List<String> lines = AcousticHudModel.build(List.of(), List.of(
                new AcousticHudModel.PlayingEntry(ZONE_A, Channel.SFX, "both", "clip", 1f, false, Falloff.LINEAR,
                        Directivity.OFF, -1, echo, ZoneFxRouting.NO_TONE,
                        new AcousticHudModel.MotionInfo(2f, MotionPath.Mode.PING_PONG, 0f, 1f))), FULL);
        int at = lines.indexOf("play both");
        assertEquals("  echo 120 40 35", lines.get(at + 1));
        assertEquals("  motion 2.0 PING_PONG x0.0 100%", lines.get(at + 2));
    }
}
