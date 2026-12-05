package net.acousticarchitect.server;

import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.item.ReelData;

/** The pure decisions behind the Acoustic Speaker block (no game classes beyond the data types). */
public final class SpeakerRules {
    public static final String LABEL = "Speaker";
    public static final String KEY_BOUND = "message.acoustic_architect.speaker_bound";
    public static final String KEY_UNBOUND = "message.acoustic_architect.speaker_unbound";

    /** The cue of a speaker with no Reel: one note-block chime, with a short cooldown against redstone clocks. */
    public static final SoundCueProfile DEFAULT_CUE = new SoundCueProfile("Speaker chime",
            List.of(new CueClip(new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:block.note_block.chime")),
                    ClipRange.FULL)),
            PlaybackMode.ONE_SHOT, 1f, 1f, 0f, 0f, 10, 0, 0, AnalogMapping.NONE);

    /** A forward cone along the block's FACING: full gain within 45 degrees, 0.3 behind 90 degrees. */
    public static final Directivity CONE = new Directivity(true, true, 0f, 0f, 90f, 180f, 0.3f);

    /**
     * What happened to the binding of a freshly placed speaker.
     *
     * @param bound     a binding now exists
     * @param key       translation key of the message for the player
     * @param reasonKey translation key of why no binding was made (empty when bound)
     * @param reasonArgs placeholders of the reason
     */
    public record Outcome(boolean bound, String key, String reasonKey, List<String> reasonArgs) {
    }

    private SpeakerRules() {
    }

    /**
     * The binding for a speaker placed at {@code pos}: REDSTONE_RISING, 3D, the cone with {@code followFacing},
     * label "Speaker". A Reel's cue, conditions and mute flag replace the default cue; its triggers apply only when
     * they were copied from a block binding.
     */
    public static AcousticBinding defaultBinding(UUID owner, String ownerName, long pos, @Nullable ReelData reel) {
        AcousticBinding base = AcousticBinding.create(owner, ownerName, new BindingTarget.Block(pos),
                        BindingTrigger.REDSTONE_RISING.bit())
                .withLabel(LABEL).withCue(DEFAULT_CUE).withDirectivity(CONE);
        return reel == null ? base : reel.applyTo(base, true, BindingTrigger.REDSTONE_RISING.bit());
    }

    /** The permission decision: the edit service's verdict on the new binding decides whether the speaker is bound. */
    public static Outcome outcome(ZoneService.Result result) {
        if (result.success()) {
            return new Outcome(true, KEY_BOUND, "", List.of());
        }
        return new Outcome(false, KEY_UNBOUND, result.key(), result.args());
    }

    /** Whether a binding belongs to the block at {@code pos}, so it goes away with the block. */
    public static boolean attachedTo(AcousticBinding binding, long pos) {
        return binding.target() instanceof BindingTarget.Block block && block.pos() == pos;
    }
}
