package net.acousticarchitect.server;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.c2s.BurnDisc;
import net.acousticarchitect.network.c2s.CreateFloodRoom;
import net.acousticarchitect.network.c2s.DeleteBinding;
import net.acousticarchitect.network.c2s.DeleteZone;
import net.acousticarchitect.network.c2s.UpsertBinding;
import net.acousticarchitect.network.c2s.UpsertZone;
import net.acousticarchitect.network.s2c.EditResult;
import net.acousticarchitect.storage.TokenBucket;
import net.minecraft.server.level.ServerPlayer;

/**
 * Entry points for the edit packets: a per-player rate limit, then {@link ZoneService}, then an
 * {@link EditResult} reply carrying the request id.
 */
public final class EditHandlers {
    /** Sustained edits per second per player. */
    private static final int EDITS_PER_SECOND = 10;
    /** Bucket capacity (a short burst, e.g. pasting a reel onto several blocks quickly). */
    private static final int EDIT_BURST = 20;
    /** A flood fill costs this many edits' worth of budget. */
    private static final int FLOOD_COST = 5;
    private static final int BURN_COST = 2;

    private static final Map<UUID, TokenBucket> LIMITERS = new HashMap<>();

    private EditHandlers() {
    }

    public static void upsertZone(ServerPlayer player, UpsertZone msg) {
        reply(player, msg.requestId(), 1, () -> ZoneService.upsertZone(player, msg.zone()));
    }

    public static void deleteZone(ServerPlayer player, DeleteZone msg) {
        reply(player, msg.requestId(), 1, () -> ZoneService.deleteZone(player, msg.id()));
    }

    public static void upsertBinding(ServerPlayer player, UpsertBinding msg) {
        reply(player, msg.requestId(), 1, () -> ZoneService.upsertBinding(player, msg.binding()));
    }

    public static void deleteBinding(ServerPlayer player, DeleteBinding msg) {
        reply(player, msg.requestId(), 1, () -> ZoneService.deleteBinding(player, msg.id()));
    }

    /** A burn costs two edits' worth of budget (it touches the inventory and the library). */
    public static void burnDisc(ServerPlayer player, BurnDisc msg) {
        reply(player, msg.requestId(), BURN_COST, () -> net.acousticarchitect.server.disc.DiscService.burn(player, msg.sha256()));
    }

    public static void createFloodRoom(ServerPlayer player, CreateFloodRoom msg) {
        reply(player, msg.requestId(), FLOOD_COST,
                () -> ZoneService.createFloodRoom(player, msg.origin(), msg.zoneTemplate()));
    }

    private static void reply(ServerPlayer player, int requestId, int cost, java.util.function.Supplier<ZoneService.Result> edit) {
        TokenBucket bucket = LIMITERS.computeIfAbsent(player.getUUID(),
                id -> new TokenBucket(EDITS_PER_SECOND, EDIT_BURST, System::nanoTime));
        ZoneService.Result result;
        if (!bucket.tryConsume(cost)) {
            result = ZoneService.Result.fail("error.acoustic_architect.rate_limited");
        } else {
            try {
                result = edit.get();
            } catch (RuntimeException e) {
                net.acousticarchitect.AcousticArchitect.LOG.warn("Edit from {} failed", player.getGameProfile().getName(), e);
                result = ZoneService.Result.fail("error.acoustic_architect.internal");
            }
        }
        AANetwork.sendTo(player, new EditResult(requestId, result.success(), result.key(), result.args()));
    }

    /** A player left. */
    public static void forget(UUID player) {
        LIMITERS.remove(player);
    }

    /** Server stopped. */
    public static void clear() {
        LIMITERS.clear();
    }
}
