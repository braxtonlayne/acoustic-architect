package net.acousticarchitect.server.trigger;

import java.util.UUID;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.s2c.PlayBindingCue;
import net.acousticarchitect.network.s2c.StopBindingCue;
import net.acousticarchitect.server.condition.ConditionSync;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;

/** Delivers fired cues to the players who can hear them. */
public final class CueSender {
    /** A 3D cue also reaches players this far beyond its attenuation distance. */
    public static final double EXTRA_RANGE = 16.0;

    private CueSender() {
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
