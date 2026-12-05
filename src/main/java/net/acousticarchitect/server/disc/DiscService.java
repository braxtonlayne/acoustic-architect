package net.acousticarchitect.server.disc;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.acousticarchitect.AAConfig;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.disc.DiscData;
import net.acousticarchitect.item.AAItems;
import net.acousticarchitect.server.ZoneService;
import net.acousticarchitect.server.audio.AudioService;
import net.acousticarchitect.server.audio.LibraryIndex;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** Burning discs: turns a blank disc into a custom disc of a stored track, and gives discs out. Server thread only. */
public final class DiscService {
    private DiscService() {
    }

    /** The library as lookup candidates (empty if custom audio storage is not available). */
    public static List<DiscLookup.Candidate> candidates() {
        AudioService audio = AudioService.current();
        List<DiscLookup.Candidate> out = new ArrayList<>();
        if (audio != null) {
            for (LibraryIndex.Entry e : audio.libraryEntries()) {
                out.add(new DiscLookup.Candidate(e.sha256(), e.displayName()));
            }
        }
        return out;
    }

    /** The hand holding a blank disc (main hand first), or null. */
    @Nullable
    public static InteractionHand blankDiscHand(ServerPlayer player) {
        if (player.getMainHandItem().is(AAItems.BLANK_DISC.get())) {
            return InteractionHand.MAIN_HAND;
        }
        if (player.getOffhandItem().is(AAItems.BLANK_DISC.get())) {
            return InteractionHand.OFF_HAND;
        }
        return null;
    }

    /**
     * Burns one blank disc held by {@code player} to the stored track {@code sha}. The result is the reply of the
     * {@code BurnDisc} packet or the command: {@code message.acoustic_architect.disc_burned} with the track name, or
     * the reason it was refused.
     */
    public static ZoneService.Result burn(ServerPlayer player, String sha) {
        InteractionHand hand = blankDiscHand(player);
        LibraryIndex.Entry entry = entryFor(sha);
        DiscBurnRules.Denial denial = DiscBurnRules.check(hand != null, AAConfig.SERVER.allowCustomUploads.get(),
                entry != null, entry == null ? 0L : entry.totalFrames(), entry == null ? 0 : entry.sampleRate());
        if (denial != null) {
            return ZoneService.Result.fail(denial.key());
        }
        ItemStack disc = makeDisc(entry, player.getGameProfile().getName());
        DiscHashes.get(player.serverLevel()).add(entry.sha256());
        ItemStack blanks = player.getItemInHand(hand);
        if (blanks.getCount() <= 1) {
            player.setItemInHand(hand, disc);
        } else {
            blanks.shrink(1);
            hand(player, disc);
        }
        return ZoneService.Result.ok("message.acoustic_architect.disc_burned", entry.displayName());
    }

    /** Gives {@code target} a burned disc of {@code sha} without needing a blank one (the op command). */
    public static ZoneService.Result give(ServerPlayer target, String sha, String burnerName) {
        LibraryIndex.Entry entry = entryFor(sha);
        DiscBurnRules.Denial denial = DiscBurnRules.check(true, AAConfig.SERVER.allowCustomUploads.get(),
                entry != null, entry == null ? 0L : entry.totalFrames(), entry == null ? 0 : entry.sampleRate());
        if (denial != null) {
            return ZoneService.Result.fail(denial.key());
        }
        DiscHashes.get(target.serverLevel()).add(entry.sha256());
        hand(target, makeDisc(entry, burnerName));
        return ZoneService.Result.ok("commands.acoustic_architect.disc.give.done", entry.displayName(),
                target.getGameProfile().getName());
    }

    @Nullable
    private static LibraryIndex.Entry entryFor(String sha) {
        AudioService audio = AudioService.current();
        if (audio == null || !CoreCodec.isLowerHex64(sha) || !audio.hasFile(sha)) {
            return null;
        }
        return audio.libraryEntry(sha);
    }

    private static ItemStack makeDisc(LibraryIndex.Entry entry, String burner) {
        AudioSourceRef.Custom source = new AudioSourceRef.Custom(entry.sha256(), entry.displayName(), entry.format(),
                entry.sampleRate(), entry.channels(), entry.totalFrames());
        ItemStack disc = new ItemStack(AAItems.CUSTOM_DISC.get());
        DiscData.of(source, burner).writeTo(disc);
        return disc;
    }

    /** Puts the disc in the player's inventory, or drops it at their feet if there is no room. */
    private static void hand(ServerPlayer player, ItemStack disc) {
        if (!player.getInventory().add(disc)) {
            player.drop(disc, false);
        }
    }
}
