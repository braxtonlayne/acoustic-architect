package net.acousticarchitect.client.screen;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.client.ClientSelection;
import net.acousticarchitect.client.ClientZoneCache;
import net.acousticarchitect.client.screen.BlockTriggerDefaults.BlockKind;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Opens the Studio from the Tuning Baton's shift+right-clicks. Client thread only; the Baton calls these only on
 * the client side.
 */
public final class StudioOpener {
    private StudioOpener() {
    }

    /**
     * Shift+right-click on air: a new zone from the PosA/PosB selection, else the selected zone, else the library.
     */
    public static void openFromAir() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        BlockPos a = ClientSelection.posA(), b = ClientSelection.posB();
        BlockPos floodOrigin = a != null ? a : player.blockPosition();
        if (a != null && b != null) {
            AcousticZone zone = AcousticZone.create(player.getUUID(), player.getGameProfile().getName(),
                    new ZoneShape.Box(a, b)).withLabel(I18n.get(StudioKeys.SCREEN + "default.zone_label"));
            mc.setScreen(new AcousticStudioScreen(StudioContext.zone(zone, true, floodOrigin)));
            return;
        }
        UUID selected = ClientSelection.selectedZone();
        AcousticZone existing = selected == null ? null : ClientZoneCache.get().zone(selected);
        if (existing != null) {
            mc.setScreen(new AcousticStudioScreen(StudioContext.zone(existing, false, floodOrigin)));
        } else {
            mc.setScreen(new AcousticStudioScreen(StudioContext.library(floodOrigin)));
        }
    }

    /** Shift+right-click on a block: its binding, or a new one with triggers that suit the block. */
    public static void openForBlock(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        Block block = mc.level.getBlockState(pos).getBlock();
        String blockName = block.getName().getString();
        String subject = I18n.get(StudioKeys.SCREEN + "subject.block", blockName, pos.getX(), pos.getY(), pos.getZ());
        AcousticBinding existing = pick(ClientZoneCache.get().bindings().at(pos.asLong()), player.getUUID());
        if (existing != null) {
            mc.setScreen(new AcousticStudioScreen(StudioContext.block(existing, false, subject)));
            return;
        }
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
        BlockKind kind = id == null ? BlockKind.OTHER : BlockTriggerDefaults.classify(id.toString());
        if (kind == BlockKind.OTHER) {
            kind = kindOf(block);
        }
        AcousticBinding binding = AcousticBinding.create(player.getUUID(), player.getGameProfile().getName(),
                        new BindingTarget.Block(pos.asLong()), BlockTriggerDefaults.defaultTriggers(kind))
                .withLabel(CoreCodec.truncate(blockName, AcousticZone.MAX_LABEL));
        mc.setScreen(new AcousticStudioScreen(StudioContext.block(binding, true, subject)));
    }

    /** For modded blocks whose ids do not say what they are: go by the vanilla class they extend. */
    private static BlockKind kindOf(Block block) {
        if (block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock) {
            return BlockKind.OPENABLE;
        }
        if (block instanceof ButtonBlock || block instanceof LeverBlock) {
            return BlockKind.SWITCH;
        }
        if (block instanceof BasePressurePlateBlock) {
            return BlockKind.PRESSURE_PLATE;
        }
        if (block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof ShulkerBoxBlock
                || block instanceof EnderChestBlock) {
            return BlockKind.CONTAINER;
        }
        return block instanceof NoteBlock ? BlockKind.NOTE_BLOCK : BlockKind.OTHER;
    }

    /** Shift+right-click on a mob: the binding on it (or the rule that matches it), or a new one. */
    public static void openForEntity(LivingEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        ResourceLocation type = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        String customName = entity.hasCustomName() && entity.getCustomName() != null
                ? CoreCodec.truncate(entity.getCustomName().getString(), BindingTarget.MAX_CUSTOM_NAME) : null;
        String typeName = entity.getType().getDescription().getString();
        String subject = customName == null ? typeName
                : I18n.get(StudioKeys.SCREEN + "subject.named_entity", typeName, customName);
        BindingIndex index = ClientZoneCache.get().bindings();
        AcousticBinding existing = pick(index.forEntity(entity.getUUID()), player.getUUID());
        if (existing == null) {
            existing = matchingRule(index.entityRules(), type, customName, player.getUUID());
        }
        if (existing != null) {
            mc.setScreen(new AcousticStudioScreen(StudioContext.entity(existing, false, subject, entity.getUUID(),
                    type, customName)));
            return;
        }
        BindingTrigger trigger = entity instanceof Enemy ? BindingTrigger.ENTITY_AGGRO : BindingTrigger.ENTITY_HURT;
        AcousticBinding binding = AcousticBinding.create(player.getUUID(), player.getGameProfile().getName(),
                        new BindingTarget.Entity(entity.getUUID()), trigger.bit())
                .withLabel(CoreCodec.truncate(customName != null ? customName : typeName, AcousticZone.MAX_LABEL));
        mc.setScreen(new AcousticStudioScreen(StudioContext.entity(binding, true, subject, entity.getUUID(), type,
                customName)));
    }

    /**
     * The Studio's "New world trigger" and world trigger picker: a binding to world events (raids, thunder, deaths,
     * advancements) rather than to a block or mob. A new one listens in the whole dimension for thunder and plays
     * without a position, so it is heard wherever the player is; the inspector changes all of that.
     *
     * @param existing the world binding to edit, or null for a new one
     */
    public static void openForWorld(@Nullable AcousticBinding existing) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        String subject = I18n.get(StudioKeys.SCREEN + "subject.world");
        if (existing != null) {
            mc.setScreen(new AcousticStudioScreen(StudioContext.world(existing, false, subject)));
            return;
        }
        AcousticBinding binding = AcousticBinding.create(player.getUUID(), player.getGameProfile().getName(),
                        BindingTarget.World.dimensionWide(), BindingTrigger.THUNDER_START.bit())
                .withLabel(I18n.get(StudioKeys.SCREEN + "default.world_label"))
                .withSpatial(SpatialMode.UI_2D, 16f);
        mc.setScreen(new AcousticStudioScreen(StudioContext.world(binding, true, subject)));
    }

    /** The player's own binding if there is one, else the first. */
    @Nullable
    private static AcousticBinding pick(@Nullable AcousticBinding[] found, UUID player) {
        if (found == null || found.length == 0) {
            return null;
        }
        for (AcousticBinding binding : found) {
            if (binding.ownerUuid().equals(player)) {
                return binding;
            }
        }
        return found[0];
    }

    @Nullable
    private static AcousticBinding matchingRule(ObjectArrayList<AcousticBinding> rules, @Nullable ResourceLocation type,
                                                @Nullable String customName, UUID player) {
        AcousticBinding first = null;
        for (int i = 0; i < rules.size(); i++) {
            AcousticBinding binding = rules.get(i);
            if (!(binding.target() instanceof BindingTarget.EntityRule rule)
                    || (rule.entityType() != null && !rule.entityType().equals(type))
                    || (rule.customName() != null && !rule.customName().equals(customName))) {
                continue;
            }
            if (binding.ownerUuid().equals(player)) {
                return binding;
            }
            if (first == null) {
                first = binding;
            }
        }
        return first;
    }
}
