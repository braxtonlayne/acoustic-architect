package net.acousticarchitect.item;

import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.block.AABlocks;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** The mod's items. */
public final class AAItems {
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, AcousticArchitect.MOD_ID);

    public static final RegistryObject<Item> TUNING_BATON =
            ITEMS.register("tuning_baton", () -> new TuningBatonItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> ACOUSTIC_REEL =
            ITEMS.register("acoustic_reel", () -> new AcousticReelItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> SPEAKER =
            ITEMS.register("speaker", () -> new BlockItem(AABlocks.SPEAKER.get(), new Item.Properties()));

    private AAItems() {
    }

    /** Registers the items and the creative tab listing on the mod event bus. */
    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(AAItems::onCreativeTab);
    }

    private static void onCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(TUNING_BATON);
            event.accept(ACOUSTIC_REEL);
            event.accept(SPEAKER);
        }
    }
}
