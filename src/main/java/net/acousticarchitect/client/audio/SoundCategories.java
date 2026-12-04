package net.acousticarchitect.client.audio;

import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.zone.Channel;
import net.minecraft.sounds.SoundSource;

/**
 * Which vanilla volume slider a cue falls under. MUSIC -> MUSIC, AMBIENT -> AMBIENT. SFX zones -> BLOCKS (world
 * sound); SFX bindings -> BLOCKS for block triggers, HOSTILE for entity aggro / proximity (boss and mob cues),
 * NEUTRAL for entity hurt / death stings.
 */
public final class SoundCategories {
    private SoundCategories() {
    }

    /** @param trigger the binding trigger, or null for a zone */
    public static SoundSource forCue(Channel channel, BindingTrigger trigger) {
        switch (channel) {
            case MUSIC:
                return SoundSource.MUSIC;
            case AMBIENT:
                return SoundSource.AMBIENT;
            default:
                if (trigger == BindingTrigger.ENTITY_AGGRO || trigger == BindingTrigger.ENTITY_PROXIMITY) {
                    return SoundSource.HOSTILE;
                }
                if (trigger == BindingTrigger.ENTITY_HURT || trigger == BindingTrigger.ENTITY_DEATH) {
                    return SoundSource.NEUTRAL;
                }
                return SoundSource.BLOCKS;
        }
    }
}
