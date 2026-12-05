package net.acousticarchitect.server.condition;

import net.acousticarchitect.core.predicate.PredicateSource;
import net.minecraft.advancements.Advancement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;

/** {@link PredicateSource} over the server's scoreboard and one player's advancements. Reused; server thread only. */
final class ServerPredicateSource implements PredicateSource {
    private MinecraftServer server;
    private Scoreboard board;
    private ServerPlayer player;

    void begin(MinecraftServer server, ServerPlayer player) {
        this.server = server;
        this.board = server.getScoreboard();
        this.player = player;
    }

    void end() {
        player = null;
    }

    @Override
    public boolean scoreInRange(String objective, String holder, int min, int max) {
        Objective o = board.getObjective(objective);
        if (o == null || !board.hasPlayerScore(holder, o)) {
            return false;
        }
        int score = board.getOrCreatePlayerScore(holder, o).getScore(); // exists, so this reads and creates nothing
        return score >= min && score <= max;
    }

    @Override
    public boolean advancementDone(ResourceLocation id) {
        Advancement advancement = server.getAdvancements().getAdvancement(id);
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }
}
