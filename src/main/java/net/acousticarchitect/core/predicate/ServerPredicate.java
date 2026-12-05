package net.acousticarchitect.core.predicate;

import net.minecraft.network.FriendlyByteBuf;

/**
 * A condition only the server can evaluate (a scoreboard score or an advancement). The server gives each distinct
 * predicate a small integer id and syncs which ids are true for a player as a bitset.
 */
public sealed interface ServerPredicate permits ScoreCondition, AdvancementPredicate {
    /** Writes a type byte and the predicate. */
    static void write(FriendlyByteBuf buf, ServerPredicate p) {
        if (p instanceof ScoreCondition s) {
            buf.writeByte(0);
            s.write(buf);
        } else {
            buf.writeByte(1);
            ((AdvancementPredicate) p).write(buf);
        }
    }

    static ServerPredicate read(FriendlyByteBuf buf) {
        int type = buf.readByte();
        if (type == 0) {
            return ScoreCondition.read(buf);
        }
        if (type == 1) {
            return AdvancementPredicate.read(buf);
        }
        throw new IllegalArgumentException("Unknown predicate type " + type);
    }
}
