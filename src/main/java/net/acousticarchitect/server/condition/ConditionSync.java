package net.acousticarchitect.server.condition;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.predicate.PredicateBits;
import net.acousticarchitect.core.predicate.PredicateEvaluator;
import net.acousticarchitect.core.predicate.PredicateIndex;
import net.acousticarchitect.core.predicate.PredicateScheduler;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.s2c.PredicateBitsSync;
import net.acousticarchitect.network.s2c.PredicateTableSync;
import net.acousticarchitect.server.AcousticSavedData;
import net.acousticarchitect.server.trigger.TriggerRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Keeps each player's copy of the score and advancement conditions current. The client cannot read scores or most
 * advancements, so the server evaluates the distinct predicates of the player's dimension ({@link PredicateIndex})
 * and sends the id table when it changes plus a bitset of the true ids whenever that bitset changes.
 *
 * <p>Advancements are re-evaluated when a player's advancement progress changes (events mark the player dirty, handled
 * within 8 players per tick) and on login, respawn and dimension change. Scores have no change event, so a
 * {@link PredicateScheduler} pass revisits every player every 10 ticks within a fixed lookup budget per tick. A
 * dimension without predicates costs one integer compare per visited player. Server thread only.
 */
public final class ConditionSync {
    /** Players whose advancements are re-read per tick when events marked many of them. */
    static final int MAX_DIRTY_PER_TICK = 8;

    private static final Object2ObjectOpenHashMap<UUID, PlayerState> STATES = new Object2ObjectOpenHashMap<>();
    private static final ObjectArrayList<UUID> DIRTY = new ObjectArrayList<>();
    private static final Reference2ObjectOpenHashMap<PredicateIndex, FixedScores> FIXED =
            new Reference2ObjectOpenHashMap<>();
    private static final PredicateScheduler SCHEDULER = new PredicateScheduler();
    private static final ServerPredicateSource SOURCE = new ServerPredicateSource();
    private static long tick;
    private static long passId;
    private static int hint = 16;
    private static int nextHint;

    private ConditionSync() {
    }

    /** What one player's client has been sent. */
    private static final class PlayerState {
        final long[] current = new long[PredicateBits.WORDS];
        final long[] sent = new long[PredicateBits.WORDS];
        AcousticSavedData data;
        int tableVersion;
        boolean advancementsDirty = true;
        boolean queued;
    }

    /** The fixed-holder score results of one dimension, evaluated once per pass. */
    private static final class FixedScores {
        final long[] bits = new long[PredicateBits.WORDS];
        long pass = -1;
        int version = -1;
    }

    /** A player's advancements changed, or they joined, respawned or changed dimension. */
    public static void markDirty(ServerPlayer player) {
        PlayerState state = state(player);
        state.advancementsDirty = true;
        if (!state.queued) {
            state.queued = true;
            DIRTY.add(player.getUUID());
        }
    }

    public static void forget(UUID id) {
        STATES.remove(id);
        for (int i = DIRTY.size() - 1; i >= 0; i--) {
            if (DIRTY.get(i).equals(id)) {
                DIRTY.remove(i);
            }
        }
    }

    public static void clear() {
        STATES.clear();
        DIRTY.clear();
        FIXED.clear();
        passId = 0;
    }

    /**
     * Evaluates the score and advancement part of {@code conditions} directly against the player (no bitset), for
     * checks made on the server.
     */
    public static boolean passes(MinecraftServer server, ServerPlayer player, Conditions conditions) {
        if (!conditions.hasServerPredicates()) {
            return true;
        }
        SOURCE.begin(server, player);
        try {
            return PredicateEvaluator.test(conditions, SOURCE, player.getScoreboardName());
        } finally {
            SOURCE.end();
        }
    }

    /** Called at the end of every server tick. */
    public static void tick(MinecraftServer server) {
        tick++;
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        int handled = 0;
        while (!DIRTY.isEmpty() && handled++ < MAX_DIRTY_PER_TICK) {
            UUID id = DIRTY.remove(DIRTY.size() - 1);
            PlayerState state = STATES.get(id);
            ServerPlayer p = server.getPlayerList().getPlayer(id); // the current object: respawning replaces it
            if (state != null) {
                state.queued = false;
                if (p != null) {
                    refresh(server, p, state, false);
                }
            }
        }
        SCHEDULER.tick(tick, players.size(), hint);
        if (SCHEDULER.startsPass()) {
            passId++;
            hint = Math.max(1, nextHint);
            nextHint = 0;
        }
        int to = SCHEDULER.from() + SCHEDULER.count();
        for (int i = SCHEDULER.from(); i < to && i < players.size(); i++) {
            ServerPlayer p = players.get(i);
            refresh(server, p, state(p), true);
        }
    }

    private static PlayerState state(ServerPlayer player) {
        PlayerState state = STATES.get(player.getUUID());
        if (state == null) {
            state = new PlayerState();
            STATES.put(player.getUUID(), state);
        }
        return state;
    }

    /** Brings one player's table and bits up to date; {@code pass} also re-reads scores. */
    private static void refresh(MinecraftServer server, ServerPlayer player, PlayerState state, boolean pass) {
        AcousticSavedData data = TriggerRegistry.of(player.serverLevel()).data();
        PredicateIndex index = data.predicates();
        nextHint = Math.max(nextHint, index.size());
        boolean tableChanged = state.data != data || state.tableVersion != index.version();
        if (tableChanged) {
            if (state.data != null || index.size() > 0) {
                AANetwork.sendTo(player, PredicateTableSync.of(index));
            }
            state.data = data;
            state.tableVersion = index.version();
            Arrays.fill(state.current, 0L);
            Arrays.fill(state.sent, 0L); // the client zeroed its bits when it took the new table
            state.advancementsDirty = true;
        }
        if (index.size() > 0) {
            SOURCE.begin(server, player);
            try {
                if (index.advancementCount() > 0 && (pass || state.advancementsDirty)) {
                    PredicateEvaluator.evaluateAdvancements(index, SOURCE, state.current);
                }
                if (index.scoreCount() > 0 && (pass || tableChanged)) {
                    FixedScores fixed = fixedScores(index);
                    PredicateEvaluator.evaluateScores(index, SOURCE, player.getScoreboardName(), fixed.bits,
                            state.current);
                }
            } finally {
                SOURCE.end();
            }
        }
        state.advancementsDirty = false;
        if (PredicateBits.copyIfChanged(state.current, state.sent)) {
            AANetwork.sendTo(player, new PredicateBitsSync(Arrays.copyOf(state.current,
                    PredicateBits.wordsFor(index.highWater()))));
        }
    }

    /** Scores of fixed holders (the same for every player), evaluated once per pass and table version. */
    private static FixedScores fixedScores(PredicateIndex index) {
        FixedScores fixed = FIXED.get(index);
        if (fixed == null) {
            fixed = new FixedScores();
            FIXED.put(index, fixed);
        }
        if (fixed.pass != passId || fixed.version != index.version()) {
            PredicateEvaluator.evaluateFixedScores(index, SOURCE, fixed.bits);
            fixed.pass = passId;
            fixed.version = index.version();
        }
        return fixed;
    }
}
