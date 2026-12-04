package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import net.acousticarchitect.core.cue.LayerRule;
import org.junit.jupiter.api.Test;

/** Layer rules of LAYERED cues: evaluation, combat memory, the stem fader, and zero allocation per tick. */
class LayerStateTest {
    @Test
    void everyRuleFollowsItsFlagAndPairsAreComplementary() {
        LayerState s = new LayerState();
        for (int bits = 0; bits < 16; bits++) {
            s.night = (bits & 1) != 0;
            s.raining = (bits & 2) != 0;
            s.underwater = (bits & 4) != 0;
            s.inCombat = (bits & 8) != 0;
            assertTrue(s.isActive(LayerRule.ALWAYS));
            assertEquals(s.inCombat, s.isActive(LayerRule.COMBAT));
            assertEquals(!s.inCombat, s.isActive(LayerRule.NOT_COMBAT));
            assertEquals(s.night, s.isActive(LayerRule.NIGHT));
            assertEquals(!s.night, s.isActive(LayerRule.DAY));
            assertEquals(s.raining, s.isActive(LayerRule.RAIN));
            assertEquals(!s.raining, s.isActive(LayerRule.CLEAR));
            assertEquals(s.underwater, s.isActive(LayerRule.UNDERWATER));
        }
    }

    @Test
    void nightIsTheNightBandOfAnyDay() {
        LayerState s = new LayerState();
        s.setWorld(6000L, false, false);
        assertFalse(s.night);
        s.setWorld(13000L, true, true);
        assertTrue(s.night);
        assertTrue(s.raining);
        assertTrue(s.underwater);
        s.setWorld(21999L, false, false);
        assertTrue(s.night);
        s.setWorld(22000L, false, false);
        assertFalse(s.night, "dawn counts as day");
        s.setWorld(24000L * 5 + 15000L, false, false);
        assertTrue(s.night, "day time counts up across days");
        s.setWorld(-9000L, false, false);
        assertTrue(s.night, "15000 after normalising");
    }

    @Test
    void beingHurtMeansCombatForTenSeconds() {
        LayerState s = new LayerState();
        s.setCombat(100L, false);
        assertFalse(s.inCombat, "never hurt");
        s.setCombat(100L, true);
        assertTrue(s.inCombat, "a hostile mob is attacking");
        s.noteHurt(1000L);
        s.setCombat(1000L + LayerState.HURT_MEMORY_TICKS - 1, false);
        assertTrue(s.inCombat);
        s.setCombat(1000L + LayerState.HURT_MEMORY_TICKS, false);
        assertFalse(s.inCombat);
        s.noteHurt(5000L);
        s.reset();
        s.setCombat(5001L, false);
        assertFalse(s.inCombat, "reset forgets the hurt");
        assertTrue(LayerState.needsCombat(LayerRule.COMBAT) && LayerState.needsCombat(LayerRule.NOT_COMBAT));
        assertFalse(LayerState.needsCombat(LayerRule.NIGHT));
    }

    @Test
    void faderRampsOverOnePointFiveSecondsAndTurnsAroundWithoutAJump() {
        assertEquals(30, LayerState.FADE_TICKS, "1.5 s");
        LayerFader f = new LayerFader();
        assertEquals(1f, f.gain(), "a plain sound is fully on");
        f.snap(false);
        assertEquals(0f, f.gain());
        f.setTarget(true);
        for (int i = 0; i < 15; i++) {
            f.tick();
        }
        assertEquals(0.5f, f.gain(), 1e-4f);
        f.setTarget(false);
        f.tick();
        assertEquals(0.5f - 1f / 30, f.gain(), 1e-4f, "turns around from where it was");
        for (int i = 0; i < 40; i++) {
            f.tick();
        }
        assertEquals(0f, f.gain());
        assertFalse(f.targetOn());
        f.snap(true);
        assertEquals(1f, f.gain());
        f.tick();
        assertEquals(1f, f.gain(), "stays at the target");
    }

    @Test
    void perTickEvaluationAllocatesNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported());
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        LayerState s = new LayerState();
        LayerFader[] faders = new LayerFader[4];
        for (int i = 0; i < faders.length; i++) {
            faders[i] = new LayerFader();
        }
        LayerRule[] rules = LayerRule.values();
        int sink = 0;
        for (int round = 0; round < 2; round++) {
            long before = bean.getThreadAllocatedBytes(tid);
            for (long tick = 0; tick < 200_000; tick++) {
                if (tick % 37 == 0) {
                    s.noteHurt(tick);
                }
                if (tick % LayerState.INTERVAL_TICKS == 0) {
                    s.setWorld(tick * 7, (tick & 64) != 0, (tick & 128) != 0);
                    s.setCombat(tick, (tick & 256) != 0);
                    for (int i = 0; i < faders.length; i++) {
                        faders[i].setTarget(s.isActive(rules[(int) ((tick / 10 + i) % rules.length)]));
                    }
                }
                for (int i = 0; i < faders.length; i++) {
                    faders[i].tick();
                    sink += faders[i].gain() > 0.5f ? 1 : 0;
                }
            }
            long allocated = bean.getThreadAllocatedBytes(tid) - before;
            if (round == 1) {
                assertTrue(allocated < 1024, "200k ticks allocated " + allocated + " bytes");
            }
        }
        assertTrue(sink > 0);
    }
}
