package net.acousticarchitect.client.audio;

import net.acousticarchitect.client.CueSink;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.disc.DiscIds;
import net.acousticarchitect.disc.DiscPlayback;
import net.acousticarchitect.network.s2c.DiscPlay;
import net.acousticarchitect.network.s2c.DiscStop;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * Client side of jukebox discs: turns {@link DiscPlay}/{@link DiscStop} into a one-shot positional playback by the
 * mixer (so the track is downloaded, cached, streamed and limited like any custom cue) and shows the vanilla
 * "Now playing" line.
 */
public final class DiscClient {
    private DiscClient() {
    }

    public static void play(DiscPlay message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        AcousticBinding binding = DiscPlayback.binding(message.pos(), message.source(), message.lengthTicks(),
                message.offsetTicks());
        double x = BlockPos.getX(message.pos()) + 0.5;
        double y = BlockPos.getY(message.pos()) + 0.5;
        double z = BlockPos.getZ(message.pos()) + 0.5;
        CueSink.get().fire(binding, BindingTrigger.BLOCK_INTERACT, x, y, z, -1, -1);
        if (message.offsetTicks() == 0 && mc.player.distanceToSqr(x, y, z) <= DiscPlayback.RANGE * DiscPlayback.RANGE) {
            mc.gui.setNowPlaying(Component.literal(message.source().displayName()));
        }
    }

    public static void stop(DiscStop message) {
        CueSink.get().stop(DiscIds.bindingId(message.pos()));
    }
}
