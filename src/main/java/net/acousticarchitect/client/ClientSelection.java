package net.acousticarchitect.client;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;

/**
 * The Tuning Baton's client-side selection: PosA/PosB of a new zone, and the zone picked for editing.
 * Set by the Baton's click handling, drawn by the world overlay, consumed by the Studio GUI. Client thread only.
 */
public final class ClientSelection {
    @Nullable
    private static BlockPos posA;
    @Nullable
    private static BlockPos posB;
    @Nullable
    private static UUID selectedZone;
    private static long revision;

    private ClientSelection() {
    }

    @Nullable
    public static BlockPos posA() {
        return posA;
    }

    @Nullable
    public static BlockPos posB() {
        return posB;
    }

    @Nullable
    public static UUID selectedZone() {
        return selectedZone;
    }

    public static boolean hasBox() {
        return posA != null && posB != null;
    }

    public static long revision() {
        return revision;
    }

    public static void setPosA(BlockPos pos) {
        posA = pos.immutable();
        selectedZone = null;
        revision++;
    }

    public static void setPosB(BlockPos pos) {
        posB = pos.immutable();
        selectedZone = null;
        revision++;
    }

    public static void selectZone(@Nullable UUID zoneId) {
        selectedZone = zoneId;
        revision++;
    }

    public static void clearBox() {
        posA = null;
        posB = null;
        revision++;
    }

    public static void clearAll() {
        posA = null;
        posB = null;
        selectedZone = null;
        revision++;
    }
}
