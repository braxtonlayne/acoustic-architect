package net.acousticarchitect.item;

import java.util.List;
import javax.annotation.Nullable;
import net.acousticarchitect.disc.DiscData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.RecordItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * A music disc that plays an uploaded track. It is a vanilla {@link RecordItem} so every jukebox accepts it, takes
 * it out again, and counts it for redstone and the music-disc tag. What differs from vanilla discs:
 * <ul>
 *   <li>the sound event is a silent placeholder that is never played (a client mixin skips it); the track is played
 *       by the mod's own playback through {@code DiscPlay}/{@code DiscStop} messages;</li>
 *   <li>the length, the comparator level and the name come from the stack's {@code AcousticDisc} NBT, through
 *       mixins on the jukebox, because a record item itself holds one fixed length and level.</li>
 * </ul>
 * The constants given to the super constructor are only used by code that does not know about stacks.
 */
public class CustomDiscItem extends RecordItem {
    /** Level and length a caller that ignores the stack's data sees. */
    private static final int FALLBACK_COMPARATOR = 8;
    private static final int FALLBACK_LENGTH_TICKS = 20 * 60;

    public CustomDiscItem(java.util.function.Supplier<SoundEvent> placeholder, Properties properties) {
        super(FALLBACK_COMPARATOR, placeholder, properties, FALLBACK_LENGTH_TICKS);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        DiscData data = DiscData.read(stack);
        if (data == null) {
            tooltip.add(Component.translatable("item.acoustic_architect.custom_disc.empty")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        for (DiscData.Line line : data.tooltip()) {
            tooltip.add(Component.translatable(line.key(), line.args().toArray()).withStyle(ChatFormatting.GRAY));
        }
    }
}
