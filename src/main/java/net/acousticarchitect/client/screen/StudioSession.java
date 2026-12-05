package net.acousticarchitect.client.screen;

import java.lang.ref.WeakReference;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * The Studio's undo history of applied edits. It outlives the screen, so closing the Studio (which a delete does)
 * and opening it again keeps the history; it is emptied when the player joins another world or server or changes
 * dimension, because zones and bindings belong to one dimension and an old edit must never be replayed into another.
 * Client thread only.
 */
public final class StudioSession {
    /** A step the server has not answered for this long is given up on. */
    private static final long ANSWER_TIMEOUT_MS = 10_000L;

    /** Entries are {@code AcousticZone} or {@code AcousticBinding} records. */
    private static final EditHistory<Object> HISTORY = new EditHistory<>();
    private static WeakReference<ClientPacketListener> connectionSeen = new WeakReference<>(null);
    @Nullable
    private static ResourceKey<Level> dimensionSeen;
    private static long stepStartedAt;

    private StudioSession() {
    }

    /** The history of the world and dimension the player is in now. Allocation-free while those stay the same. */
    public static EditHistory<Object> history() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        ResourceKey<Level> dimension = mc.level == null ? null : mc.level.dimension();
        if (connection != connectionSeen.get() || dimension != dimensionSeen) {
            HISTORY.clear();
            connectionSeen = new WeakReference<>(connection);
            dimensionSeen = dimension;
        }
        if (HISTORY.busy() && Util.getMillis() - stepStartedAt > ANSWER_TIMEOUT_MS) {
            HISTORY.abandon();
        }
        return HISTORY;
    }

    /** Notes when an undo or redo was sent, for the answer timeout. */
    public static void stepSent() {
        stepStartedAt = Util.getMillis();
    }
}
