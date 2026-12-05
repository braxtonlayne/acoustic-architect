package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.lang.management.ManagementFactory;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Echo;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.core.zone.ToneFilter;
import net.acousticarchitect.core.zone.ZoneAcoustics;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.lwjgl.openal.EXTEfx;

/** Echo and tone-filter keys: EFX ranges, precedence, and that routing them allocates nothing. */
class ZoneFxRoutingTest {
    private static final ZoneShape BOX = new ZoneShape.Box(new BlockPos(0, 0, 0), new BlockPos(9, 4, 9));
    private static final float MS = 0.0005f;
    private static final float HUNDREDTH = 0.005f;

    @Test
    void anEchoKeyCarriesEveryValue() {
        long key = ZoneFxRouting.echoKey(new Echo(0.12f, 0.25f, 0.4f, 0.6f, 0.3f, 0.35f));
        assertNotEquals(ZoneFxRouting.NO_ECHO, key);
        assertEquals(0.12f, ZoneFxRouting.echoDelay(key), MS);
        assertEquals(0.25f, ZoneFxRouting.echoLrDelay(key), MS);
        assertEquals(0.4f, ZoneFxRouting.echoDamping(key), HUNDREDTH);
        assertEquals(0.6f, ZoneFxRouting.echoFeedback(key), HUNDREDTH);
        assertEquals(0.3f, ZoneFxRouting.echoSpread(key), HUNDREDTH);
        assertEquals(0.35f, ZoneFxRouting.echoMix(key), 0.0005f);
    }

    @Test
    void theDefaultsMatchTheEfxDefaults() {
        long key = ZoneFxRouting.echoKey(Echo.OFF.withMix(Echo.DEFAULT_MIX));
        assertEquals(EXTEfx.AL_ECHO_DEFAULT_DELAY, ZoneFxRouting.echoDelay(key), MS);
        assertEquals(EXTEfx.AL_ECHO_DEFAULT_LRDELAY, ZoneFxRouting.echoLrDelay(key), MS);
        assertEquals(EXTEfx.AL_ECHO_DEFAULT_DAMPING, ZoneFxRouting.echoDamping(key), HUNDREDTH);
        assertEquals(EXTEfx.AL_ECHO_DEFAULT_FEEDBACK, ZoneFxRouting.echoFeedback(key), HUNDREDTH);
        assertEquals(EXTEfx.AL_ECHO_DEFAULT_SPREAD, ZoneFxRouting.echoSpread(key), HUNDREDTH);
    }

    @Test
    void outOfRangeValuesAreClampedToTheEfxRanges() {
        long high = ZoneFxRouting.echoKey(new Echo(9f, 9f, 9f, 9f, 9f, 9f));
        assertEquals(EXTEfx.AL_ECHO_MAX_DELAY, ZoneFxRouting.echoDelay(high));
        assertEquals(EXTEfx.AL_ECHO_MAX_LRDELAY, ZoneFxRouting.echoLrDelay(high));
        assertEquals(EXTEfx.AL_ECHO_MAX_DAMPING, ZoneFxRouting.echoDamping(high));
        assertEquals(EXTEfx.AL_ECHO_MAX_FEEDBACK, ZoneFxRouting.echoFeedback(high));
        assertEquals(EXTEfx.AL_ECHO_MAX_SPREAD, ZoneFxRouting.echoSpread(high));
        assertEquals(1f, ZoneFxRouting.echoMix(high));
        long low = ZoneFxRouting.echoKey(new Echo(-1f, Float.NaN, -3f, Float.NaN, -7f, 0.5f));
        assertEquals(EXTEfx.AL_ECHO_MIN_DELAY, ZoneFxRouting.echoDelay(low));
        assertEquals(EXTEfx.AL_ECHO_MIN_LRDELAY, ZoneFxRouting.echoLrDelay(low));
        assertEquals(EXTEfx.AL_ECHO_MIN_DAMPING, ZoneFxRouting.echoDamping(low));
        assertEquals(EXTEfx.AL_ECHO_MIN_FEEDBACK, ZoneFxRouting.echoFeedback(low));
        assertEquals(EXTEfx.AL_ECHO_MIN_SPREAD, ZoneFxRouting.echoSpread(low));
        assertEquals(EXTEfx.AL_ECHO_MIN_SPREAD, ZoneFxRouting.echoSpread(
                ZoneFxRouting.echoKey(new Echo(0.1f, 0.1f, 0.5f, 0.5f, Float.NaN, 0.5f))), "NaN spread");
    }

    @Test
    void anInaudibleEchoIsNoEcho() {
        assertEquals(ZoneFxRouting.NO_ECHO, ZoneFxRouting.echoKey(Echo.OFF));
        assertEquals(ZoneFxRouting.NO_ECHO, ZoneFxRouting.echoKey(Echo.OFF.withMix(0.0004f)));
        assertEquals(ZoneFxRouting.NO_ECHO, ZoneFxRouting.echoKey(Echo.OFF.withMix(Float.NaN)));
        assertEquals(ZoneFxRouting.NO_ECHO, ZoneFxRouting.echoKey(Echo.OFF.withMix(-1f)));
        // every value at its low end still packs to a non-zero key when the mix is audible
        assertNotEquals(ZoneFxRouting.NO_ECHO, ZoneFxRouting.echoKey(new Echo(0f, 0f, 0f, 0f, -1f, 0.001f)));
        assertEquals(0f, ZoneFxRouting.echoMix(ZoneFxRouting.NO_ECHO));
    }

    @Test
    void theShapeIgnoresOnlyTheMix() {
        Echo a = new Echo(0.05f, 0.2f, 0.3f, 0.4f, 0.5f, 0.2f);
        long k1 = ZoneFxRouting.echoKey(a);
        long k2 = ZoneFxRouting.echoKey(a.withMix(0.9f));
        assertNotEquals(k1, k2);
        assertEquals(ZoneFxRouting.echoShape(k1), ZoneFxRouting.echoShape(k2));
        assertEquals(0f, ZoneFxRouting.echoMix(ZoneFxRouting.echoShape(k1)));
        assertNotEquals(ZoneFxRouting.echoShape(k1),
                ZoneFxRouting.echoShape(ZoneFxRouting.echoKey(new Echo(0.05f, 0.2f, 0.3f, 0.41f, 0.5f, 0.2f))));
    }

    @Test
    void toneKeysPackFilterAndAmount() {
        for (ToneFilter f : ToneFilter.values()) {
            int key = ZoneFxRouting.toneKey(f, 0.7f);
            if (f == ToneFilter.NONE) {
                assertEquals(ZoneFxRouting.NO_TONE, key);
            } else {
                assertEquals(f, ZoneFxRouting.tone(key));
                assertEquals(0.7f, ZoneFxRouting.toneAmount(key), 0.0005f);
            }
        }
        assertEquals(ZoneFxRouting.NO_TONE, ZoneFxRouting.toneKey(ToneFilter.RADIO, 0f));
        assertEquals(ZoneFxRouting.NO_TONE, ZoneFxRouting.toneKey(ToneFilter.RADIO, Float.NaN));
        assertEquals(1f, ZoneFxRouting.toneAmount(ZoneFxRouting.toneKey(ToneFilter.THIN, 4f)));
        assertEquals(ToneFilter.NONE, ZoneFxRouting.tone(ZoneFxRouting.NO_TONE));
        assertEquals(ToneFilter.NONE, ZoneFxRouting.tone(99 << 16 | 5), "unknown ordinal");
    }

    @Test
    void eachEffectComesFromTheFirstZoneThatHasIt() {
        Echo echo = Echo.OFF.withMix(0.5f);
        AcousticZone reverbOnly = zone(new ZoneAcoustics(ReverbPreset.CAVE, 0.5f), 90);
        AcousticZone echoZone = zone(ZoneAcoustics.NONE.withEcho(echo), 60);
        AcousticZone filterZone = zone(ZoneAcoustics.NONE.withFilter(ToneFilter.MUFFLED, 0.5f), 40);
        AcousticZone both = zone(ZoneAcoustics.NONE.withEcho(echo.withMix(0.9f))
                .withFilter(ToneFilter.RADIO, 1f), 10);
        ObjectArrayList<AcousticZone> zones = new ObjectArrayList<>();
        assertEquals(ZoneFxRouting.NO_ECHO, ZoneFxRouting.bestEcho(zones));
        assertEquals(ZoneFxRouting.NO_TONE, ZoneFxRouting.bestTone(zones));
        zones.add(reverbOnly);
        zones.add(echoZone);
        zones.add(filterZone);
        zones.add(both);
        assertEquals(ZoneFxRouting.echoKey(echo), ZoneFxRouting.bestEcho(zones), "a zone without echo does not hide it");
        assertEquals(ZoneFxRouting.toneKey(ToneFilter.MUFFLED, 0.5f), ZoneFxRouting.bestTone(zones));
        assertEquals(ZoneFxRouting.NO_ECHO, ZoneFxRouting.echoOf(reverbOnly));
        assertEquals(ZoneFxRouting.NO_TONE, ZoneFxRouting.toneOf(echoZone));
        assertEquals(ToneFilter.RADIO, ZoneFxRouting.tone(ZoneFxRouting.toneOf(both)));
    }

    @Test
    void ownZoneThenEmitterThenListener() {
        long own = ZoneFxRouting.echoKey(Echo.OFF.withMix(0.1f));
        long emitter = ZoneFxRouting.echoKey(Echo.OFF.withMix(0.2f));
        long listener = ZoneFxRouting.echoKey(Echo.OFF.withMix(0.3f));
        long none = ZoneFxRouting.NO_ECHO;
        assertEquals(own, ZoneFxRouting.chooseEcho(own, emitter, listener));
        assertEquals(emitter, ZoneFxRouting.chooseEcho(none, emitter, listener));
        assertEquals(listener, ZoneFxRouting.chooseEcho(none, none, listener));
        assertEquals(none, ZoneFxRouting.chooseEcho(none, none, none));
        int t1 = ZoneFxRouting.toneKey(ToneFilter.MUFFLED, 1f);
        int t2 = ZoneFxRouting.toneKey(ToneFilter.RADIO, 1f);
        int t3 = ZoneFxRouting.toneKey(ToneFilter.THIN, 1f);
        int no = ZoneFxRouting.NO_TONE;
        assertEquals(t1, ZoneFxRouting.chooseTone(t1, t2, t3));
        assertEquals(t2, ZoneFxRouting.chooseTone(no, t2, t3));
        assertEquals(t3, ZoneFxRouting.chooseTone(no, no, t3));
        assertEquals(no, ZoneFxRouting.chooseTone(no, no, no));
    }

    @Test
    void routingAndMappingAllocateNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported());
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        ObjectArrayList<AcousticZone> zones = new ObjectArrayList<>();
        zones.add(zone(new ZoneAcoustics(ReverbPreset.CAVE, 0.4f), 90));
        zones.add(zone(ZoneAcoustics.NONE.withEcho(new Echo(0.2f, 0.1f, 0.3f, 0.7f, 0f, 0.4f)), 70));
        zones.add(zone(ZoneAcoustics.NONE.withFilter(ToneFilter.THIN, 0.6f), 10));
        double sink = 0;
        for (int i = 0; i < 20_000; i++) {
            sink += step(zones, i);
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 100_000; i++) {
            sink += step(zones, i);
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        System.out.println("AUDIO-PERF zone fx routing: 100000 choices allocated " + allocated + " bytes (" + sink + ")");
        assertTrue(allocated < 1024, "allocated " + allocated + " bytes");
    }

    /** One routing pass plus the parameter mapping the sound thread does for it. */
    private static double step(ObjectArrayList<AcousticZone> zones, int i) {
        long ownEcho = (i & 1) == 0 ? ZoneFxRouting.echoOf(zones.get(1)) : ZoneFxRouting.NO_ECHO;
        long echo = ZoneFxRouting.chooseEcho(ownEcho, ZoneFxRouting.bestEcho(zones), ZoneFxRouting.NO_ECHO);
        int tone = ZoneFxRouting.chooseTone(ZoneFxRouting.NO_TONE, ZoneFxRouting.bestTone(zones),
                ZoneFxRouting.NO_TONE);
        long shape = ZoneFxRouting.echoShape(echo);
        float occlusion = (i % 11) / 10f;
        return ZoneFxRouting.echoDelay(shape) + ZoneFxRouting.echoLrDelay(shape) + ZoneFxRouting.echoDamping(shape)
                + ZoneFxRouting.echoFeedback(shape) + ZoneFxRouting.echoSpread(shape) + ZoneFxRouting.echoMix(echo)
                + DirectFilterMix.gainLf(tone) + DirectFilterMix.gainHf(tone, occlusion)
                + DirectFilterMix.type(tone, occlusion).ordinal();
    }

    private static AcousticZone zone(ZoneAcoustics acoustics, int priority) {
        return AcousticZone.create(Fixtures.OWNER, "Steve", BOX).withPriority(priority).withAcoustics(acoustics);
    }
}
