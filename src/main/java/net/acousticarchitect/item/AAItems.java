package net.acousticarchitect.item;

import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.block.AABlocks;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** The mod's items. */
public final class AAItems {
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, AcousticArchitect.MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, AcousticArchitect.MOD_ID);

    /**
     * The sound event custom discs carry because a record item must have one. It has no entry in sounds.json and a
     * client mixin never plays it; the disc's track is played by the mod itself.
     */
    public static final RegistryObject<SoundEvent> DISC_PLACEHOLDER = SOUNDS.register("disc_placeholder",
            () -> SoundEvent.createVariableRangeEvent(CoreCodec.parseId(AcousticArchitect.MOD_ID + ":disc_placeholder")));

    public static final RegistryObject<Item> TUNING_BATON =
            ITEMS.register("tuning_baton", () -> new TuningBatonItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> ACOUSTIC_REEL =
            ITEMS.register("acoustic_reel", () -> new AcousticReelItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> SPEAKER =
            ITEMS.register("speaker", () -> new BlockItem(AABlocks.SPEAKER.get(), new Item.Properties()));
    public static final RegistryObject<Item> BLANK_DISC =
            ITEMS.register("blank_disc", () -> new Item(new Item.Properties().stacksTo(16)));
    /** A burned disc; not craftable and not in the creative tab, because without a track it is silent. */
    public static final RegistryObject<Item> CUSTOM_DISC = ITEMS.register("custom_disc",
            () -> new CustomDiscItem(DISC_PLACEHOLDER, new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    private AAItems() {
    }

    /** Registers the items and the creative tab listing on the mod event bus. */
    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(AAItems::onCreativeTab);
    }

    private static void onCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(TUNING_BATON);
            event.accept(ACOUSTIC_REEL);
            event.accept(SPEAKER);
            event.accept(BLANK_DISC);
        }
    }
}
