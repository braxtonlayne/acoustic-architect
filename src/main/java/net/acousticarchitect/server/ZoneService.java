package net.acousticarchitect.server;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.AAConfig;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.access.Editor;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.spatial.ChunkSpatialIndex;
import net.acousticarchitect.core.spatial.FloodResult;
import net.acousticarchitect.core.spatial.FloodRoomSolver;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.item.ReelData;
import net.acousticarchitect.server.ZoneRules.Denial;
import net.acousticarchitect.server.audio.AudioService;
import net.acousticarchitect.server.audio.LibraryIndex;
import net.acousticarchitect.server.sync.ZoneSync;
import net.acousticarchitect.server.trigger.CueSender;
import net.acousticarchitect.server.trigger.TriggerRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;

/**
 * Every way a player changes zones and bindings goes through here, in this order: sanitize what the client sent,
 * ownership (existing entries), reach, claim protection, limits, custom-audio references, then owner fields forced
 * to the editing player (new entries) or kept (existing ones), save, and deltas to the players who track the entry.
 * The rules themselves live in {@link ZoneRules}. Server thread only.
 */
public final class ZoneService {
    /** Outcome of an edit; {@code key} is a translation key and {@code args} fill its placeholders. */
    public record Result(boolean success, String key, List<String> args) {
        public Result {
            args = List.copyOf(args);
        }

        public static Result ok(String key, String... args) {
            return new Result(true, key, List.of(args));
        }

        public static Result fail(String key, String... args) {
            return new Result(false, key, List.of(args));
        }

        public static Result denied(Denial denial) {
            return fail(denial.key());
        }
    }

    private ZoneService() {
    }

    // =====================================================================================================
    // Zones
    // =====================================================================================================

    /** Creates or edits a zone in the player's dimension. */
    public static Result upsertZone(ServerPlayer player, AcousticZone incoming) {
        return saveZone(player, incoming, false);
    }

    /** Deletes a zone (owner or permission level 2), subject to reach and claims. */
    public static Result deleteZone(ServerPlayer player, UUID id) {
        ServerLevel level = player.serverLevel();
        AcousticSavedData data = AcousticSavedData.get(level);
        AcousticZone existing = data.getZone(id);
        if (existing == null) {
            return Result.fail("error.acoustic_architect.not_found");
        }
        Denial denial = ZoneRules.checkOwnership(existing.ownerUuid(), existing.editors(), player.getUUID(),
                Perms.level(player));
        if (denial == null) {
            denial = reachToShape(player, existing.shape());
        }
        if (denial != null) {
            return Result.denied(denial);
        }
        if (!claimsAllowShape(player, level, existing.shape())) {
            return Result.fail("error.acoustic_architect.claimed");
        }
        removeZone(level, data, existing);
        return Result.ok("message.acoustic_architect.zone_deleted");
    }

    /**
     * Fills outward from {@code origin} through passable blocks (never loading chunks) and saves the enclosed room
     * as a zone built from {@code template}; the template's own shape is ignored.
     */
    public static Result createFloodRoom(ServerPlayer player, BlockPos origin, AcousticZone template) {
        ServerLevel level = player.serverLevel();
        if (level.isOutsideBuildHeight(origin) || !level.isLoaded(origin)) {
            return Result.fail("error.acoustic_architect.invalid_target");
        }
        Denial denial = ZoneRules.checkReach(player.distanceToSqr(origin.getX() + 0.5, origin.getY() + 0.5,
                origin.getZ() + 0.5));
        if (denial != null) {
            return Result.denied(denial);
        }
        if (!claimsAllowAt(player, level, origin)) {
            return Result.fail("error.acoustic_architect.claimed");
        }
        int permission = Perms.level(player);
        int cap = ZoneRules.isOp(permission) ? ZoneShape.FloodRoom.MAX_BLOCKS
                : Math.min(ZoneShape.FloodRoom.MAX_BLOCKS, AAConfig.SERVER.maxZoneVolumeBlocks.get());
        FloodResult result = FloodRoomSolver.solve(origin.getX(), origin.getY(), origin.getZ(), cap,
                new LevelBlockProbe(level));
        if (result instanceof FloodResult.Blocked) {
            return Result.fail("error.acoustic_architect.flood_blocked");
        }
        if (!(result instanceof FloodResult.Ok ok)) {
            return Result.fail("error.acoustic_architect.flood_leaked", Integer.toString(cap));
        }
        Result saved = saveZone(player, template.sanitized().withShape(ok.room()), true);
        if (saved.success()) {
            return Result.ok("message.acoustic_architect.flood_room_created",
                    Integer.toString(ok.room().blockCount()));
        }
        return saved;
    }

    private static Result saveZone(ServerPlayer player, AcousticZone incoming, boolean shapeFromSolver) {
        ServerLevel level = player.serverLevel();
        AcousticSavedData data = AcousticSavedData.get(level);
        int permission = Perms.level(player);
        AcousticZone zone = incoming.sanitized();
        AcousticZone existing = data.getZone(zone.id());
        Denial denial = ZoneRules.checkOwnership(existing == null ? null : existing.ownerUuid(),
                existing == null ? List.of() : existing.editors(), player.getUUID(),
                permission);
        if (denial != null) {
            return Result.denied(denial);
        }
        ZoneShape shape = zone.shape();
        if (shape instanceof ZoneShape.FloodRoom && !shapeFromSolver
                && (existing == null || !existing.shape().equals(shape))) {
            return Result.fail("error.acoustic_architect.flood_via_solver");
        }
        long columns = ((long) (shape.maxX() >> 4) - (shape.minX() >> 4) + 1)
                * ((long) (shape.maxZ() >> 4) - (shape.minZ() >> 4) + 1);
        if (columns > ChunkSpatialIndex.MAX_COLUMNS_PER_ENTRY) {
            return Result.fail("error.acoustic_architect.zone_too_large");
        }
        denial = reachToShape(player, shape);
        if (denial != null) {
            return Result.denied(denial);
        }
        if (!claimsAllowShape(player, level, shape)) {
            return Result.fail("error.acoustic_architect.claimed");
        }
        denial = ZoneRules.checkVolume(shape.volumeBlocks(), AAConfig.SERVER.maxZoneVolumeBlocks.get(), permission);
        if (denial != null) {
            return Result.denied(denial);
        }
        denial = ZoneRules.checkPerChunk(mostOtherZonesInAnyColumn(data, zone), AAConfig.SERVER.maxZonesPerChunk.get());
        if (denial != null) {
            return Result.denied(denial);
        }
        CueCheck cue = checkCue(zone.cue());
        if (cue.denial() != null) {
            return Result.denied(cue.denial());
        }
        AcousticZone saved = zone.withCue(cue.profile());
        saved = existing == null ? saved.withOwner(player.getUUID(), player.getGameProfile().getName())
                : saved.withOwner(existing.ownerUuid(), existing.ownerName());
        saved = saved.withEditors(ZoneRules.editorsAfterSave(existing == null ? null : existing.ownerUuid(),
                existing == null ? List.of() : existing.editors(), saved.editors(), player.getUUID(), permission));
        saved = withSyncAnchor(saved, level);
        ZoneShape oldShape = existing == null ? null : existing.shape();
        data.putZone(saved);
        ZoneSync.zoneUpserted(level, oldShape, saved);
        return Result.ok("message.acoustic_architect.zone_saved", saved.label());
    }

    /**
     * Synced playback counts from the moment of saving: the anchor is the level's game time whenever {@code syncedStart}
     * is on (whatever the client sent), and 0 when it is off. Every save restarts the shared timeline.
     */
    static AcousticZone withSyncAnchor(AcousticZone zone, ServerLevel level) {
        long anchor = zone.syncedStart() ? level.getGameTime() : 0L;
        return zone.syncAnchorTick() == anchor ? zone : zone.withSyncAnchorTick(anchor);
    }

    private static void removeZone(ServerLevel level, AcousticSavedData data, AcousticZone zone) {
        data.removeZone(zone.id());
        ZoneSync.zoneRemoved(level, zone);
    }

    private static int mostOtherZonesInAnyColumn(AcousticSavedData data, AcousticZone zone) {
        ZoneShape shape = zone.shape();
        int worst = 0;
        for (int cx = shape.minX() >> 4; cx <= shape.maxX() >> 4; cx++) {
            for (int cz = shape.minZ() >> 4; cz <= shape.maxZ() >> 4; cz++) {
                int others = 0;
                for (AcousticZone z : data.zones().bucket(ChunkPos.asLong(cx, cz))) {
                    if (!z.id().equals(zone.id())) {
                        others++;
                    }
                }
                worst = Math.max(worst, others);
            }
        }
        return worst;
    }

    // =====================================================================================================
    // Bindings
    // =====================================================================================================

    /** Creates or edits a block or entity binding in the player's dimension. */
    public static Result upsertBinding(ServerPlayer player, AcousticBinding incoming) {
        ServerLevel level = player.serverLevel();
        AcousticSavedData data = AcousticSavedData.get(level);
        int permission = Perms.level(player);
        AcousticBinding binding = incoming.sanitized();
        AcousticBinding existing = data.getBinding(binding.id());
        Denial denial = ZoneRules.checkOwnership(existing == null ? null : existing.ownerUuid(),
                existing == null ? List.of() : existing.editors(), player.getUUID(),
                permission);
        if (denial != null) {
            return Result.denied(denial);
        }
        BlockPos claimPos;
        BindingTarget target = binding.target();
        if (target instanceof BindingTarget.Block block) {
            claimPos = BlockPos.of(block.pos());
            if (level.isOutsideBuildHeight(claimPos) || !level.isLoaded(claimPos)) {
                return Result.fail("error.acoustic_architect.invalid_target");
            }
            denial = ZoneRules.checkReach(player.distanceToSqr(claimPos.getX() + 0.5, claimPos.getY() + 0.5,
                    claimPos.getZ() + 0.5));
        } else if (target instanceof BindingTarget.Entity entityTarget) {
            Entity entity = level.getEntity(entityTarget.uuid());
            if (!(entity instanceof LivingEntity) || entity instanceof Player) {
                return Result.fail("error.acoustic_architect.entity_not_found");
            }
            claimPos = entity.blockPosition();
            denial = ZoneRules.checkReach(player.distanceToSqr(entity));
            if (denial == null) {
                denial = ZoneRules.checkEntityBindingCount(entityBindingsOwnedBy(data, player.getUUID(), binding.id()),
                        permission);
            }
        } else if (target instanceof BindingTarget.World) {
            claimPos = null;
            denial = ZoneRules.checkWorldBinding(permission);
        } else {
            claimPos = null;
            denial = ZoneRules.checkEntityRule(permission);
        }
        if (denial != null) {
            return Result.denied(denial);
        }
        int triggers = ZoneRules.allowedTriggers(binding.triggersMask(), binding.target());
        if (triggers == 0) {
            return Result.denied(Denial.NO_VALID_TRIGGERS);
        }
        binding = binding.withTriggersMask(triggers);
        if (claimPos != null && !claimsAllowAt(player, level, claimPos)) {
            return Result.fail("error.acoustic_architect.claimed");
        }
        if (target instanceof BindingTarget.Block block) {
            UUID id = binding.id();
            int[] others = new int[1];
            data.bindings().forEachInChunk(block.chunkKey(), b -> {
                if (!b.id().equals(id)) {
                    others[0]++;
                }
            });
            denial = ZoneRules.checkPerChunk(others[0],
                    ZoneRules.maxBindingsPerChunk(AAConfig.SERVER.maxZonesPerChunk.get()));
            if (denial != null) {
                return Result.denied(denial);
            }
        }
        CueCheck cue = checkCue(binding.cue());
        if (cue.denial() != null) {
            return Result.denied(cue.denial());
        }
        AcousticBinding saved = binding.withCue(cue.profile());
        saved = existing == null ? saved.withOwner(player.getUUID(), player.getGameProfile().getName())
                : saved.withOwner(existing.ownerUuid(), existing.ownerName());
        saved = saved.withEditors(ZoneRules.editorsAfterSave(existing == null ? null : existing.ownerUuid(),
                existing == null ? List.of() : existing.editors(), saved.editors(), player.getUUID(), permission));
        storeBinding(level, data, existing, saved);
        return Result.ok("message.acoustic_architect.binding_saved", saved.label());
    }

    /** Deletes a binding (owner or permission level 2); block bindings also need reach and claims. */
    public static Result deleteBinding(ServerPlayer player, UUID id) {
        ServerLevel level = player.serverLevel();
        AcousticSavedData data = AcousticSavedData.get(level);
        AcousticBinding existing = data.getBinding(id);
        if (existing == null) {
            return Result.fail("error.acoustic_architect.not_found");
        }
        Denial denial = ZoneRules.checkOwnership(existing.ownerUuid(), existing.editors(), player.getUUID(),
                Perms.level(player));
        if (denial != null) {
            return Result.denied(denial);
        }
        if (existing.target() instanceof BindingTarget.Block block) {
            BlockPos pos = BlockPos.of(block.pos());
            denial = ZoneRules.checkReach(player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
            if (denial != null) {
                return Result.denied(denial);
            }
            if (!claimsAllowAt(player, level, pos)) {
                return Result.fail("error.acoustic_architect.claimed");
            }
        }
        removeBinding(level, data, existing);
        return Result.ok("message.acoustic_architect.binding_deleted");
    }

    /**
     * Deletes a zone or binding by id for the {@code /acoustic delete} command: ownership or permission level 2
     * only (the command is the admin path, so it skips reach and claims).
     */
    public static Result deleteById(ServerPlayer actor, ServerLevel level, UUID id) {
        AcousticSavedData data = AcousticSavedData.get(level);
        int permission = Perms.level(actor);
        AcousticZone zone = data.getZone(id);
        if (zone != null) {
            Denial denial = ZoneRules.checkOwnership(zone.ownerUuid(), zone.editors(), actor.getUUID(), permission);
            if (denial != null) {
                return Result.denied(denial);
            }
            removeZone(level, data, zone);
            return Result.ok("message.acoustic_architect.zone_deleted");
        }
        AcousticBinding binding = data.getBinding(id);
        if (binding != null) {
            Denial denial = ZoneRules.checkOwnership(binding.ownerUuid(), binding.editors(), actor.getUUID(),
                    permission);
            if (denial != null) {
                return Result.denied(denial);
            }
            removeBinding(level, data, binding);
            return Result.ok("message.acoustic_architect.binding_deleted");
        }
        return Result.fail("error.acoustic_architect.not_found");
    }

    // =====================================================================================================
    // Shared editing (trusted editors)
    // =====================================================================================================

    /**
     * Adds a trusted editor to a zone or binding of {@code level} (the {@code /acoustic editors} command): only the
     * owner or an op may. No reach or claim checks (the command is the owner's remote control, like delete); the zone's
     * sync timeline is left alone. Re-adding a listed player refreshes the stored name.
     *
     * @param actor      the player running it ({@code Util.NIL_UUID} for the console, with permission 4)
     * @param permission the actor's permission level
     */
    public static Result addEditor(ServerLevel level, UUID actor, int permission, UUID id, Editor editor) {
        return changeEditors(level, actor, permission, id, editor.id(), editor);
    }

    /** Removes a trusted editor by UUID; see {@link #addEditor}. */
    public static Result removeEditor(ServerLevel level, UUID actor, int permission, UUID id, UUID editor) {
        return changeEditors(level, actor, permission, id, editor, null);
    }

    private static Result changeEditors(ServerLevel level, UUID actor, int permission, UUID id, UUID who,
                                        @Nullable Editor add) {
        AcousticSavedData data = AcousticSavedData.get(level);
        AcousticZone zone = data.getZone(id);
        AcousticBinding binding = zone == null ? data.getBinding(id) : null;
        if (zone == null && binding == null) {
            return Result.fail("error.acoustic_architect.not_found");
        }
        UUID owner = zone != null ? zone.ownerUuid() : binding.ownerUuid();
        List<Editor> editors = zone != null ? zone.editors() : binding.editors();
        String label = zone != null ? zone.label() : binding.label();
        Denial denial = ZoneRules.checkManageEditors(owner, editors, actor, permission);
        if (denial != null) {
            return Result.denied(denial);
        }
        List<Editor> changed;
        String name;
        if (add != null) {
            if (owner.equals(who)) {
                return Result.fail("commands.acoustic_architect.editors.is_owner", add.name(), label);
            }
            changed = ZoneRules.withEditorAdded(editors, add);
            if (changed == null) {
                return Result.fail("commands.acoustic_architect.editors.full", label,
                        Integer.toString(Editor.MAX_EDITORS));
            }
            name = add.name();
        } else {
            name = editorName(editors, who);
            changed = ZoneRules.withEditorRemoved(editors, who);
            if (changed == editors) {
                return Result.fail("commands.acoustic_architect.editors.not_listed", who.toString(), label);
            }
        }
        if (zone != null) {
            AcousticZone saved = zone.withEditors(changed);
            data.putZone(saved);
            ZoneSync.zoneUpserted(level, zone.shape(), saved);
        } else {
            storeBinding(level, data, binding, binding.withEditors(changed));
        }
        return Result.ok(add != null ? "commands.acoustic_architect.editors.added"
                : "commands.acoustic_architect.editors.removed", name, label);
    }

    private static String editorName(List<Editor> editors, UUID id) {
        for (Editor e : editors) {
            if (e.id().equals(id)) {
                return e.name();
            }
        }
        return id.toString();
    }

    private static void storeBinding(ServerLevel level, AcousticSavedData data, @Nullable AcousticBinding existing,
                                     AcousticBinding saved) {
        data.putBinding(saved);
        if (existing != null && existing.target() instanceof BindingTarget.Block old
                && !existing.target().equals(saved.target())) {
            forgetPosIfUnbound(level, data, old.pos());
        }
        if (saved.target() instanceof BindingTarget.Block block) {
            TriggerRegistry.of(level).seed(block.pos());
        }
        ZoneSync.bindingUpserted(level, existing, saved);
    }

    private static void removeBinding(ServerLevel level, AcousticSavedData data, AcousticBinding binding) {
        removeBinding(level, data, binding, true);
    }

    private static void removeBinding(ServerLevel level, AcousticSavedData data, AcousticBinding binding,
                                      boolean stopCue) {
        data.removeBinding(binding.id());
        TriggerRegistry.cooldowns().forget(binding.id());
        if (binding.target() instanceof BindingTarget.Block block) {
            forgetPosIfUnbound(level, data, block.pos());
        }
        ZoneSync.bindingRemoved(level, binding);
        if (stopCue) {
            CueSender.stop(level, binding.id());
        }
    }

    private static void forgetPosIfUnbound(ServerLevel level, AcousticSavedData data, long pos) {
        if (data.bindings().at(pos) == null) {
            TriggerRegistry.of(level).detector().forget(pos);
        }
    }

    /**
     * An entity died: its UUID bindings can never fire again, so they are removed. The cue that was just sent (the
     * death sound itself) is left to finish unless it loops; see {@link ZoneRules#stopsCueWhenEntityDies}.
     */
    public static void dropEntityBindings(ServerLevel level, UUID entityUuid) {
        AcousticSavedData data = AcousticSavedData.get(level);
        AcousticBinding[] bound = data.bindings().forEntity(entityUuid);
        if (bound == null) {
            return;
        }
        for (AcousticBinding binding : bound.clone()) {
            removeBinding(level, data, binding, ZoneRules.stopsCueWhenEntityDies(binding.cue().mode()));
        }
    }

    private static int entityBindingsOwnedBy(AcousticSavedData data, UUID owner, UUID except) {
        int n = 0;
        for (AcousticBinding b : data.bindings().values()) {
            if (b.target() instanceof BindingTarget.Entity && b.ownerUuid().equals(owner) && !b.id().equals(except)) {
                n++;
            }
        }
        return n;
    }

    // =====================================================================================================
    // Trusted placement (zone pack import and datapack zones)
    // =====================================================================================================

    /**
     * Stores a zone from a pack without a player's reach, claim and volume checks (the callers are an operator
     * command and datapack loading). It is still sanitized, must fit the chunk-column limit, may only reference
     * vanilla or already stored audio, and is synced to clients like any edit. The zone keeps the owner it carries.
     *
     * @param enforceChunkLimit apply {@code maxZonesPerChunk} (imports do, datapacks do not)
     */
    public static Result placeZone(ServerLevel level, AcousticZone incoming, boolean enforceChunkLimit) {
        AcousticSavedData data = AcousticSavedData.get(level);
        AcousticZone zone = incoming.sanitized();
        AcousticZone existing = data.getZone(zone.id());
        ZoneShape shape = zone.shape();
        long columns = ((long) (shape.maxX() >> 4) - (shape.minX() >> 4) + 1)
                * ((long) (shape.maxZ() >> 4) - (shape.minZ() >> 4) + 1);
        if (columns > ChunkSpatialIndex.MAX_COLUMNS_PER_ENTRY) {
            return Result.fail("error.acoustic_architect.zone_too_large");
        }
        if (enforceChunkLimit) {
            Denial denial = ZoneRules.checkPerChunk(mostOtherZonesInAnyColumn(data, zone),
                    AAConfig.SERVER.maxZonesPerChunk.get());
            if (denial != null) {
                return Result.denied(denial);
            }
        }
        CueCheck cue = checkCue(zone.cue());
        if (cue.denial() != null) {
            return Result.denied(cue.denial());
        }
        AcousticZone saved = withSyncAnchor(zone.withCue(cue.profile()), level);
        data.putZone(saved);
        ZoneSync.zoneUpserted(level, existing == null ? null : existing.shape(), saved);
        return Result.ok("message.acoustic_architect.zone_saved", saved.label());
    }

    /** Stores a block or entity-rule binding from a pack; see {@link #placeZone}. */
    public static Result placeBinding(ServerLevel level, AcousticBinding incoming, boolean enforceChunkLimit) {
        AcousticSavedData data = AcousticSavedData.get(level);
        AcousticBinding binding = incoming.sanitized();
        AcousticBinding existing = data.getBinding(binding.id());
        if (binding.target() instanceof BindingTarget.Entity) {
            return Result.fail("error.acoustic_architect.invalid_target");
        }
        if (binding.target() instanceof BindingTarget.Block block) {
            if (level.isOutsideBuildHeight(BlockPos.of(block.pos()))) {
                return Result.fail("error.acoustic_architect.invalid_target");
            }
            if (enforceChunkLimit) {
                UUID id = binding.id();
                int[] others = new int[1];
                data.bindings().forEachInChunk(block.chunkKey(), b -> {
                    if (!b.id().equals(id)) {
                        others[0]++;
                    }
                });
                Denial denial = ZoneRules.checkPerChunk(others[0],
                        ZoneRules.maxBindingsPerChunk(AAConfig.SERVER.maxZonesPerChunk.get()));
                if (denial != null) {
                    return Result.denied(denial);
                }
            }
        }
        int triggers = ZoneRules.allowedTriggers(binding.triggersMask(), binding.target());
        if (triggers == 0) {
            return Result.denied(Denial.NO_VALID_TRIGGERS);
        }
        CueCheck cue = checkCue(binding.cue());
        if (cue.denial() != null) {
            return Result.denied(cue.denial());
        }
        AcousticBinding saved = binding.withTriggersMask(triggers).withCue(cue.profile());
        storeBinding(level, data, existing, saved);
        return Result.ok("message.acoustic_architect.binding_saved", saved.label());
    }

    /** Removes a zone by id without ownership checks (datapack reloads). */
    public static void removeZoneById(ServerLevel level, UUID id) {
        AcousticSavedData data = AcousticSavedData.get(level);
        AcousticZone existing = data.getZone(id);
        if (existing != null) {
            removeZone(level, data, existing);
        }
    }

    /** Removes a binding by id without ownership checks (datapack reloads). */
    public static void removeBindingById(ServerLevel level, UUID id) {
        AcousticSavedData data = AcousticSavedData.get(level);
        AcousticBinding existing = data.getBinding(id);
        if (existing != null) {
            removeBinding(level, data, existing);
        }
    }

    /**
     * Removes every binding on a block position without ownership checks (the block itself is gone), except the one
     * with id {@code keep} when given. One primitive-map lookup when nothing is bound there.
     */
    public static void removeBlockBindingsAt(ServerLevel level, long pos, @Nullable UUID keep) {
        AcousticSavedData data = AcousticSavedData.get(level);
        AcousticBinding[] bound = data.bindings().at(pos);
        if (bound == null) {
            return;
        }
        for (AcousticBinding binding : bound.clone()) {
            if (SpeakerRules.attachedTo(binding, pos) && !binding.id().equals(keep)) {
                removeBinding(level, data, binding);
            }
        }
    }

    // =====================================================================================================
    // Acoustic Reel
    // =====================================================================================================

    /** The profile of the binding at a block, or of a zone around it that the player may edit. */
    public static Optional<ReelData> copyFromBlock(ServerPlayer player, BlockPos pos) {
        AcousticSavedData data = AcousticSavedData.get(player.serverLevel());
        AcousticBinding[] bound = data.bindings().at(pos.asLong());
        if (bound != null) {
            return Optional.of(ReelData.fromBinding(bound[0]));
        }
        ObjectArrayList<AcousticZone> found = new ObjectArrayList<>();
        data.zones().collectAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, found);
        int permission = Perms.level(player);
        for (AcousticZone zone : found) {
            if (ZoneRules.mayModify(zone.ownerUuid(), zone.editors(), player.getUUID(), permission)) {
                return Optional.of(ReelData.fromZone(zone));
            }
        }
        return Optional.empty();
    }

    /** The profile of the first binding attached to an entity (by UUID). */
    public static Optional<ReelData> copyFromEntity(ServerPlayer player, LivingEntity entity) {
        AcousticBinding[] bound = AcousticSavedData.get(player.serverLevel()).bindings().forEntity(entity.getUUID());
        return bound == null ? Optional.empty() : Optional.of(ReelData.fromBinding(bound[0]));
    }

    /** Applies a reel's profile to a block: updates the player's own binding there, or creates one. */
    public static Result pasteToBlock(ServerPlayer player, BlockPos pos, ReelData reel) {
        ServerLevel level = player.serverLevel();
        AcousticSavedData data = AcousticSavedData.get(level);
        int defaults = defaultBlockTriggers(level.getBlockState(pos));
        return paste(player, data.bindings().at(pos.asLong()), new BindingTarget.Block(pos.asLong()), reel, true,
                defaults);
    }

    /** Applies a reel's profile to an entity (tracked by UUID). */
    public static Result pasteToEntity(ServerPlayer player, LivingEntity entity, ReelData reel) {
        AcousticSavedData data = AcousticSavedData.get(player.serverLevel());
        return paste(player, data.bindings().forEntity(entity.getUUID()), new BindingTarget.Entity(entity.getUUID()),
                reel, false, BindingTrigger.ENTITY_AGGRO.bit() | BindingTrigger.ENTITY_DEATH.bit());
    }

    private static Result paste(ServerPlayer player, @Nullable AcousticBinding[] there, BindingTarget target,
                                ReelData reel, boolean blockTarget, int defaultTriggers) {
        AcousticBinding own = null;
        if (there != null) {
            for (AcousticBinding b : there) {
                if (b.isOwnerOrEditor(player.getUUID())) {
                    own = b;
                    break;
                }
            }
        }
        AcousticBinding base = own != null ? own
                : AcousticBinding.create(player.getUUID(), player.getGameProfile().getName(), target,
                        defaultTriggers).withLabel(CoreCodec.truncate(reel.cue().cueName(), AcousticZone.MAX_LABEL));
        Result result = upsertBinding(player, reel.applyTo(base, blockTarget, defaultTriggers));
        return result.success() ? Result.ok("message.acoustic_architect.reel_pasted", reel.cue().cueName()) : result;
    }

    /** Sensible triggers for a freshly pasted block binding, by block type. */
    public static int defaultBlockTriggers(BlockState state) {
        if (state.hasProperty(BlockStateProperties.OPEN)) {
            return BindingTrigger.BLOCK_OPEN.bit() | BindingTrigger.BLOCK_CLOSE.bit();
        }
        if (state.getBlock() instanceof BasePressurePlateBlock) {
            return BindingTrigger.BLOCK_STEP.bit();
        }
        return BindingTrigger.BLOCK_INTERACT.bit();
    }

    // =====================================================================================================
    // Purge
    // =====================================================================================================

    /** Counts of what {@link #removeAllOwnedBy} deleted. */
    public record PurgeResult(int zones, int bindings) {
    }

    /** Deletes every zone and binding the player owns in every loaded dimension. */
    public static PurgeResult removeAllOwnedBy(MinecraftServer server, UUID owner) {
        int zones = 0;
        int bindings = 0;
        for (ServerLevel level : server.getAllLevels()) {
            AcousticSavedData data = AcousticSavedData.get(level);
            List<AcousticZone> ownedZones = new ArrayList<>();
            for (AcousticZone z : data.zones().values()) {
                if (z.ownerUuid().equals(owner)) {
                    ownedZones.add(z);
                }
            }
            for (AcousticZone z : ownedZones) {
                removeZone(level, data, z);
                zones++;
            }
            List<AcousticBinding> ownedBindings = new ArrayList<>();
            for (AcousticBinding b : data.bindings().values()) {
                if (b.ownerUuid().equals(owner)) {
                    ownedBindings.add(b);
                }
            }
            for (AcousticBinding b : ownedBindings) {
                removeBinding(level, data, b);
                bindings++;
            }
        }
        return new PurgeResult(zones, bindings);
    }

    // =====================================================================================================
    // Shared checks
    // =====================================================================================================

    private record CueCheck(@Nullable Denial denial, SoundCueProfile profile) {
    }

    /**
     * Applies the custom-audio rules to a cue and, for stored clips, replaces the client-supplied metadata (name,
     * format, rate, channels, length) with what the library recorded.
     */
    private static CueCheck checkCue(SoundCueProfile cue) {
        AudioService audio = AudioService.current();
        boolean referencesCustom = false;
        boolean allStored = true;
        List<CueClip> clips = new ArrayList<>(cue.clips().size());
        for (CueClip clip : cue.clips()) {
            if (clip.source() instanceof AudioSourceRef.Custom custom) {
                referencesCustom = true;
                boolean stored = audio != null && audio.hasFile(custom.sha256());
                allStored &= stored;
                LibraryIndex.Entry entry = stored ? audio.libraryEntry(custom.sha256()) : null;
                if (entry != null) {
                    clips.add(new CueClip(new AudioSourceRef.Custom(custom.sha256(), entry.displayName(),
                            entry.format(), entry.sampleRate(), entry.channels(), entry.totalFrames()), clip.range(),
                            clip.layer(), clip.delayTicks()));
                    continue;
                }
            }
            clips.add(clip);
        }
        Denial denial = ZoneRules.checkCustomAudio(referencesCustom, AAConfig.SERVER.allowCustomUploads.get(),
                allStored);
        if (denial != null) {
            return new CueCheck(denial, cue);
        }
        return new CueCheck(null, cue.withClips(clips));
    }

    @Nullable
    private static Denial reachToShape(ServerPlayer player, ZoneShape shape) {
        return ZoneRules.checkReach(ZoneRules.distanceSquaredToBlockBox(player.getX(), player.getY(), player.getZ(),
                shape.minX(), shape.minY(), shape.minZ(), shape.maxX(), shape.maxY(), shape.maxZ()));
    }

    /** Claim protection for one block: spawn protection and world border, then a break event claim mods can cancel. */
    static boolean claimsAllowAt(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (!level.mayInteract(player, pos)) {
            return false;
        }
        BlockState state = level.isLoaded(pos) ? level.getBlockState(pos) : Blocks.AIR.defaultBlockState();
        return !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, player));
    }

    /** Claim protection for a zone: one representative block per chunk column it touches (sampled when huge). */
    private static boolean claimsAllowShape(ServerPlayer player, ServerLevel level, ZoneShape shape) {
        int cx0 = shape.minX() >> 4;
        int cz0 = shape.minZ() >> 4;
        int nx = (shape.maxX() >> 4) - cx0 + 1;
        int nz = (shape.maxZ() >> 4) - cz0 + 1;
        int total = (int) Math.min((long) nx * nz, Integer.MAX_VALUE);
        int cap = ZoneRules.claimColumnCap(AAConfig.SERVER.maxZoneVolumeBlocks.get());
        int probes = ZoneRules.probedColumns(total, cap);
        int y = Math.max(level.getMinBuildHeight(), Math.min(level.getMaxBuildHeight() - 1,
                (shape.minY() + shape.maxY()) / 2));
        for (int i = 0; i < probes; i++) {
            int column = ZoneRules.sampledColumn(i, total, cap);
            int cx = cx0 + column / nz;
            int cz = cz0 + column % nz;
            int x = (Math.max(shape.minX(), cx << 4) + Math.min(shape.maxX(), (cx << 4) + 15)) / 2;
            int z = (Math.max(shape.minZ(), cz << 4) + Math.min(shape.maxZ(), (cz << 4) + 15)) / 2;
            if (!claimsAllowAt(player, level, new BlockPos(x, y, z))) {
                return false;
            }
        }
        return true;
    }
}
