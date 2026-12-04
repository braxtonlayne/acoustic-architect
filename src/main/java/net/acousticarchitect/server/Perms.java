package net.acousticarchitect.server;

import net.minecraft.server.level.ServerPlayer;

/** Permission level helpers. */
public final class Perms {
    /** Permission level at which a player may edit others' work and bypass the volume limit. */
    public static final int OP_LEVEL = 2;

    private Perms() {
    }

    /** The player's highest permission level, 0 to 4. */
    public static int level(ServerPlayer player) {
        for (int level = 4; level > 0; level--) {
            if (player.hasPermissions(level)) {
                return level;
            }
        }
        return 0;
    }

    public static boolean isOp(ServerPlayer player) {
        return player.hasPermissions(OP_LEVEL);
    }
}
