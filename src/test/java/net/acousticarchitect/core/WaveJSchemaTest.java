package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.access.Editor;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.spatial.PathPoint;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Echo;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.core.zone.ToneFilter;
import net.acousticarchitect.core.zone.ZoneAcoustics;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.network.s2c.WorldBindingsSync;
import net.acousticarchitect.pack.PackTransform;
import net.acousticarchitect.server.ZoneRules;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Wave J data (protocol 3): chance, motion paths, Doppler, echo and tone filter, groups, world targets, sync, editors. */
class WaveJSchemaTest {
    private static final double EPS = 1e-6;
    private static final ZoneShape BOX = Fixtures.allShapes().get(0);
    private static final MotionPath L_PATH = path(MotionPath.Mode.ONCE, 2f, 0, 0, 0, 10, 0, 0, 10, 0, 10);
    private static final ResourceLocation ADV = CoreCodec.parseId("minecraft:story/mine_diamond");

    private static MotionPath path(MotionPath.Mode mode, float speed, float... xyz) {
        List<PathPoint> pts = new ArrayList<>();
        for (int i = 0; i < xyz.length; i += 3) {
            pts.add(new PathPoint(xyz[i], xyz[i + 1], xyz[i + 2]));
        }
        return new MotionPath(pts, speed, mode);
    }

    private static MotionPath withMode(MotionPath p, MotionPath.Mode mode) {
        return new MotionPath(p.points(), p.speed(), mode);
    }

    private static void assertVec(double x, double y, double z, double[] v, String what) {
        assertEquals(x, v[0], 1e-4, what + " x");
        assertEquals(y, v[1], 1e-4, what + " y");
        assertEquals(z, v[2], 1e-4, what + " z");
    }

    private static double[] pos(MotionPath p, double t) {
        double[] out = new double[3];
        p.positionAt(t, out);
        return out;
    }

    private static double[] vel(MotionPath p, double t) {
        double[] out = new double[3];
        p.velocityAt(t, out);
        return out;
    }

    private static long bytesPerCall(Runnable body) {
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().getId();
        for (int i = 0; i < 20_000; i++) {
            body.run();
        }
        int calls = 10_000;
        long before = bean.getThreadAllocatedBytes(thread);
        for (int i = 0; i < calls; i++) {
            body.run();
        }
        return (bean.getThreadAllocatedBytes(thread) - before) / calls;
    }

    private static AcousticZone plainZone() {
        return AcousticZone.create(Fixtures.OWNER, "Steve", BOX);
    }

    private static AcousticBinding worldBinding(BindingTarget.World target, int triggers) {
        return AcousticBinding.create(Fixtures.OWNER, "Op", target, triggers);
    }

    // ---- round trips ---------------------------------------------------------------------------------------------

    @Test
    void richZoneAndBindingRoundTripOnTheWireAndOnDisk() {
        AcousticZone zone = Fixtures.richZone(BOX);
        assertEquals(zone, Fixtures.wireRoundTrip(zone, AcousticZone::write, AcousticZone::read));
        assertEquals(zone, AcousticZone.load(zone.save()));
        assertEquals(zone, zone.sanitized());
        for (BindingTarget target : Fixtures.allTargets()) {
            AcousticBinding b = Fixtures.richBinding(target);
            assertEquals(b, Fixtures.wireRoundTrip(b, AcousticBinding::write, AcousticBinding::read));
            assertEquals(b, AcousticBinding.load(b.save()));
        }
        AcousticBinding world = worldBinding(new BindingTarget.World(BlockPos.asLong(5, 64, -9), 40, ADV),
                BindingTrigger.ADVANCEMENT_EARNED.bit() | BindingTrigger.RAID_START.bit())
                .withMotion(Fixtures.richMotion()).withGroup("events").withEditors(Fixtures.richEditors());
        assertEquals(world, world.sanitized());
        assertEquals(world, Fixtures.wireRoundTrip(world, AcousticBinding::write, AcousticBinding::read));
        assertEquals(world, AcousticBinding.load(world.save()));
    }

    @Test
    void defaultsWriteNoNewKeysAndOldSavesLoadAsToday() {
        AcousticZone zone = plainZone();
        CompoundTag tag = zone.save();
        for (String key : List.of("motion", "doppler", "group", "synced", "syncAnchor", "editors")) {
            assertFalse(tag.contains(key), key + " written for a default zone");
        }
        CompoundTag acoustics = tag.getCompound("acoustics");
        for (String key : List.of("echo", "filter", "filterAmount")) {
            assertFalse(acoustics.contains(key), key + " written for dry acoustics");
        }
        assertFalse(tag.getCompound("cue").contains("chance"));
        AcousticZone loaded = AcousticZone.load(tag);
        assertEquals(zone, loaded);
        assertSame(MotionPath.NONE, loaded.motion());
        assertEquals(0f, loaded.doppler());
        assertEquals("", loaded.group());
        assertFalse(loaded.syncedStart());
        assertEquals(List.of(), loaded.editors());
        assertEquals(1f, loaded.cue().chance());
        assertSame(ZoneAcoustics.NONE, loaded.acoustics());

        AcousticBinding binding = Fixtures.richBinding(Fixtures.allTargets().get(0)).withMotion(MotionPath.NONE)
                .withDoppler(0f).withGroup("").withEditors(List.of());
        CompoundTag btag = binding.save();
        for (String key : List.of("motion", "doppler", "group", "editors")) {
            assertFalse(btag.contains(key), key + " written for a default binding");
        }
        assertEquals(binding, AcousticBinding.load(btag));
    }

    @Test
    void oldReverbOnlyAcousticsLoadWithoutEchoOrFilter() {
        CompoundTag old = new CompoundTag();
        old.putString("reverb", "CAVE");
        old.putFloat("mix", 0.5f);
        ZoneAcoustics a = ZoneAcoustics.load(old);
        assertEquals(new ZoneAcoustics(ReverbPreset.CAVE, 0.5f), a);
        assertFalse(a.hasEcho());
        assertFalse(a.hasFilter());
        CompoundTag unknown = new CompoundTag();
        unknown.putString("filter", "WOBBLY");
        unknown.putFloat("filterAmount", 0.5f);
        assertEquals(ToneFilter.NONE, ZoneAcoustics.load(unknown).filter());
        ZoneAcoustics full = new ZoneAcoustics(ReverbPreset.HALL, 0.3f, Echo.OFF.withMix(0.4f), ToneFilter.RADIO, 0.8f);
        assertEquals(full, ZoneAcoustics.load(full.save()));
        assertEquals(full, Fixtures.wireRoundTrip(full, ZoneAcoustics::write, ZoneAcoustics::read));
    }

    // ---- sanitizing ----------------------------------------------------------------------------------------------

    @Test
    void sanitizeClampsTheNewFields() {
        List<Editor> many = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            many.add(new Editor(new UUID(1L, i % 18), "player_with_a_very_long_name_" + i));
        }
        List<PathPoint> pts = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            pts.add(new PathPoint(i == 0 ? Float.NaN : 9999f, -9999f, i));
        }
        AcousticZone z = plainZone().withDoppler(9f).withGroup("My Crypt Lights! (east wing) and more text")
                .withEditors(many).withMotion(new MotionPath(pts, 900f, MotionPath.Mode.LOOP))
                .withSyncAnchorTick(77L).withCue(SoundCueProfile.DEFAULT.withChance(3f))
                .withAcoustics(new ZoneAcoustics(ReverbPreset.NONE, 0f, new Echo(1f, -1f, 2f, 5f, -4f, 9f),
                        ToneFilter.THIN, 7f)).sanitized();
        assertEquals(AcousticZone.MAX_DOPPLER, z.doppler());
        assertEquals("my_crypt_lights_east_wing_and_mo", z.group());
        assertEquals(GroupState.MAX_NAME, z.group().length());
        assertEquals(Editor.MAX_EDITORS, z.editors().size());
        assertEquals(Editor.MAX_NAME, z.editors().get(0).name().length());
        assertEquals(MotionPath.MAX_POINTS, z.motion().points().size());
        assertEquals(new PathPoint(0f, -MotionPath.MAX_COORD, 0f), z.motion().points().get(0));
        assertEquals(MotionPath.MAX_COORD, z.motion().points().get(1).x());
        assertEquals(MotionPath.MAX_SPEED, z.motion().speed());
        assertFalse(z.syncedStart());
        assertEquals(0L, z.syncAnchorTick(), "no anchor without synced playback");
        assertEquals(1f, z.cue().chance());
        assertEquals(new Echo(Echo.MAX_DELAY, 0f, Echo.MAX_DAMPING, 1f, -1f, 1f), z.acoustics().echo());
        assertEquals(1f, z.acoustics().filterAmount());

        AcousticZone low = plainZone().withDoppler(-2f).withCue(SoundCueProfile.DEFAULT.withChance(-1f))
                .withMotion(new MotionPath(List.of(PathPoint.ORIGIN, new PathPoint(1, 0, 0)), 0f,
                        MotionPath.Mode.ONCE)).sanitized();
        assertEquals(0f, low.doppler());
        assertEquals(0f, low.cue().chance());
        assertEquals(MotionPath.MIN_SPEED, low.motion().speed());
        assertEquals(0f, plainZone().withDoppler(Float.NaN).sanitized().doppler());
        assertEquals(1f, SoundCueProfile.DEFAULT.withChance(Float.NaN).sanitized().chance(), "NaN chance plays");
        assertSame(MotionPath.NONE, new MotionPath(List.of(), 7f, MotionPath.Mode.LOOP).sanitized());
        AcousticZone synced = plainZone().withSyncedStart(true).withSyncAnchorTick(-5L).sanitized();
        assertEquals(0L, synced.syncAnchorTick());
        assertEquals(500L, plainZone().withSyncedStart(true).withSyncAnchorTick(500L).sanitized().syncAnchorTick());
    }

    @Test
    void editorListsDedupeById() {
        UUID a = new UUID(1L, 1L);
        List<Editor> list = List.of(new Editor(a, "A"), new Editor(new UUID(2L, 2L), "B"), new Editor(a, "A again"));
        List<Editor> clean = Editor.sanitizeList(list);
        assertEquals(List.of(new Editor(a, "A"), new Editor(new UUID(2L, 2L), "B")), clean);
        assertSame(clean, Editor.sanitizeList(clean), "an already clean list is kept");
        AcousticZone z = plainZone().withEditors(clean);
        assertTrue(z.isOwnerOrEditor(Fixtures.OWNER));
        assertTrue(z.isOwnerOrEditor(a));
        assertFalse(z.isOwnerOrEditor(new UUID(9L, 9L)));
    }

    @Test
    void chanceRolls() {
        SoundCueProfile always = SoundCueProfile.DEFAULT;
        assertTrue(always.passesChance(0.99999f));
        assertFalse(always.isChancy());
        SoundCueProfile third = always.withChance(0.3f);
        assertTrue(third.passesChance(0.29f));
        assertFalse(third.passesChance(0.3f));
        assertFalse(always.withChance(0f).passesChance(0f));
    }

    // ---- motion paths --------------------------------------------------------------------------------------------

    @Test
    void onceTravelsThenStopsAtTheEnd() {
        assertEquals(20.0, L_PATH.totalLength(), EPS);
        assertVec(0, 0, 0, pos(L_PATH, 0), "start");
        assertVec(5, 0, 0, pos(L_PATH, 2.5), "first leg");
        assertVec(2, 0, 0, vel(L_PATH, 2.5), "first leg velocity");
        assertVec(10, 0, 5, pos(L_PATH, 7.5), "second leg");
        assertVec(0, 0, 2, vel(L_PATH, 7.5), "second leg velocity");
        assertVec(10, 0, 10, pos(L_PATH, 100), "clamped at the end");
        assertVec(0, 0, 0, vel(L_PATH, 100), "no velocity at rest");
        assertVec(0, 0, 0, pos(L_PATH, -3), "negative time is the start");
        assertVec(0, 0, 0, pos(L_PATH, Double.NaN), "NaN time is the start");
        assertVec(10, 0, 10, pos(L_PATH, Double.POSITIVE_INFINITY), "endless time is the end");
    }

    @Test
    void loopClosesTheCircuit() {
        MotionPath loop = withMode(L_PATH, MotionPath.Mode.LOOP);
        double diag = Math.sqrt(200);
        assertEquals(20 + diag, loop.totalLength(), EPS);
        double k = 5 / diag;
        assertVec(10 - 10 * k, 0, 10 - 10 * k, pos(loop, 12.5), "closing segment");
        assertVec(-2 * 10 / diag, 0, -2 * 10 / diag, vel(loop, 12.5), "closing segment velocity");
        assertVec(5, 0, 0, pos(loop, (20 + diag + 5) / 2), "wrapped around");
        assertVec(0, 0, 0, pos(loop, Double.POSITIVE_INFINITY), "endless time restarts");
    }

    @Test
    void pingPongComesBack() {
        MotionPath pp = withMode(L_PATH, MotionPath.Mode.PING_PONG);
        assertEquals(20.0, pp.totalLength(), EPS);
        assertVec(10, 0, 5, pos(pp, 12.5), "on the way back");
        assertVec(0, 0, -2, vel(pp, 12.5), "backwards velocity");
        assertVec(0, 0, 0, pos(pp, 20), "back at the start");
        assertVec(5, 0, 0, pos(pp, 22.5), "out again");
        assertVec(2, 0, 0, vel(pp, 22.5), "forwards again");
    }

    @Test
    void degeneratePathsStayPut() {
        for (MotionPath.Mode mode : MotionPath.Mode.values()) {
            MotionPath one = path(mode, 5f, 3, 4, 5);
            assertVec(3, 4, 5, pos(one, 7), mode + " one point");
            assertVec(0, 0, 0, vel(one, 7), mode + " one point velocity");
            MotionPath still = path(mode, 5f, 1, 1, 1, 1, 1, 1, 1, 1, 1);
            assertEquals(0.0, still.totalLength(), EPS);
            assertVec(1, 1, 1, pos(still, 7), mode + " zero length");
            assertVec(0, 0, 0, vel(still, 7), mode + " zero length velocity");
            assertVec(0, 0, 0, pos(withMode(MotionPath.NONE, mode), 7), mode + " no points");
        }
        MotionPath dup = path(MotionPath.Mode.ONCE, 1f, 0, 0, 0, 0, 0, 0, 4, 0, 0);
        assertVec(2, 0, 0, pos(dup, 2), "a repeated point is skipped");
        assertVec(1, 0, 0, vel(dup, 2), "velocity past a repeated point");
        assertTrue(MotionPath.NONE.isStationary());
    }

    @Test
    void pathsEqualListsOfTheSamePointsAndRoundTrip() {
        MotionPath p = Fixtures.richMotion();
        assertEquals(p.points(), List.copyOf(p.points()));
        assertEquals(p, new MotionPath(new ArrayList<>(p.points()), p.speed(), p.mode()));
        assertEquals(p.hashCode(), new MotionPath(new ArrayList<>(p.points()), p.speed(), p.mode()).hashCode());
        assertEquals(p, MotionPath.load(p.save()));
        assertEquals(p, Fixtures.wireRoundTrip(p, MotionPath::write, MotionPath::read));
        CompoundTag noSpeed = p.save();
        noSpeed.remove("speed");
        noSpeed.putString("mode", "SIDEWAYS");
        MotionPath loaded = MotionPath.load(noSpeed);
        assertEquals(MotionPath.DEFAULT_SPEED, loaded.speed());
        assertEquals(MotionPath.Mode.ONCE, loaded.mode());
    }

    @Test
    void evaluatingAPathAllocatesNothing() {
        MotionPath[] paths = {L_PATH, withMode(L_PATH, MotionPath.Mode.LOOP), withMode(L_PATH, MotionPath.Mode.PING_PONG),
                Fixtures.richMotion(), path(MotionPath.Mode.LOOP, 3f, 1, 2, 3), MotionPath.NONE};
        double[] out = new double[3];
        double[] time = {0};
        long perCall = bytesPerCall(() -> {
            time[0] += 0.37;
            for (MotionPath p : paths) {
                p.positionAt(time[0], out);
                p.velocityAt(time[0], out);
            }
        });
        assertEquals(0L, perCall, "bytes allocated per evaluation");
        MotionPath a = Fixtures.richMotion();
        MotionPath b = Fixtures.richMotion();
        assertEquals(0L, bytesPerCall(() -> a.equals(b)), "comparing two paths");
    }

    // ---- echo and tone filter ------------------------------------------------------------------------------------

    @Test
    void toneFilterCurves() {
        for (ToneFilter f : ToneFilter.values()) {
            assertEquals(1f, f.gainHf(0f), 1e-6f, f + " dry hf");
            assertEquals(1f, f.gainLf(0f), 1e-6f, f + " dry lf");
            assertEquals(f.gainHf(1f), f.gainHf(5f), 1e-6f, f + " clamps above 1");
            assertEquals(1f, f.gainHf(Float.NaN), 1e-6f, f + " NaN is dry");
            float last = 2f;
            for (int i = 0; i <= 10; i++) {
                float g = Math.min(f.gainHf(i / 10f), f.gainLf(i / 10f));
                assertTrue(g <= last + 1e-6f, f + " is monotonic");
                last = g;
            }
        }
        assertEquals(1f, ToneFilter.NONE.gainHf(1f));
        assertEquals(1f, ToneFilter.NONE.gainLf(1f));
        assertEquals((float) Math.pow(10, -26 / 20.0), ToneFilter.MUFFLED.gainHf(1f), 1e-6f);
        assertEquals(1f, ToneFilter.MUFFLED.gainLf(1f));
        assertEquals((float) Math.pow(10, -13 / 20.0), ToneFilter.MUFFLED.gainHf(0.5f), 1e-6f, "linear in dB");
        assertEquals((float) Math.pow(10, -24 / 20.0), ToneFilter.RADIO.gainLf(1f), 1e-6f);
        assertEquals((float) Math.pow(10, -18 / 20.0), ToneFilter.RADIO.gainHf(1f), 1e-6f);
        assertEquals((float) Math.pow(10, -30 / 20.0), ToneFilter.THIN.gainLf(1f), 1e-6f);
        assertEquals(1f, ToneFilter.THIN.gainHf(1f));
        assertEquals(ToneFilter.EfxType.LOWPASS, ToneFilter.MUFFLED.efxType());
        assertEquals(ToneFilter.EfxType.BANDPASS, ToneFilter.RADIO.efxType());
        assertEquals(ToneFilter.EfxType.HIGHPASS, ToneFilter.THIN.efxType());
        assertEquals(ToneFilter.NONE, ToneFilter.byName("nope"));
        ZoneAcoustics a = new ZoneAcoustics(ReverbPreset.NONE, 0f, Echo.OFF, ToneFilter.MUFFLED, 1f);
        assertTrue(a.hasFilter());
        assertFalse(a.isActive());
        assertEquals(ToneFilter.MUFFLED.gainHf(1f), a.filterGainHf());
        assertFalse(ZoneAcoustics.NONE.hasFilter() || ZoneAcoustics.NONE.hasEcho());
        assertEquals(1f, ZoneAcoustics.NONE.filterGainHf());
        assertEquals(0L, bytesPerCall(() -> a.filterGainHf()), "filter gains are allocation-free");
    }

    // ---- groups --------------------------------------------------------------------------------------------------

    @Test
    void groupsDefaultEnabledAndRoundTrip() {
        GroupState g = new GroupState();
        assertTrue(g.isEnabled("lights"));
        assertTrue(g.isEnabled(""));
        assertTrue(g.setEnabled("Lights", false));
        assertFalse(g.isEnabled("lights"));
        assertTrue(g.isEnabled(""), "no group is never switched off");
        assertFalse(g.setEnabled("", false));
        assertFalse(g.setEnabled("lights", false), "already off");
        g.setEnabled("boss-music", false);
        assertEquals(List.of("boss-music", "lights"), g.disabledGroups());
        assertEquals(g, GroupState.load(g.save()));
        assertEquals(g, Fixtures.wireRoundTrip(g, GroupState::write, GroupState::read));
        assertTrue(g.setEnabled("lights", true));
        assertTrue(g.isEnabled("lights"));
        assertEquals("my_group", GroupState.sanitizeName("My Group!"));
        assertSame("ok_name-1", GroupState.sanitizeName("ok_name-1"));
        assertTrue(GroupState.load(new CompoundTag()).allEnabled(), "a save without groups enables everything");
        int rev = g.revision();
        g.clear();
        assertTrue(g.revision() > rev);
    }

    @Test
    void groupLookupsAllocateNothing() {
        GroupState g = new GroupState();
        for (int i = 0; i < 40; i++) {
            g.setEnabled("group_" + i, false);
        }
        String off = "group_7";
        String on = "lights";
        boolean[] sink = new boolean[1];
        assertEquals(0L, bytesPerCall(() -> sink[0] ^= g.isEnabled(off) | g.isEnabled(on) | g.isEnabled("")),
                "bytes allocated per group lookup");
        assertFalse(g.isEnabled(off));
    }

    // ---- world targets -------------------------------------------------------------------------------------------

    @Test
    void triggerKindsSplitTheMask() {
        assertTrue(BindingTrigger.values().length <= 31, "one bit per trigger");
        assertEquals(0, BindingTrigger.BLOCK_MASK & BindingTrigger.ENTITY_MASK);
        assertEquals(0, (BindingTrigger.BLOCK_MASK | BindingTrigger.ENTITY_MASK) & BindingTrigger.WORLD_MASK);
        assertEquals((1 << BindingTrigger.values().length) - 1,
                BindingTrigger.BLOCK_MASK | BindingTrigger.ENTITY_MASK | BindingTrigger.WORLD_MASK);
        assertEquals(BindingTrigger.ENTITY_PROXIMITY.ordinal() + 1, BindingTrigger.RAID_START.ordinal(),
                "new triggers are appended");
        for (BindingTrigger t : BindingTrigger.values()) {
            int kinds = (t.isBlockTrigger() ? 1 : 0) + (t.isEntityTrigger() ? 1 : 0) + (t.isWorldTrigger() ? 1 : 0);
            assertEquals(1, kinds, t + " belongs to exactly one kind");
        }
        BindingTarget.World w = BindingTarget.World.dimensionWide();
        int all = (1 << BindingTrigger.values().length) - 1;
        assertEquals(BindingTrigger.WORLD_MASK, ZoneRules.allowedTriggers(all, w));
        assertEquals(BindingTrigger.BLOCK_MASK, ZoneRules.allowedTriggers(all, new BindingTarget.Block(0L)));
        assertEquals(BindingTrigger.ENTITY_MASK, ZoneRules.allowedTriggers(all, new BindingTarget.Entity(new UUID(1, 1))));
        assertEquals(BindingTrigger.ENTITY_MASK, ZoneRules.allowedTriggers(all, new BindingTarget.EntityRule(null, "x")));
        assertEquals(0, ZoneRules.allowedTriggers(BindingTrigger.RAID_START.bit(), false), "entities never take events");
    }

    @Test
    void worldTargetsTakeOnlyWorldTriggers() {
        int mixed = BindingTrigger.BLOCK_OPEN.bit() | BindingTrigger.ENTITY_DEATH.bit() | BindingTrigger.THUNDER_START.bit();
        AcousticBinding world = worldBinding(new BindingTarget.World(0L, 0, ADV), mixed).sanitized();
        assertEquals(BindingTrigger.THUNDER_START.bit(), world.triggersMask());
        assertNull(((BindingTarget.World) world.target()).advancement(),
                "the advancement filter only stays with ADVANCEMENT_EARNED");
        AcousticBinding adv = worldBinding(new BindingTarget.World(0L, 0, ADV),
                BindingTrigger.ADVANCEMENT_EARNED.bit()).sanitized();
        assertEquals(ADV, ((BindingTarget.World) adv.target()).advancement());
        AcousticBinding block = AcousticBinding.create(Fixtures.OWNER, "x", new BindingTarget.Block(0L), mixed)
                .sanitized();
        assertEquals(BindingTrigger.BLOCK_OPEN.bit() | BindingTrigger.ENTITY_DEATH.bit(), block.triggersMask(),
                "block and entity targets drop world triggers");
        AcousticBinding entity = AcousticBinding.create(Fixtures.OWNER, "x", new BindingTarget.Entity(new UUID(1, 2)),
                BindingTrigger.PLAYER_DEATH.bit()).sanitized();
        assertEquals(0, entity.triggersMask());
        BindingTarget.World far = (BindingTarget.World) worldBinding(new BindingTarget.World(0L, 5000),
                BindingTrigger.RAID_END.bit()).sanitized().target();
        assertEquals(BindingTarget.MAX_WORLD_RADIUS, far.radius());
        BindingTarget.World neg = new BindingTarget.World(0L, -4).sanitized();
        assertTrue(neg.isDimensionWide());
        assertEquals(0, neg.radius());
    }

    @Test
    void worldTargetsCoverTheirArea() {
        BindingTarget.World w = new BindingTarget.World(BlockPos.asLong(100, 64, -50), 10);
        assertEquals(100, w.x());
        assertEquals(64, w.y());
        assertEquals(-50, w.z());
        assertTrue(w.covers(105, 64, -50));
        assertFalse(w.covers(120, 64, -50));
        assertTrue(BindingTarget.World.dimensionWide().covers(1e7, 0, -1e7));
        assertTrue(new BindingTarget.World(0L, 0, ADV).acceptsAdvancement(ADV));
        assertFalse(new BindingTarget.World(0L, 0, ADV).acceptsAdvancement(CoreCodec.parseId("minecraft:x")));
        assertTrue(BindingTarget.World.dimensionWide().acceptsAdvancement(ADV));
        for (BindingTarget t : List.of(w, new BindingTarget.World(0L, 0, ADV), BindingTarget.World.dimensionWide())) {
            assertEquals(t, BindingTarget.load(t.save()));
            assertEquals(t, Fixtures.wireRoundTrip(t, BindingTarget::write, BindingTarget::read));
        }
        assertEquals(0L, bytesPerCall(() -> w.covers(101, 64, -49)), "covers is allocation-free");
    }

    @Test
    void worldBindingsLiveOutsideTheChunkIndex() {
        BindingIndex index = new BindingIndex();
        AcousticBinding world = worldBinding(BindingTarget.World.dimensionWide(), BindingTrigger.NIGHT_SKIPPED.bit());
        AcousticBinding rule = AcousticBinding.create(Fixtures.OWNER, "x", new BindingTarget.EntityRule(null, "Bob"),
                BindingTrigger.ENTITY_DEATH.bit());
        index.put(world);
        index.put(rule);
        assertEquals(List.of(world), index.worldBindings());
        assertEquals(List.of(rule), index.entityRules());
        assertTrue(index.hasWorldBindings());
        assertSame(world, index.get(world.id()));
        index.remove(rule.id());
        assertFalse(index.hasEntityBindings(), "world bindings are not entity bindings");
        index.remove(world.id());
        assertFalse(index.hasWorldBindings());
        assertEquals(0, index.size());
    }

    @Test
    void worldBindingsSyncRoundTripsAndDropsOtherKinds() {
        AcousticBinding world = worldBinding(new BindingTarget.World(BlockPos.asLong(1, 2, 3), 16),
                BindingTrigger.RAID_START.bit());
        WorldBindingsSync msg = new WorldBindingsSync(true, List.of(world));
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        msg.encode(buf);
        assertEquals(msg, WorldBindingsSync.decode(buf));
        WorldBindingsSync mixed = new WorldBindingsSync(false, List.of(world, Fixtures.richBinding(Fixtures.allTargets().get(0))));
        FriendlyByteBuf buf2 = new FriendlyByteBuf(Unpooled.buffer());
        mixed.encode(buf2);
        assertEquals(List.of(world), WorldBindingsSync.decode(buf2).bindings());
    }

    @Test
    void packsMoveAnAreaLimitedWorldTarget() {
        AcousticBinding area = worldBinding(new BindingTarget.World(BlockPos.asLong(10, 60, 10), 32, null),
                BindingTrigger.PLAYER_DEATH.bit());
        AcousticBinding moved = PackTransform.shift(area, 5, -10, 100);
        assertEquals(new BindingTarget.World(BlockPos.asLong(15, 50, 110), 32, null), moved.target());
        AcousticBinding everywhere = worldBinding(BindingTarget.World.dimensionWide(), BindingTrigger.THUNDER_END.bit());
        assertSame(everywhere, PackTransform.shift(everywhere, 5, 5, 5));
        assertTrue(PackTransform.isPortable(area));
    }
}
