package net.acousticarchitect.server.trigger;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.EnumSet;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.core.EntityTypeIds;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.acousticarchitect.item.AcousticReelItem;
import net.acousticarchitect.server.ZoneService;
import net.acousticarchitect.item.TuningBatonItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.VanillaGameEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Server-side trigger hooks. Nothing here ticks and nothing polls: every handler starts with a primitive-map
 * lookup that rejects chunks (or worlds) without bindings.
 *
 * <ul>
 *   <li>Redstone power edges come from {@link BlockEvent.NeighborNotifyEvent}.</li>
 *   <li>Door, trapdoor, gate, lever, button and pressure plate state changes come from vanilla game events
 *       ({@link VanillaGameEvent}): those blocks change state with block-update flags that do not notify
 *       neighbours, so NeighborNotify never sees them.</li>
 *   <li>Containers, note blocks and everything else use right-click and container-close events.</li>
 *   <li>Entities use target-change, hurt and death events.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID)
public final class TriggerEvents {
    private static final Direction[] DIRECTIONS = Direction.values();

    /** The container a player has open (for the close trigger). */
    private record OpenContainer(ResourceKey<Level> dimension, long pos) {
    }

    private static final Object2ObjectOpenHashMap<UUID, OpenContainer> OPEN_CONTAINERS = new Object2ObjectOpenHashMap<>();

    private TriggerEvents() {
    }

    // ---- redstone ----

    @SubscribeEvent
    public static void onNeighborNotify(BlockEvent.NeighborNotifyEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        LevelTriggerState state = TriggerRegistry.of(level);
        BlockPos pos = event.getPos();
        BindingIndex index = state.data().bindings();
        if (!BlockTriggerDetector.mayHaveBindings(index, pos.getX(), pos.getZ())) {
            return;
        }
        EnumSet<Direction> sides = event.getNotifiedSides();
        int mask = 0;
        for (int i = 0; i < DIRECTIONS.length; i++) {
            if (sides.contains(DIRECTIONS[i])) {
                mask |= 1 << i;
            }
        }
        state.detector().onNeighborNotify(index, pos.getX(), pos.getY(), pos.getZ(), mask, state,
                level.getGameTime(), state);
    }

    /** A player started tracking a chunk: record the power of its bound blocks so the first change is an edge. */
    public static void seedWatchedChunk(ServerLevel level, long chunkKey) {
        LevelTriggerState state = TriggerRegistry.of(level);
        if (state.data().bindings().hasAnyInChunk(chunkKey)) {
            state.seedChunk(chunkKey);
        }
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            LevelTriggerState state = TriggerRegistry.of(level);
            state.detector().forgetChunk(state.data().bindings(), event.getChunk().getPos().toLong());
        }
    }

    // ---- block state changes (vanilla game events) ----

    @SubscribeEvent
    public static void onGameEvent(VanillaGameEvent event) {
        GameEvent game = event.getVanillaEvent();
        boolean open = game == GameEvent.BLOCK_OPEN;
        boolean close = game == GameEvent.BLOCK_CLOSE;
        boolean activate = game == GameEvent.BLOCK_ACTIVATE;
        boolean deactivate = game == GameEvent.BLOCK_DEACTIVATE;
        if (!open && !close && !activate && !deactivate) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Vec3 at = event.getEventPosition();
        int x = Mth.floor(at.x);
        int y = Mth.floor(at.y);
        int z = Mth.floor(at.z);
        LevelTriggerState state = TriggerRegistry.of(level);
        BindingIndex index = state.data().bindings();
        if (!index.hasAnyInChunk(ChunkPos.asLong(x >> 4, z >> 4))) {
            return;
        }
        long pos = BlockPos.asLong(x, y, z);
        BindingTrigger trigger;
        if (open) {
            trigger = BindingTrigger.BLOCK_OPEN;
        } else if (close) {
            trigger = BindingTrigger.BLOCK_CLOSE;
        } else {
            Block block = level.getBlockState(new BlockPos(x, y, z)).getBlock();
            if (block instanceof LeverBlock) {
                trigger = BindingTrigger.BLOCK_INTERACT;
            } else if (block instanceof ButtonBlock && activate) {
                trigger = BindingTrigger.BLOCK_INTERACT;
            } else if (block instanceof BasePressurePlateBlock && activate) {
                trigger = BindingTrigger.BLOCK_STEP;
            } else {
                return;
            }
        }
        AcousticBinding[] bindings = index.at(pos);
        if (bindings == null) {
            bindings = index.at(otherHalf(level, x, y, z));
        }
        TriggerDispatch.fireAll(bindings, trigger, pos, -1, level.getGameTime(), TriggerRegistry.cooldowns(), state);
    }

    /** For a door (two blocks high) the position of the other half; for anything else the same position. */
    private static long otherHalf(ServerLevel level, int x, int y, int z) {
        BlockState block = level.getBlockState(new BlockPos(x, y, z));
        if (block.getBlock() instanceof DoorBlock) {
            return BlockPos.asLong(x, block.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? y + 1 : y - 1, z);
        }
        return BlockPos.asLong(x, y, z);
    }

    // ---- right-click and containers ----

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || event.getUseBlock() == Event.Result.DENY
                || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (held.getItem() instanceof TuningBatonItem || held.getItem() instanceof AcousticReelItem) {
            return;
        }
        if (player.isSecondaryUseActive() && (!held.isEmpty() || !player.getOffhandItem().isEmpty())) {
            return;
        }
        BlockPos clicked = event.getPos();
        LevelTriggerState state = TriggerRegistry.of(level);
        BindingIndex index = state.data().bindings();
        if (!BlockTriggerDetector.mayHaveBindings(index, clicked.getX(), clicked.getZ())) {
            return;
        }
        long pos = clicked.asLong();
        AcousticBinding[] bindings = index.at(pos);
        if (bindings == null) {
            long half = connectedHalf(level.getBlockState(clicked), clicked);
            if (half != pos) {
                pos = half;
                bindings = index.at(pos);
            }
        }
        if (bindings == null) {
            return;
        }
        long gameTime = level.getGameTime();
        BlockEntity entity = level.getBlockEntity(clicked);
        if (entity instanceof MenuProvider) {
            TriggerDispatch.fireBoth(bindings, BindingTrigger.BLOCK_INTERACT, BindingTrigger.BLOCK_OPEN, pos,
                    gameTime, TriggerRegistry.cooldowns(), state);
            OPEN_CONTAINERS.put(player.getUUID(), new OpenContainer(level.dimension(), pos));
        } else {
            TriggerDispatch.fireAll(bindings, BindingTrigger.BLOCK_INTERACT, pos, -1, gameTime,
                    TriggerRegistry.cooldowns(), state);
        }
    }

    /** For a double chest the position of the other half; otherwise the same position. */
    private static long connectedHalf(BlockState block, BlockPos pos) {
        if (block.getBlock() instanceof ChestBlock && block.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            return pos.relative(ChestBlock.getConnectedDirection(block)).asLong();
        }
        return pos.asLong();
    }

    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || OPEN_CONTAINERS.isEmpty()) {
            return;
        }
        OpenContainer open = OPEN_CONTAINERS.remove(player.getUUID());
        if (open == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (!level.dimension().equals(open.dimension())) {
            return;
        }
        LevelTriggerState state = TriggerRegistry.of(level);
        TriggerDispatch.fireAll(state.data().bindings().at(open.pos()), BindingTrigger.BLOCK_CLOSE, open.pos(), -1,
                level.getGameTime(), TriggerRegistry.cooldowns(), state);
    }

    /** A player left: forget the container they had open. */
    public static void forgetPlayer(UUID player) {
        OPEN_CONTAINERS.remove(player);
    }

    // ---- entities ----

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof Mob) || !(entity.level() instanceof ServerLevel level)) {
            return;
        }
        LevelTriggerState state = TriggerRegistry.of(level);
        BindingIndex index = state.data().bindings();
        if (!index.hasEntityBindings()) {
            return;
        }
        UUID uuid = entity.getUUID();
        if (event.getNewTarget() instanceof ServerPlayer) {
            if (TriggerRegistry.aggro().begin(uuid)) {
                fireEntity(state, entity, BindingTrigger.ENTITY_AGGRO);
            }
        } else if (TriggerRegistry.aggro().end(uuid)) {
            stopAggroCues(state, entity);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        LevelTriggerState state = TriggerRegistry.of(level);
        if (state.data().bindings().hasEntityBindings()) {
            fireEntity(state, entity, BindingTrigger.ENTITY_HURT);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        LevelTriggerState state = TriggerRegistry.of(level);
        if (!state.data().bindings().hasEntityBindings()) {
            return;
        }
        if (TriggerRegistry.aggro().end(entity.getUUID())) {
            stopAggroCues(state, entity);
        }
        fireEntity(state, entity, BindingTrigger.ENTITY_DEATH);
        ZoneService.dropEntityBindings(level, entity.getUUID());
    }

    /** A mob left the world (despawned, unloaded): end its aggro episode and its aggro music. */
    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (TriggerRegistry.aggro().isEmpty() || !(event.getEntity() instanceof LivingEntity entity)
                || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (TriggerRegistry.aggro().end(entity.getUUID())) {
            stopAggroCues(TriggerRegistry.of(level), entity);
        }
    }

    /** The entity being dispatched, reused for every event (server thread only) so the hooks allocate nothing. */
    private static final class EntityCue implements TriggerDispatch.EntityView, TriggerDispatch.EntitySink {
        @Nullable
        LivingEntity entity;
        @Nullable
        ServerLevel level;
        @Nullable
        GroupState groups;

        @Nullable
        @Override
        public ResourceLocation typeId() {
            return TriggerEvents.typeId(entity);
        }

        @Nullable
        @Override
        public String customName() {
            return TriggerEvents.customName(entity);
        }

        @Override
        public void fire(AcousticBinding binding, BindingTrigger trigger) {
            CueSender.fire(level, groups, binding, trigger, entity.getX(), entity.getY(0.5), entity.getZ(), entity.getId(), -1);
        }
    }

    private static final EntityCue ENTITY_CUE = new EntityCue();

    private static void fireEntity(LevelTriggerState state, LivingEntity entity, BindingTrigger trigger) {
        EntityCue cue = ENTITY_CUE;
        cue.entity = entity;
        cue.level = state.level();
        cue.groups = state.data().groups();
        try {
            TriggerDispatch.fireEntity(state.data().bindings(), entity.getUUID(), cue, trigger,
                    cue.level.getGameTime(), TriggerRegistry.cooldowns(), cue);
        } finally {
            cue.entity = null;
            cue.level = null;
            cue.groups = null;
        }
    }

    private static void stopAggroCues(LevelTriggerState state, LivingEntity entity) {
        TriggerDispatch.forEachMatch(state.data().bindings(), entity.getUUID(), typeId(entity), customName(entity),
                BindingTrigger.ENTITY_AGGRO, binding -> CueSender.stop(state.level(), binding.id()));
    }

    @Nullable
    private static ResourceLocation typeId(LivingEntity entity) {
        return EntityTypeIds.of(entity.getType());
    }

    @Nullable
    private static String customName(LivingEntity entity) {
        return entity.hasCustomName() ? entity.getCustomName().getString() : null;
    }
}
