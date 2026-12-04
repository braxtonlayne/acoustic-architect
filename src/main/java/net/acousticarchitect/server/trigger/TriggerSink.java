package net.acousticarchitect.server.trigger;

import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTrigger;

/** Receives bindings that passed matching and cooldown. {@code pos} is a {@code BlockPos.asLong} (0 for entities). */
public interface TriggerSink {
    void fire(AcousticBinding binding, BindingTrigger trigger, long pos, int analogPower);
}
