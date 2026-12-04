package net.acousticarchitect.server.trigger;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.BindingTrigger;

/**
 * Server-side cooldown on game time, so redstone clocks cannot flood players with cue packets. Each trigger of a
 * binding cools down on its own: a hurt cue does not hold back the same binding's death cue, and a rising edge does
 * not hold back the falling edge.
 *
 * <p>A binding's last-fired times live in one {@code long[]} indexed by trigger ordinal, created the first time the
 * binding fires with a cooldown; after that a check allocates nothing.
 */
public final class CooldownTracker {
    private static final int TRIGGERS = BindingTrigger.values().length;
    private static final long NEVER = Long.MIN_VALUE;

    private final Object2ObjectOpenHashMap<UUID, long[]> lastFired = new Object2ObjectOpenHashMap<>();

    /**
     * Records a firing and returns true if this trigger of the binding is off cooldown; returns false (changing
     * nothing) while it is cooling down. A cooldown of 0 or less never suppresses and stores nothing.
     */
    public boolean tryFire(UUID bindingId, BindingTrigger trigger, long gameTime, int cooldownTicks) {
        if (cooldownTicks <= 0) {
            return true;
        }
        long[] times = lastFired.get(bindingId);
        if (times != null && coolingDown(times[trigger.ordinal()], gameTime, cooldownTicks)) {
            return false;
        }
        if (times == null) {
            times = new long[TRIGGERS];
            Arrays.fill(times, NEVER);
            lastFired.put(bindingId, times);
        }
        times[trigger.ordinal()] = gameTime;
        return true;
    }

    /** True if this trigger of the binding would currently fire, without recording anything. */
    public boolean isReady(UUID bindingId, BindingTrigger trigger, long gameTime, int cooldownTicks) {
        if (cooldownTicks <= 0) {
            return true;
        }
        @Nullable long[] times = lastFired.get(bindingId);
        return times == null || !coolingDown(times[trigger.ordinal()], gameTime, cooldownTicks);
    }

    /** A clock that went backwards (a world time reset) never locks a trigger out. */
    private static boolean coolingDown(long last, long gameTime, int cooldownTicks) {
        return last != NEVER && gameTime >= last && gameTime - last < cooldownTicks;
    }

    /** Drops every trigger's cooldown for a removed binding. */
    public void forget(UUID bindingId) {
        lastFired.remove(bindingId);
    }

    public void clear() {
        lastFired.clear();
    }

    /** Number of bindings with a recorded firing. */
    public int size() {
        return lastFired.size();
    }
}
