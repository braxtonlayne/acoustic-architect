package net.acousticarchitect.client.audio;

import java.util.List;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ReverbPreset;

/**
 * Which reverb a playing sound gets, as one packed {@code int} so the per-tick routing allocates nothing: the
 * concrete preset's ordinal in the high 16 bits and the send gain in thousandths in the low 16; {@link #DRY} (0) is
 * no reverb. Precedence: the sound's own zone's reverb, else the reverb zone the sound is emitted from (3D sounds),
 * else the reverb zone the listener stands in. Pure; no client classes.
 */
public final class ReverbRouting {
    /** No reverb. */
    public static final int DRY = 0;
    private static final float SEND_STEPS = 1000f;

    private ReverbRouting() {
    }

    /** Packs a concrete preset and a send in {@code 0..1}; anything inaudible is {@link #DRY}. */
    public static int key(ReverbPreset preset, float send) {
        if (!preset.isConcrete() || !(send > 0f)) {
            return DRY;
        }
        int steps = Math.round(Math.min(send, 1f) * SEND_STEPS);
        return steps == 0 ? DRY : (preset.ordinal() << 16) | steps;
    }

    /** The concrete preset of a key ({@link ReverbPreset#NONE} for {@link #DRY}). */
    public static ReverbPreset preset(int key) {
        return key == DRY ? ReverbPreset.NONE : ReverbPreset.byOrdinal(key >>> 16);
    }

    /** The send gain of a key, {@code 0..1}. */
    public static float send(int key) {
        return (key & 0xFFFF) / SEND_STEPS;
    }

    /** The reverb of one zone (AUTO resolved from its volume). */
    public static int ofZone(AcousticZone zone) {
        return key(zone.acoustics().effectivePreset(zone.shape()), zone.acoustics().reverbMix());
    }

    /** The reverb of the first zone with one, in list order (zone queries return highest priority first). */
    public static int best(List<AcousticZone> zones) {
        for (int i = 0; i < zones.size(); i++) {
            int key = ofZone(zones.get(i));
            if (key != DRY) {
                return key;
            }
        }
        return DRY;
    }

    /** Own zone first, then the zone around the emitter, then the zone around the listener. */
    public static int choose(int own, int emitter, int listener) {
        return own != DRY ? own : emitter != DRY ? emitter : listener;
    }
}
