package net.acousticarchitect.server.trigger;

import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import javax.annotation.Nullable;
import net.acousticarchitect.server.AcousticSavedData;
import net.minecraft.server.level.ServerLevel;

/** The {@link LevelTriggerState} of each loaded dimension, plus the cooldowns and aggro episodes shared by all. */
public final class TriggerRegistry {
    private static final Reference2ObjectOpenHashMap<ServerLevel, LevelTriggerState> STATES =
            new Reference2ObjectOpenHashMap<>();
    private static final CooldownTracker COOLDOWNS = new CooldownTracker();
    private static final AggroTracker AGGRO = new AggroTracker();
    /** One-entry cache: block updates in a busy dimension all hit the same level. */
    @Nullable
    private static ServerLevel lastLevel;
    @Nullable
    private static LevelTriggerState lastState;

    private TriggerRegistry() {
    }

    /** The state for a dimension, created on first use. Server thread only. */
    public static LevelTriggerState of(ServerLevel level) {
        if (level == lastLevel && lastState != null) {
            return lastState;
        }
        LevelTriggerState state = STATES.get(level);
        if (state == null) {
            state = new LevelTriggerState(level, AcousticSavedData.get(level), COOLDOWNS);
            STATES.put(level, state);
        }
        lastLevel = level;
        lastState = state;
        return state;
    }

    public static CooldownTracker cooldowns() {
        return COOLDOWNS;
    }

    public static AggroTracker aggro() {
        return AGGRO;
    }

    /** Drops a dimension's state (the level unloaded). */
    public static void remove(ServerLevel level) {
        STATES.remove(level);
        if (lastLevel == level) {
            lastLevel = null;
            lastState = null;
        }
    }

    /** Server stopped. */
    public static void clear() {
        STATES.clear();
        lastLevel = null;
        lastState = null;
        COOLDOWNS.clear();
        AGGRO.clear();
    }
}
