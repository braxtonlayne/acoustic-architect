package net.acousticarchitect.server;

import net.acousticarchitect.item.AcousticReelItem;
import net.acousticarchitect.item.ReelData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Server side of the Acoustic Speaker block: binds it when placed, unbinds it when it goes. */
public final class SpeakerService {
    private SpeakerService() {
    }

    /**
     * A player placed a speaker. The binding goes through {@link ZoneService#upsertBinding} like any Baton edit
     * (ownership, reach, claim and per-chunk checks). If that refuses, the block stays (vanilla placement and claim
     * mods have already allowed it) but has no binding, and the player is told why. A Reel with a profile in the
     * off hand (or the main hand when the speaker came from the off hand) supplies the cue.
     */
    public static void onPlaced(ServerLevel level, BlockPos pos, ServerPlayer player) {
        ReelData reel = reelOf(player.getOffhandItem());
        if (reel == null) {
            reel = reelOf(player.getMainHandItem());
        }
        long key = pos.asLong();
        var binding = SpeakerRules.defaultBinding(player.getUUID(), player.getGameProfile().getName(), key, reel);
        SpeakerRules.Outcome outcome = SpeakerRules.outcome(ZoneService.upsertBinding(player, binding));
        if (outcome.bound()) {
            ZoneService.removeBlockBindingsAt(level, key, binding.id());
            player.displayClientMessage(Component.translatable(outcome.key()), true);
        } else {
            player.displayClientMessage(Component.translatable(outcome.key(),
                    Component.translatable(outcome.reasonKey(), outcome.reasonArgs().toArray())), true);
        }
    }

    /** The speaker at {@code pos} is gone: its bindings go with it. */
    public static void onRemoved(ServerLevel level, BlockPos pos) {
        ZoneService.removeBlockBindingsAt(level, pos.asLong(), null);
    }

    private static ReelData reelOf(ItemStack stack) {
        return stack.getItem() instanceof AcousticReelItem ? ReelData.read(stack) : null;
    }
}
