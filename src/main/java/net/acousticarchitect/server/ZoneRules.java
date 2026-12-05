package net.acousticarchitect.server;

import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.PlaybackMode;

/**
 * The pure validation rules of zone and binding edits: every method takes primitives, so the rules are unit-tested
 * without a world. {@link ZoneService} gathers the inputs and applies the answers. Each check returns the
 * {@link Denial} that explains a refusal, or null when the edit is allowed.
 */
public final class ZoneRules {
    /** An edit must be made within this many blocks of the zone or binding. */
    public static final double MAX_REACH = 64.0;
    /** Block bindings allowed per chunk column, as a multiple of {@code maxZonesPerChunk}. */
    public static final int BINDINGS_PER_CHUNK_FACTOR = 8;
    /** Entity bindings (by UUID) one player may own. */
    public static final int MAX_ENTITY_BINDINGS_PER_OWNER = 64;
    /** Upper bound on chunk columns probed for claims in one edit. */
    public static final int MAX_CLAIM_COLUMNS = 1024;
    /** Bit mask of every block trigger. */
    public static final int BLOCK_TRIGGER_MASK = BindingTrigger.BLOCK_MASK;
    /** Bit mask of every entity trigger. */
    public static final int ENTITY_TRIGGER_MASK = BindingTrigger.ENTITY_MASK;
    /** Bit mask of every world event trigger. */
    public static final int WORLD_TRIGGER_MASK = BindingTrigger.WORLD_MASK;

    /** Why an edit was refused; {@link #key()} is the translation key shown to the player. */
    public enum Denial {
        NOT_OWNER("error.acoustic_architect.not_owner"),
        TOO_FAR("error.acoustic_architect.too_far"),
        TOO_LARGE("error.acoustic_architect.zone_too_large"),
        TOO_MANY_IN_CHUNK("error.acoustic_architect.too_many_in_chunk"),
        CUSTOM_AUDIO_DISABLED("error.acoustic_architect.custom_audio_disabled"),
        CUSTOM_AUDIO_MISSING("error.acoustic_architect.custom_audio_missing"),
        ENTITY_RULE_NEEDS_OP("error.acoustic_architect.entity_rule_needs_op"),
        TOO_MANY_ENTITY_BINDINGS("error.acoustic_architect.too_many_entity_bindings"),
        NO_VALID_TRIGGERS("error.acoustic_architect.no_valid_triggers"),
        DATAPACK_OWNED("error.acoustic_architect.datapack_owned"),
        WORLD_BINDING_NEEDS_OP("error.acoustic_architect.world_binding_needs_op");

        private final String key;

        Denial(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }
    }

    /** Owner of zones and bindings defined by a datapack: nobody can edit or delete them in game. */
    public static final UUID DATAPACK_OWNER = new UUID(0L, 0L);
    /** Owner name shown for datapack-defined entries. */
    public static final String DATAPACK_OWNER_NAME = "datapack";

    private ZoneRules() {
    }

    /** True at permission level 2 and above. */
    public static boolean isOp(int permissionLevel) {
        return permissionLevel >= Perms.OP_LEVEL;
    }

    /** The owner, or an op, may modify an existing entry; datapack-owned entries can never be modified by players. */
    public static boolean mayModify(UUID owner, UUID actor, int permissionLevel) {
        if (DATAPACK_OWNER.equals(owner)) {
            return false;
        }
        return owner.equals(actor) || isOp(permissionLevel);
    }

    /** For an existing entry ({@code existingOwner} non-null): only its owner or an op may edit or delete it. */
    @Nullable
    public static Denial checkOwnership(@Nullable UUID existingOwner, UUID actor, int permissionLevel) {
        if (existingOwner != null && DATAPACK_OWNER.equals(existingOwner)) {
            return Denial.DATAPACK_OWNED;
        }
        if (existingOwner == null || mayModify(existingOwner, actor, permissionLevel)) {
            return null;
        }
        return Denial.NOT_OWNER;
    }

    /** Zones larger than {@code maxVolume} blocks are refused unless the editor is an op. */
    @Nullable
    public static Denial checkVolume(long volumeBlocks, int maxVolume, int permissionLevel) {
        return volumeBlocks > maxVolume && !isOp(permissionLevel) ? Denial.TOO_LARGE : null;
    }

    /**
     * @param othersInWorstChunk the most other entries any touched chunk column already holds (the entry being
     *                           edited is not counted)
     */
    @Nullable
    public static Denial checkPerChunk(int othersInWorstChunk, int maxPerChunk) {
        return othersInWorstChunk >= maxPerChunk ? Denial.TOO_MANY_IN_CHUNK : null;
    }

    /**
     * Custom audio references are refused entirely while uploads are disabled; when enabled, every referenced
     * file must be stored.
     */
    @Nullable
    public static Denial checkCustomAudio(boolean referencesCustom, boolean uploadsAllowed, boolean allFilesStored) {
        if (!referencesCustom) {
            return null;
        }
        if (!uploadsAllowed) {
            return Denial.CUSTOM_AUDIO_DISABLED;
        }
        return allFilesStored ? null : Denial.CUSTOM_AUDIO_MISSING;
    }

    /** The editor must be within {@link #MAX_REACH} blocks (given as a squared distance). */
    @Nullable
    public static Denial checkReach(double distanceSquared) {
        return distanceSquared > MAX_REACH * MAX_REACH ? Denial.TOO_FAR : null;
    }

    /** Entity rules apply to every matching entity in the dimension, so only ops may create them. */
    @Nullable
    public static Denial checkEntityRule(int permissionLevel) {
        return isOp(permissionLevel) ? null : Denial.ENTITY_RULE_NEEDS_OP;
    }

    /** World event bindings act on a whole area or dimension, so only operators may create or edit them. */
    @Nullable
    public static Denial checkWorldBinding(int permissionLevel) {
        return isOp(permissionLevel) ? null : Denial.WORLD_BINDING_NEEDS_OP;
    }

    /** A player may own a limited number of entity bindings (ops are exempt). */
    @Nullable
    public static Denial checkEntityBindingCount(int ownedByActor, int permissionLevel) {
        return ownedByActor >= MAX_ENTITY_BINDINGS_PER_OWNER && !isOp(permissionLevel)
                ? Denial.TOO_MANY_ENTITY_BINDINGS : null;
    }

    /**
     * Whether removing a dead entity's binding also tells clients to stop its cue. The cue that just fired for the
     * death (or the killing hurt) is a one-shot that must be heard to the end, so only a looping cue, which would
     * otherwise never end, is stopped.
     */
    public static boolean stopsCueWhenEntityDies(PlaybackMode mode) {
        return mode.loops();
    }

    /** Most block bindings one chunk column may hold. */
    public static int maxBindingsPerChunk(int maxZonesPerChunk) {
        return maxZonesPerChunk * BINDINGS_PER_CHUNK_FACTOR;
    }

    /**
     * Keeps only the trigger bits that make sense for the binding's target kind.
     *
     * @return the filtered mask, or 0 if nothing is left (the edit is refused with {@code NO_VALID_TRIGGERS})
     */
    public static int allowedTriggers(int mask, boolean blockTarget) {
        return mask & (blockTarget ? BLOCK_TRIGGER_MASK : ENTITY_TRIGGER_MASK);
    }

    /** Keeps only the trigger bits that make sense for {@code target}'s kind (see {@link BindingTrigger#maskFor}). */
    public static int allowedTriggers(int mask, BindingTarget target) {
        return mask & BindingTrigger.maskFor(target);
    }

    /**
     * How many chunk columns to ask claim protection about. Zones can only be as big as the volume limit allows
     * (a column holds at least 256 blocks of volume per block of height), so that bounds the useful number of
     * probes; larger zones (ops) are sampled evenly.
     */
    public static int claimColumnCap(int maxVolume) {
        long cap = (maxVolume + 255L) / 256L;
        return (int) Math.max(1L, Math.min(cap, MAX_CLAIM_COLUMNS));
    }

    /** Index of the {@code i}th probed column when {@code total} columns are sampled down to {@code cap}. */
    public static int sampledColumn(int i, int total, int cap) {
        if (total <= cap) {
            return i;
        }
        return (int) ((long) i * total / cap);
    }

    /** Number of columns actually probed. */
    public static int probedColumns(int total, int cap) {
        return Math.min(total, cap);
    }

    /** Squared distance from a point to an axis-aligned box [minX, maxX] x ... (block bounds are inclusive). */
    public static double distanceSquaredToBlockBox(double px, double py, double pz, int minX, int minY, int minZ,
                                                   int maxX, int maxY, int maxZ) {
        double dx = gap(px, minX, maxX + 1.0);
        double dy = gap(py, minY, maxY + 1.0);
        double dz = gap(pz, minZ, maxZ + 1.0);
        return dx * dx + dy * dy + dz * dz;
    }

    private static double gap(double v, double lo, double hi) {
        if (v < lo) {
            return lo - v;
        }
        return v > hi ? v - hi : 0.0;
    }
}
