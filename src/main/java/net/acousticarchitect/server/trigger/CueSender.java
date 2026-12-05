package net.acousticarchitect.server.trigger;

import java.util.UUID;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.s2c.PlayBindingCue;
import net.acousticarchitect.network.s2c.StopBindingCue;
import net.acousticarchitect.server.condition.ConditionSync;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;

/** Delivers fired cues to the players who can hear them. */
public final class CueSender {
    /** A 3D cue also reaches players this far beyond its attenuation distance. */
    public static final double EXTRA_RANGE = 16.0;
    /** Chance rolls of fired bindings (server thread only). */
    private static final RandomSource CHANCE = RandomSource.create();

    private CueSender() {
    }

    /**
     * A trigger fired: sends the cue (as {@link #play}) unless the binding's group is switched off or its chance roll
     * fails ({@link TriggerGate}). {@code /acoustic play} uses {@link #play} directly, which ignores both.
     *
     * @return true if the cue was sent
     */
    public static boolean fire(ServerLevel level, GroupState groups, AcousticBinding binding, BindingTrigger trigger,
                               double x, double y, double z, int entityId, int analogPower) {
        if (!TriggerGate.allows(binding, trigger, analogPower, groups, CHANCE)) {
            return false;
        }
        play(level, binding, trigger, x, y, z, entityId, analogPower);
        return true;
    }

    /** The random source of the chance rolls (server thread only). */
    static RandomSource chanceRandom() {
        return CHANCE;
    }

    /**
     * Sends a world event binding's cue to the players inside its area (every player of the dimension for a
     * dimension-wide target) who pass its server conditions. The sound plays at the event when it has a position
     * ({@code positioned}), else at the area's centre; a dimension-wide event without a position (thunder, night
     * skipped) plays at, and follows, each listener. Group and chance were already checked by the dispatcher.
     */
    public static void playWorld(ServerLevel level, AcousticBinding binding, BindingTrigger trigger, boolean positioned,
                                 double x, double y, double z) {
        if (!(binding.target() instanceof BindingTarget.World area)) {
            return;
        }
        boolean gated = binding.conditions().hasServerPredicates();
        PlayBindingCue shared = null;
        if (positioned) {
            shared = new PlayBindingCue(binding, trigger, x, y, z, -1, -1);
        } else if (!area.isDimensionWide()) {
            shared = new PlayBindingCue(binding, trigger, area.x() + 0.5, area.y() + 0.5, area.z() + 0.5, -1, -1);
        }
        for (ServerPlayer p : level.players()) {
            if (!area.covers(p.getX(), p.getY(), p.getZ()) || (gated && !audible(level, p, binding))) {
                continue;
            }
            AANetwork.sendTo(p, shared != null ? shared
                    : new PlayBindingCue(binding, trigger, p.getX(), p.getEyeY(), p.getZ(), p.getId(), -1));
        }
    }

    /**
     * Sends a cue. A 3D binding goes to players within {@code attenuationDistance + 16} of the sound; a 2D binding
     * goes to players tracking the chunk the sound is in. Players who fail the binding's score or advancement
     * condition are skipped (evaluated directly against the player; the client checks the rest).
     */
    public static void play(ServerLevel level, AcousticBinding binding, BindingTrigger trigger, double x, double y,
                            double z, int entityId, int analogPower) {
        PlayBindingCue message = new PlayBindingCue(binding, trigger, x, y, z, entityId, analogPower);
        boolean gated = binding.conditions().hasServerPredicates();
        if (binding.spatialMode() == SpatialMode.POSITIONAL_3D) {
            double range = binding.attenuationDistance() + EXTRA_RANGE;
            double rangeSq = range * range;
            for (ServerPlayer p : level.players()) {
                if (p.distanceToSqr(x, y, z) <= rangeSq && (!gated || audible(level, p, binding))) {
                    AANetwork.sendTo(p, message);
                }
            }
        } else {
            ChunkPos pos = new ChunkPos(Mth.floor(x) >> 4, Mth.floor(z) >> 4);
            for (ServerPlayer p : level.getChunkSource().chunkMap.getPlayers(pos, false)) {
                if (!gated || audible(level, p, binding)) {
                    AANetwork.sendTo(p, message);
                }
            }
        }
    }

    private static boolean audible(ServerLevel level, ServerPlayer player, AcousticBinding binding) {
        return ConditionSync.passes(level.getServer(), player, binding.conditions());
    }

    /** Tells every player in the dimension to fade out a binding's playback (a few bytes; rare). */
    public static void stop(ServerLevel level, UUID bindingId) {
        StopBindingCue message = new StopBindingCue(bindingId);
        for (ServerPlayer p : level.players()) {
            AANetwork.sendTo(p, message);
        }
    }
}
