package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.acousticarchitect.core.cue.ConditionContext;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.TimeOfDay;
import net.acousticarchitect.core.cue.Weather;
import net.acousticarchitect.core.predicate.AdvancementPredicate;
import net.acousticarchitect.core.predicate.PredicateBits;
import net.acousticarchitect.core.predicate.PredicateEvaluator;
import net.acousticarchitect.core.predicate.PredicateIndex;
import net.acousticarchitect.core.predicate.PredicateScheduler;
import net.acousticarchitect.core.predicate.PredicateSource;
import net.acousticarchitect.core.predicate.PredicateTable;
import net.acousticarchitect.core.predicate.ScoreCondition;
import net.acousticarchitect.core.predicate.ServerPredicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Score and advancement conditions: data, predicate ids, bitset sync, the budgeted scheduler and evaluation. */
class ServerConditionsTest {
    private static final ResourceLocation ADV = CoreCodec.parseId("minecraft:story/mine_stone");
    private static final ResourceLocation ADV2 = CoreCodec.parseId("minecraft:nether/root");
    private static final ScoreCondition OWN = new ScoreCondition("phase", "", 2, 4);
    private static final ScoreCondition GLOBAL = new ScoreCondition("boss", "#global", 1, 1);

    private static long allocated() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
                .getThreadAllocatedBytes(Thread.currentThread().getId());
    }

    private static Conditions withScore(ScoreCondition s) {
        return Conditions.ALWAYS.withScore(s);
    }

    private static Conditions withAdv(ResourceLocation id, boolean done) {
        return Conditions.ALWAYS.withAdvancement(id, done);
    }

    // ---- data ------------------------------------------------------------------------------------------------

    @Test
    void roundTripsOnWireAndNbt() {
        Conditions c = Fixtures.richConditions().withScore(GLOBAL).withAdvancement(ADV, false);
        assertEquals(GLOBAL, c.score());
        assertEquals(ADV, c.advancement());
        assertFalse(c.advancementDone());
        assertEquals(c, Fixtures.wireRoundTrip(c, Conditions::write, Conditions::read));
        assertEquals(c, Conditions.load(c.save()));
        Conditions done = Conditions.ALWAYS.withScore(OWN).withAdvancement(ADV2, true);
        assertEquals(done, Fixtures.wireRoundTrip(done, Conditions::write, Conditions::read));
        assertEquals(done, Conditions.load(done.save()));
        assertTrue(done.advancementDone());
        assertTrue(done.hasServerPredicates());
        assertFalse(Conditions.ALWAYS.hasServerPredicates());
    }

    @Test
    void oldDataLoadsWithoutThem() {
        CompoundTag old = Conditions.ALWAYS.save();
        assertFalse(old.contains("score"));
        assertFalse(old.contains("advancement"));
        assertFalse(old.contains("advancementDone"));
        Conditions c = Conditions.load(old);
        assertNull(c.score());
        assertNull(c.advancement());
        assertTrue(c.isAlways());
        // Unset conditions add no keys, so older mod versions read the new data too.
        assertEquals(old, c.save());
    }

    @Test
    void advancementFlagWithoutAdvancementIsDropped() {
        Conditions c = new Conditions(TimeOfDay.ANY, Weather.ANY, 15, 15, null, Conditions.Y_MIN, Conditions.Y_MAX,
                List.of(), null, null, true);
        assertFalse(c.advancementDone());
        assertTrue(c.isAlways());
    }

    @Test
    void sanitizedValidatesTheScoreCondition() {
        Conditions long1 = Conditions.ALWAYS.withScore(new ScoreCondition("o".repeat(40), "h".repeat(100), 9, -3));
        ScoreCondition s = long1.sanitized().score();
        assertEquals(ScoreCondition.MAX_OBJECTIVE, s.objective().length());
        assertEquals(ScoreCondition.MAX_HOLDER, s.holder().length());
        assertEquals(-3, s.min());
        assertEquals(9, s.max());
        assertNull(Conditions.ALWAYS.withScore(new ScoreCondition("  ", "x", 0, 1)).sanitized().score());
        Conditions adv = withAdv(ADV, false).sanitized();
        assertEquals(ADV, adv.advancement());
        assertFalse(adv.advancementDone());
    }

    @Test
    void missingScoreBoundsMeanOpenEnded() {
        CompoundTag tag = new CompoundTag();
        tag.putString("objective", "kills");
        ScoreCondition s = ScoreCondition.load(tag);
        assertTrue(s.inRange(0) && s.inRange(Integer.MAX_VALUE) && s.inRange(Integer.MIN_VALUE));
        assertTrue(s.isOwn());
    }

    // ---- predicate ids -----------------------------------------------------------------------------------------

    @Test
    void indexDedupesAndReusesIds() {
        PredicateIndex index = new PredicateIndex();
        int a = index.add(OWN);
        int b = index.add(new AdvancementPredicate(ADV, true));
        assertEquals(0, a);
        assertEquals(1, b);
        assertEquals(a, index.add(new ScoreCondition("phase", "", 2, 4)), "equal predicates share an id");
        assertEquals(2, index.size());
        assertEquals(2, index.refCount(a));
        int version = index.version();
        index.remove(OWN);
        assertEquals(version, index.version(), "a reference drop that keeps the id does not change the table");
        assertEquals(1, index.refCount(a));
        index.remove(OWN);
        assertEquals(1, index.size());
        assertEquals(2, index.highWater(), "the advancement still holds id 1");
        assertTrue(index.version() != version);
        assertEquals(-1, index.idOf(OWN));
        int c = index.add(GLOBAL);
        assertEquals(0, c, "the freed id is reused");
        assertEquals(1, index.scoreCount());
        assertEquals(1, index.advancementCount());
        index.remove(new ScoreCondition("never", "", 0, 0)); // unknown: ignored
        assertEquals(2, index.size());
    }

    @Test
    void indexFollowsConditionsAndCapsAtMax() {
        PredicateIndex index = new PredicateIndex();
        Conditions both = withScore(OWN).withAdvancement(ADV, false);
        index.add(both);
        index.add(withScore(OWN));
        assertEquals(2, index.size());
        index.remove(both);
        assertEquals(1, index.size());
        index.remove(withScore(OWN));
        assertEquals(0, index.size());
        assertEquals(0, index.highWater());
        for (int i = 0; i < PredicateIndex.MAX_PREDICATES; i++) {
            assertTrue(index.add(new ScoreCondition("o", "h" + i, 0, 1)) >= 0);
        }
        assertEquals(-1, index.add(new ScoreCondition("o", "overflow", 0, 1)));
        assertEquals(PredicateIndex.MAX_PREDICATES, index.size());
    }

    @Test
    void tableMessageRoundTrips() {
        PredicateIndex index = new PredicateIndex();
        index.add(OWN);
        index.add(new AdvancementPredicate(ADV, false));
        index.add(GLOBAL);
        index.remove(OWN);
        List<ServerPredicate> sent = new ArrayList<>();
        int[] ids = new int[2];
        int n = 0;
        for (int id = 0; id < index.highWater(); id++) {
            if (index.predicate(id) != null) {
                ids[n++] = id;
                sent.add(index.predicate(id));
            }
        }
        net.minecraft.network.FriendlyByteBuf buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        for (ServerPredicate p : sent) {
            ServerPredicate.write(buf, p);
        }
        for (ServerPredicate p : sent) {
            assertEquals(p, ServerPredicate.read(buf));
        }
        assertEquals(0, buf.readableBytes());
    }

    // ---- bitset sync ---------------------------------------------------------------------------------------------

    @Test
    void bitsAreSentOnlyOnChange() {
        long[] current = new long[PredicateBits.WORDS];
        long[] sent = new long[PredicateBits.WORDS];
        assertFalse(PredicateBits.copyIfChanged(current, sent), "nothing true, nothing sent");
        PredicateBits.set(current, 70, true);
        assertTrue(PredicateBits.copyIfChanged(current, sent));
        assertTrue(PredicateBits.get(sent, 70));
        assertFalse(PredicateBits.copyIfChanged(current, sent), "unchanged since the last send");
        PredicateBits.set(current, 70, false);
        PredicateBits.set(current, 3, true);
        assertTrue(PredicateBits.copyIfChanged(current, sent));
        assertFalse(PredicateBits.get(sent, 70));
        assertFalse(PredicateBits.copyIfChanged(current, sent));
        assertEquals(0, PredicateBits.wordsFor(0));
        assertEquals(1, PredicateBits.wordsFor(64));
        assertEquals(2, PredicateBits.wordsFor(65));
        assertEquals(PredicateBits.WORDS, PredicateBits.wordsFor(PredicateIndex.MAX_PREDICATES));
    }

    // ---- scheduler -------------------------------------------------------------------------------------------------

    @Test
    void schedulerVisitsEveryPlayerOncePerPassWithinTheBudget() {
        PredicateScheduler s = new PredicateScheduler();
        int players = 100;
        int checks = 64; // 256 / 64 = 4 players per tick
        Set<Integer> seen = new HashSet<>();
        long start = 1000;
        int passTicks = 0;
        int firstVisitTick = -1;
        for (int t = 0; t < 40; t++) {
            s.tick(start + t, players, checks);
            assertTrue(s.count() <= 4, "budget exceeded: " + s.count());
            if (s.count() > 0) {
                if (firstVisitTick < 0) {
                    firstVisitTick = t;
                    assertTrue(s.startsPass());
                }
                passTicks++;
                for (int i = s.from(); i < s.from() + s.count(); i++) {
                    assertTrue(seen.add(i), "player " + i + " visited twice in one pass");
                }
            }
            if (!s.active() && !seen.isEmpty()) {
                break;
            }
        }
        assertEquals(100, seen.size());
        assertEquals(25, passTicks);
    }

    @Test
    void schedulerRunsOnTheCadenceAndIdlesWithoutPlayers() {
        PredicateScheduler s = new PredicateScheduler();
        List<Long> starts = new ArrayList<>();
        for (long t = 0; t < 100; t++) {
            s.tick(t, 3, 1);
            if (s.startsPass()) {
                starts.add(t);
                assertEquals(3, s.count(), "a few cheap checks fit one tick");
            }
        }
        for (int i = 1; i < starts.size(); i++) {
            assertEquals(PredicateScheduler.PERIOD, starts.get(i) - starts.get(i - 1));
        }
        assertEquals(10, starts.size());
        PredicateScheduler idle = new PredicateScheduler();
        for (long t = 0; t < 50; t++) {
            idle.tick(t, 0, 1);
            assertEquals(0, idle.count());
        }
        // Huge predicate counts still make progress: at least one player per tick.
        PredicateScheduler heavy = new PredicateScheduler();
        heavy.tick(500, 5, 100_000);
        assertEquals(1, heavy.count());
    }

    @Test
    void schedulerSurvivesPlayersLeavingMidPass() {
        PredicateScheduler s = new PredicateScheduler();
        s.tick(100, 20, 128); // 2 per tick
        assertEquals(2, s.count());
        s.tick(101, 2, 128); // list shrank to the cursor
        assertEquals(0, s.count());
        assertFalse(s.active());
    }

    // ---- evaluation --------------------------------------------------------------------------------------------------

    /** A scoreboard and advancement set the tests control. */
    private static class FakeSource implements PredicateSource {
        final Map<String, Integer> scores = new HashMap<>();
        final Set<ResourceLocation> done = new HashSet<>();
        int lookups;

        @Override
        public boolean scoreInRange(String objective, String holder, int min, int max) {
            lookups++;
            Integer v = scores.get(objective + "/" + holder);
            return v != null && v >= min && v <= max;
        }

        @Override
        public boolean advancementDone(ResourceLocation advancement) {
            return done.contains(advancement);
        }
    }

    @Test
    void evaluatorFillsOwnAndFixedScoresAndAdvancements() {
        PredicateIndex index = new PredicateIndex();
        int own = index.add(OWN);
        int global = index.add(GLOBAL);
        int adv = index.add(new AdvancementPredicate(ADV, false));
        int advDone = index.add(new AdvancementPredicate(ADV, true));
        FakeSource src = new FakeSource();
        src.scores.put("phase/Steve", 3);
        src.scores.put("boss/#global", 1);
        long[] fixed = new long[PredicateBits.WORDS];
        long[] bits = new long[PredicateBits.WORDS];

        PredicateEvaluator.evaluateFixedScores(index, src, fixed);
        assertEquals(1, src.lookups, "one fixed holder is looked up once");
        int lookups = PredicateEvaluator.evaluateScores(index, src, "Steve", fixed, bits);
        assertEquals(1, lookups, "only own-score predicates cost a lookup per player");
        PredicateEvaluator.evaluateScores(index, src, "Alex", fixed, bits);
        assertFalse(PredicateBits.get(bits, own), "Alex has no phase score");
        PredicateEvaluator.evaluateScores(index, src, "Steve", fixed, bits);
        assertTrue(PredicateBits.get(bits, own));
        assertTrue(PredicateBits.get(bits, global));
        src.scores.put("phase/Steve", 5);
        PredicateEvaluator.evaluateScores(index, src, "Steve", fixed, bits);
        assertFalse(PredicateBits.get(bits, own), "5 is outside 2..4");

        PredicateEvaluator.evaluateAdvancements(index, src, bits);
        assertTrue(PredicateBits.get(bits, adv));
        assertFalse(PredicateBits.get(bits, advDone));
        assertTrue(PredicateBits.get(bits, global), "advancement pass leaves score bits alone");
        src.done.add(ADV);
        PredicateEvaluator.evaluateAdvancements(index, src, bits);
        assertFalse(PredicateBits.get(bits, adv));
        assertTrue(PredicateBits.get(bits, advDone));

        index.remove(GLOBAL);
        PredicateEvaluator.evaluateScores(index, src, "Steve", fixed, bits);
        assertFalse(PredicateBits.get(bits, global), "a freed id's bit is cleared");
    }

    @Test
    void directServerEvaluationMatchesTheBitset() {
        FakeSource src = new FakeSource();
        src.scores.put("phase/Steve", 3);
        Conditions c = withScore(OWN).withAdvancement(ADV, false);
        assertTrue(PredicateEvaluator.test(c, src, "Steve"));
        assertFalse(PredicateEvaluator.test(c, src, "Alex"));
        src.done.add(ADV);
        assertFalse(PredicateEvaluator.test(c, src, "Steve"));
        assertTrue(PredicateEvaluator.test(Conditions.ALWAYS, src, "Steve"));
        assertTrue(PredicateEvaluator.test(withScore(GLOBAL), src, "Steve") == false);
        src.scores.put("boss/#global", 1);
        assertTrue(PredicateEvaluator.test(withScore(GLOBAL), src, "Whoever"));
    }

    /** A context answering score and advancement conditions from a synced {@link PredicateTable}. */
    private record TableCtx(PredicateTable table) implements ConditionContext {
        @Override
        public long dayTime() {
            return 0;
        }

        @Override
        public boolean raining() {
            return false;
        }

        @Override
        public boolean thundering() {
            return false;
        }

        @Override
        public int skyLight() {
            return 0;
        }

        @Override
        public int blockLight() {
            return 0;
        }

        @Override
        public ResourceLocation dimension() {
            return CoreCodec.parseId("minecraft:overworld");
        }

        @Override
        public double y() {
            return 64;
        }

        @Override
        public boolean biomeMatches(List<String> biomesOrTags) {
            return true;
        }

        @Override
        public boolean scoreMatches(ScoreCondition score) {
            return table.score(score);
        }

        @Override
        public boolean advancementMatches(ResourceLocation advancement, boolean done) {
            return table.advancement(advancement, done);
        }
    }

    private static PredicateTable syncedTable(PredicateIndex index, long[] bits) {
        PredicateTable table = new PredicateTable();
        List<ServerPredicate> list = new ArrayList<>();
        int[] ids = new int[index.size()];
        int n = 0;
        for (int id = 0; id < index.highWater(); id++) {
            if (index.predicate(id) != null) {
                ids[n++] = id;
                list.add(index.predicate(id));
            }
        }
        table.replace(ids, list);
        table.setBits(bits);
        return table;
    }

    @Test
    void conditionsTestAnswersFromTheSyncedBitset() {
        PredicateIndex index = new PredicateIndex();
        Conditions score = withScore(OWN);
        Conditions notDone = withAdv(ADV, false);
        Conditions done = withAdv(ADV, true);
        Conditions both = score.withAdvancement(ADV2, true);
        for (Conditions c : List.of(score, notDone, done, both)) {
            index.add(c);
        }
        long[] bits = new long[PredicateBits.WORDS];
        PredicateTable table = syncedTable(index, bits);
        TableCtx ctx = new TableCtx(table);
        assertFalse(score.test(ctx));
        assertTrue(notDone.test(ctx) == false, "not synced as true yet");
        assertTrue(Conditions.ALWAYS.test(ctx), "conditions without server parts ignore the table");

        PredicateBits.set(bits, index.idOf(OWN), true);
        PredicateBits.set(bits, index.idOf(new AdvancementPredicate(ADV, false)), true);
        table.setBits(bits);
        assertTrue(score.test(ctx));
        assertTrue(notDone.test(ctx));
        assertFalse(done.test(ctx));
        assertFalse(both.test(ctx), "needs both bits");
        PredicateBits.set(bits, index.idOf(new AdvancementPredicate(ADV2, true)), true);
        table.setBits(bits);
        assertTrue(both.test(ctx));

        // A new table (dimension change) forgets every bit until the next bits message.
        table.replace(new int[0], List.of());
        assertFalse(score.test(ctx));
        assertEquals(0, table.size());
        table.clear();
    }

    @Test
    void evaluationAndSchedulerAreAllocationFree() {
        PredicateIndex index = new PredicateIndex();
        for (int i = 0; i < 8; i++) {
            index.add(new ScoreCondition("o" + i, i % 2 == 0 ? "" : "#h" + i, 0, i));
            index.add(new AdvancementPredicate(CoreCodec.parseId("minecraft:adv" + i), i % 2 == 0));
        }
        Conditions c = withScore(new ScoreCondition("o0", "", 0, 0)).withAdvancement(CoreCodec.parseId("minecraft:adv1"), false);
        FakeSource src = new FakeSource() {
            @Override
            public boolean scoreInRange(String objective, String holder, int min, int max) {
                return objective.length() == 2 && min <= max;
            }
        };
        long[] fixed = new long[PredicateBits.WORDS];
        long[] bits = new long[PredicateBits.WORDS];
        long[] sent = new long[PredicateBits.WORDS];
        PredicateTable table = syncedTable(index, bits);
        TableCtx ctx = new TableCtx(table);
        PredicateScheduler scheduler = new PredicateScheduler();
        long sink = 0;
        for (int i = 0; i < 30_000; i++) { // warm up
            sink += pass(index, src, fixed, bits, sent, table, ctx, c, scheduler, i);
        }
        for (int i = 0; i < 10; i++) {
            allocated();
        }
        long probe = allocated();
        long overhead = allocated() - probe;
        long before = allocated();
        for (int i = 0; i < 200_000; i++) {
            sink += pass(index, src, fixed, bits, sent, table, ctx, c, scheduler, 30_000 + i);
        }
        long bytes = allocated() - before - overhead;
        System.out.println("server condition paths allocated " + bytes + " bytes (sink " + sink + ")");
        assertTrue(bytes < 1024, "allocated " + bytes + " bytes");
    }

    private static long pass(PredicateIndex index, PredicateSource src, long[] fixed, long[] bits, long[] sent,
                             PredicateTable table, TableCtx ctx, Conditions c, PredicateScheduler scheduler, long tick) {
        long sink = 0;
        scheduler.tick(tick, 40, 8);
        sink += scheduler.count();
        if (scheduler.startsPass()) {
            PredicateEvaluator.evaluateFixedScores(index, src, fixed);
        }
        sink += PredicateEvaluator.evaluateScores(index, src, "Steve", fixed, bits);
        PredicateEvaluator.evaluateAdvancements(index, src, bits);
        sink += PredicateBits.copyIfChanged(bits, sent) ? 1 : 0;
        table.setBits(bits);
        sink += c.test(ctx) ? 1 : 0;
        sink += PredicateEvaluator.test(c, src, "Steve") ? 1 : 0;
        return sink;
    }
}
