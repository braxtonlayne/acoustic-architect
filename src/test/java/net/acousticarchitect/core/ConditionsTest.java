package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.core.cue.ConditionContext;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.TimeOfDay;
import net.acousticarchitect.core.cue.Weather;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class ConditionsTest {
    static final ResourceLocation OVERWORLD = CoreCodec.parseId("minecraft:overworld");
    static final ResourceLocation NETHER = CoreCodec.parseId("minecraft:the_nether");

    record Ctx(long dayTime, boolean raining, boolean thundering, int skyLight, int blockLight,
               ResourceLocation dimension, double y) implements ConditionContext {
        static Ctx at(long time) {
            return new Ctx(time, false, false, 0, 0, OVERWORLD, 64);
        }

        @Override
        public boolean biomeMatches(java.util.List<String> biomesOrTags) {
            return false;
        }

        @Override
        public boolean scoreMatches(net.acousticarchitect.core.predicate.ScoreCondition score) {
            return true;
        }

        @Override
        public boolean advancementMatches(net.minecraft.resources.ResourceLocation advancement, boolean done) {
            return true;
        }

    }

    private static Conditions time(TimeOfDay t) {
        return new Conditions(t, Weather.ANY, 15, 15, null, Conditions.Y_MIN, Conditions.Y_MAX);
    }

    private static Conditions weather(Weather w) {
        return new Conditions(TimeOfDay.ANY, w, 15, 15, null, Conditions.Y_MIN, Conditions.Y_MAX);
    }

    @Test
    void alwaysAcceptsEverything() {
        assertTrue(Conditions.ALWAYS.test(new Ctx(23999, true, true, 15, 15, NETHER, -2000)));
        assertTrue(Conditions.ALWAYS.isAlways());
        assertFalse(time(TimeOfDay.DAY).isAlways());
    }

    @Test
    void timeBandsPartitionTheDay() {
        for (long t = 0; t < 24000; t++) {
            Ctx c = Ctx.at(t);
            int hits = 0;
            hits += time(TimeOfDay.DAY).test(c) ? 1 : 0;
            hits += time(TimeOfDay.NIGHT).test(c) ? 1 : 0;
            hits += time(TimeOfDay.DAWN_DUSK).test(c) ? 1 : 0;
            assertEquals(1, hits, "tick " + t + " must be in exactly one band");
            assertTrue(time(TimeOfDay.ANY).test(c));
        }
    }

    @Test
    void timeBandEdges() {
        Conditions day = time(TimeOfDay.DAY);
        Conditions night = time(TimeOfDay.NIGHT);
        Conditions twilight = time(TimeOfDay.DAWN_DUSK);
        assertTrue(day.test(Ctx.at(0)));
        assertTrue(day.test(Ctx.at(10999)));
        assertFalse(day.test(Ctx.at(11000)));
        assertTrue(twilight.test(Ctx.at(11000)));
        assertTrue(twilight.test(Ctx.at(12999)));
        assertFalse(twilight.test(Ctx.at(13000)));
        assertTrue(night.test(Ctx.at(13000)));
        assertTrue(night.test(Ctx.at(21999)));
        assertFalse(night.test(Ctx.at(22000)));
        assertTrue(twilight.test(Ctx.at(22000)));
        assertTrue(twilight.test(Ctx.at(23999)));
        assertTrue(night.test(Ctx.at(24000 + 15000)), "times beyond one day wrap");
        assertTrue(day.test(Ctx.at(-1000 + 24000 * 3 + 5000)));
    }

    @Test
    void weather() {
        Ctx clear = new Ctx(0, false, false, 0, 0, OVERWORLD, 64);
        Ctx rain = new Ctx(0, true, false, 0, 0, OVERWORLD, 64);
        Ctx thunder = new Ctx(0, true, true, 0, 0, OVERWORLD, 64);
        Ctx thunderOnly = new Ctx(0, false, true, 0, 0, OVERWORLD, 64);
        assertTrue(weather(Weather.CLEAR).test(clear));
        assertFalse(weather(Weather.CLEAR).test(rain));
        assertFalse(weather(Weather.CLEAR).test(thunder));
        assertFalse(weather(Weather.RAIN).test(clear));
        assertTrue(weather(Weather.RAIN).test(rain));
        assertTrue(weather(Weather.RAIN).test(thunder), "thunder implies rain");
        assertTrue(weather(Weather.RAIN).test(thunderOnly));
        assertFalse(weather(Weather.THUNDER).test(rain));
        assertTrue(weather(Weather.THUNDER).test(thunder));
        assertTrue(weather(Weather.ANY).test(thunder));
    }

    @Test
    void lightLimits() {
        Conditions c = new Conditions(TimeOfDay.ANY, Weather.ANY, 4, 8, null, Conditions.Y_MIN, Conditions.Y_MAX);
        assertTrue(c.test(new Ctx(0, false, false, 4, 8, OVERWORLD, 0)));
        assertTrue(c.test(new Ctx(0, false, false, 0, 0, OVERWORLD, 0)));
        assertFalse(c.test(new Ctx(0, false, false, 5, 8, OVERWORLD, 0)));
        assertFalse(c.test(new Ctx(0, false, false, 4, 9, OVERWORLD, 0)));
    }

    @Test
    void dimensionAndY() {
        Conditions c = new Conditions(TimeOfDay.ANY, Weather.ANY, 15, 15, NETHER, 10, 20);
        assertTrue(c.test(new Ctx(0, false, false, 0, 0, NETHER, 10)));
        assertTrue(c.test(new Ctx(0, false, false, 0, 0, NETHER, 20)));
        assertTrue(c.test(new Ctx(0, false, false, 0, 0, NETHER, 15.5)));
        assertFalse(c.test(new Ctx(0, false, false, 0, 0, NETHER, 9.99)));
        assertFalse(c.test(new Ctx(0, false, false, 0, 0, NETHER, 20.01)));
        assertFalse(c.test(new Ctx(0, false, false, 0, 0, OVERWORLD, 15)));
    }

    @Test
    void allChecksAreAndCombined() {
        Conditions c = new Conditions(TimeOfDay.NIGHT, Weather.RAIN, 7, 3, OVERWORLD, 50, 80);
        Ctx ok = new Ctx(15000, true, false, 7, 3, OVERWORLD, 64);
        assertTrue(c.test(ok));
        assertFalse(c.test(new Ctx(5000, true, false, 7, 3, OVERWORLD, 64)));
        assertFalse(c.test(new Ctx(15000, false, false, 7, 3, OVERWORLD, 64)));
        assertFalse(c.test(new Ctx(15000, true, false, 8, 3, OVERWORLD, 64)));
        assertFalse(c.test(new Ctx(15000, true, false, 7, 4, OVERWORLD, 64)));
        assertFalse(c.test(new Ctx(15000, true, false, 7, 3, NETHER, 64)));
        assertFalse(c.test(new Ctx(15000, true, false, 7, 3, OVERWORLD, 49)));
    }

    @Test
    void sanitizedClampsRanges() {
        Conditions c = new Conditions(TimeOfDay.DAY, Weather.CLEAR, 99, -4, NETHER, 9000, -9000).sanitized();
        assertEquals(15, c.maxSkyLight());
        assertEquals(0, c.maxBlockLight());
        assertEquals(Conditions.Y_MAX, c.minY());
        assertEquals(Conditions.Y_MAX, c.maxY());
        Conditions d = new Conditions(TimeOfDay.DAY, Weather.CLEAR, 1, 1, null, 30, -30).sanitized();
        assertEquals(30, d.minY());
        assertEquals(30, d.maxY(), "max never below min");
    }
}
