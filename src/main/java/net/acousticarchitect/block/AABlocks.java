package net.acousticarchitect.block;

import net.acousticarchitect.AcousticArchitect;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** The mod's blocks. The block item is registered in {@link net.acousticarchitect.item.AAItems}. */
public final class AABlocks {
    private static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, AcousticArchitect.MOD_ID);

    public static final RegistryObject<Block> SPEAKER = BLOCKS.register("speaker", () -> new SpeakerBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.0f, 6.0f).sound(SoundType.METAL)
                    .pushReaction(PushReaction.BLOCK)));

    private AABlocks() {
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }
}
