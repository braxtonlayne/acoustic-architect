package net.acousticarchitect.item;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneTrigger;
import net.acousticarchitect.server.ZoneRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/**
 * What an Acoustic Reel carries: a copied sound profile (cue, conditions, mute flag) and the trigger mask of the
 * thing it was copied from. Stored in the stack's NBT under {@code "AcousticReel"}.
 *
 * @param fromZone true if copied from a zone ({@code triggersMask} then holds {@link ZoneTrigger} bits, which mean
 *                 nothing for a binding), false if copied from a binding ({@link BindingTrigger} bits)
 */
public record ReelData(SoundCueProfile cue, Conditions conditions, boolean muteVanilla, int triggersMask,
                       boolean fromZone) {
    public static final String TAG = "AcousticReel";

    public static ReelData fromBinding(AcousticBinding binding) {
        return new ReelData(binding.cue(), binding.conditions(), binding.muteVanillaSound(), binding.triggersMask(),
                false);
    }

    public static ReelData fromZone(AcousticZone zone) {
        return new ReelData(zone.cue(), zone.conditions(), zone.muteVanillaSound(), zone.triggersMask(), true);
    }

    /** Copy with every value clamped to its legal range. */
    public ReelData sanitized() {
        return new ReelData(cue.sanitized(), conditions.sanitized(), muteVanilla, triggersMask, fromZone);
    }

    /**
     * The trigger mask to give a binding created from this reel: the copied triggers if they came from a binding
     * and fit the target kind, otherwise {@code defaultMask}.
     */
    public int triggersFor(boolean blockTarget, int defaultMask) {
        if (fromZone) {
            return defaultMask;
        }
        int allowed = ZoneRules.allowedTriggers(triggersMask, blockTarget);
        return allowed != 0 ? allowed : defaultMask;
    }

    /** The binding with this reel's profile applied (identity, owner, target and routing are kept). */
    public AcousticBinding applyTo(AcousticBinding base, boolean blockTarget, int defaultTriggers) {
        return base.withCue(cue).withConditions(conditions).withMuteVanillaSound(muteVanilla)
                .withTriggersMask(triggersFor(blockTarget, defaultTriggers));
    }

    /** Names of the stored triggers (enum constant names), for the tooltip. */
    public List<String> triggerNames() {
        List<String> names = new ArrayList<>();
        if (fromZone) {
            for (ZoneTrigger t : ZoneTrigger.values()) {
                if ((triggersMask & t.bit()) != 0) {
                    names.add(t.name());
                }
            }
        } else {
            for (BindingTrigger t : BindingTrigger.values()) {
                if ((triggersMask & t.bit()) != 0) {
                    names.add(t.name());
                }
            }
        }
        return names;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("cue", cue.save());
        tag.put("conditions", conditions.save());
        tag.putBoolean("muteVanilla", muteVanilla);
        tag.putInt("triggers", triggersMask);
        tag.putBoolean("fromZone", fromZone);
        return tag;
    }

    /** Loads and sanitizes; throws {@link IllegalArgumentException} if the tag is damaged. */
    public static ReelData load(CompoundTag tag) {
        return new ReelData(SoundCueProfile.load(tag.getCompound("cue")),
                Conditions.load(tag.getCompound("conditions")), tag.getBoolean("muteVanilla"),
                tag.getInt("triggers"), tag.getBoolean("fromZone")).sanitized();
    }

    /** The reel's stored profile, or null if the stack has none (or a damaged one). */
    @Nullable
    public static ReelData read(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(TAG, Tag.TAG_COMPOUND)) {
            return null;
        }
        try {
            return load(root.getCompound(TAG));
        } catch (RuntimeException e) {
            return null;
        }
    }

    public void writeTo(ItemStack stack) {
        stack.getOrCreateTag().put(TAG, save());
    }
}
