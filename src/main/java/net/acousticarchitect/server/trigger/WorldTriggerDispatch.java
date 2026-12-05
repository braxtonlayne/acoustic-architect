package net.acousticarchitect.server.trigger;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.group.GroupState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

/**
 * Pure matching of a world event against the world event bindings of a dimension ({@link BindingTarget.World}), with
 * cooldowns, groups and chance. Allocation-free: it runs for every player death, respawn and advancement once the
 * dimension has a world binding.
 */
public final class WorldTriggerDispatch {
    private WorldTriggerDispatch() {
    }

    /** Receives each world binding that matched and passed cooldown, group and chance. */
    public interface WorldSink {
        void fire(AcousticBinding binding, BindingTrigger trigger);
    }

    /**
     * True if a world binding reacts to this event.
     *
     * @param positioned  the event happened at ({@code x}, {@code y}, {@code z}) (a raid, a player); false for events
     *                    of the whole dimension (thunder, night skipped), which every area matches
     * @param advancement the advancement earned (ADVANCEMENT_EARNED only, else ignored)
     * @param displayed   the advancement is shown in the advancement screen; an unfiltered binding ignores the
     *                    hidden ones (recipe unlocks, tab roots), a binding filtered on one id takes it either way
     */
    public static boolean matches(AcousticBinding binding, BindingTrigger trigger, boolean positioned, double x,
                                  double y, double z, @Nullable ResourceLocation advancement, boolean displayed) {
        if (!binding.hasTrigger(trigger) || !(binding.target() instanceof BindingTarget.World area)) {
            return false;
        }
        if (positioned && !area.covers(x, y, z)) {
            return false;
        }
        if (trigger == BindingTrigger.ADVANCEMENT_EARNED) {
            if (advancement == null) {
                return false;
            }
            return area.advancement() == null ? displayed : area.advancement().equals(advancement);
        }
        return true;
    }

    /**
     * Fires every world binding that matches the event ({@link #matches}), is off cooldown, is in an enabled group and
     * passes its chance roll (one roll per binding per event).
     *
     * @return the number fired
     */
    public static int fire(ObjectArrayList<AcousticBinding> world, BindingTrigger trigger, boolean positioned,
                           double x, double y, double z, @Nullable ResourceLocation advancement, boolean displayed,
                           GroupState groups, long gameTime, CooldownTracker cooldowns, RandomSource random,
                           WorldSink sink) {
        int fired = 0;
        for (int i = 0; i < world.size(); i++) {
            AcousticBinding b = world.get(i);
            if (matches(b, trigger, positioned, x, y, z, advancement, displayed)
                    && cooldowns.tryFire(b.id(), trigger, gameTime, b.cue().cooldownTicks())
                    && TriggerGate.allows(b, trigger, -1, groups, random)) {
                sink.fire(b, trigger);
                fired++;
            }
        }
        return fired;
    }
}
