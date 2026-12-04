package net.acousticarchitect.server.trigger;

import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.UUID;

/** Per-binding server-side cooldown on game time, so redstone clocks cannot flood players with cue packets. */
public final class CooldownTracker {
    private final Object2LongOpenHashMap<UUID> lastFired = new Object2LongOpenHashMap<>();

    /**
     * Records a firing and returns true if the binding is off cooldown; returns false (changing nothing) while it
     * is cooling down. A cooldown of 0 or less never suppresses and stores nothing.
     */
    public boolean tryFire(UUID bindingId, long gameTime, int cooldownTicks) {
        if (cooldownTicks <= 0) {
            return true;
        }
        long last = lastFired.getOrDefault(bindingId, Long.MIN_VALUE);
        if (last != Long.MIN_VALUE && gameTime >= last && gameTime - last < cooldownTicks) {
            return false;
        }
        lastFired.put(bindingId, gameTime);
        return true;
    }

    /** True if the binding would currently fire, without recording anything. */
    public boolean isReady(UUID bindingId, long gameTime, int cooldownTicks) {
        if (cooldownTicks <= 0) {
            return true;
        }
        long last = lastFired.getOrDefault(bindingId, Long.MIN_VALUE);
        return last == Long.MIN_VALUE || gameTime < last || gameTime - last >= cooldownTicks;
    }

    public void forget(UUID bindingId) {
        lastFired.removeLong(bindingId);
    }

    public void clear() {
        lastFired.clear();
    }

    public int size() {
        return lastFired.size();
    }
}
