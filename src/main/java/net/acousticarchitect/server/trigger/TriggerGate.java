package net.acousticarchitect.server.trigger;

import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.group.GroupState;
import net.minecraft.util.RandomSource;

/**
 * The last check before a fired binding is sent to players: its group must be switched on and its cue's chance roll
 * must pass. The server rolls once per fire, so every player hears the same outcome. Allocation-free.
 */
public final class TriggerGate {
    private TriggerGate() {
    }

    /**
     * True if the fired binding plays. A disabled group never plays and does not roll; a cue with chance 1 never
     * rolls either, so {@code random} only advances for chancy cues. An analog update with power 0 (which tells
     * clients to stop) always passes: skipping it would leave the sound playing.
     */
    public static boolean allows(AcousticBinding binding, BindingTrigger trigger, int analogPower, GroupState groups,
                                 RandomSource random) {
        if (trigger == BindingTrigger.REDSTONE_ANALOG && analogPower <= 0) {
            return true;
        }
        if (!groups.isEnabled(binding.group())) {
            return false;
        }
        SoundCueProfile cue = binding.cue();
        return !cue.isChancy() || cue.passesChance(random.nextFloat());
    }
}
