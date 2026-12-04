package net.acousticarchitect.core.zone;

/**
 * The parameters of an EFX (EAX) reverb, in the units and order of OpenAL Soft's {@code EFXEAXREVERBPROPERTIES}
 * (the reflection/late-reverb pan vectors are always zero and left out). {@link #inEfxRange()} checks every value
 * against the legal range of the EFX extension, so the client can hand them to OpenAL unchanged.
 */
public record ReverbParams(float density, float diffusion, float gain, float gainHF, float gainLF, float decayTime,
                           float decayHFRatio, float decayLFRatio, float reflectionsGain, float reflectionsDelay,
                           float lateReverbGain, float lateReverbDelay, float echoTime, float echoDepth,
                           float modulationTime, float modulationDepth, float airAbsorptionGainHF, float hfReference,
                           float lfReference, float roomRolloffFactor, boolean decayHFLimit) {

    /** True when every value lies inside the range the EFX extension accepts for the EAX reverb effect. */
    public boolean inEfxRange() {
        return in(density, 0f, 1f) && in(diffusion, 0f, 1f) && in(gain, 0f, 1f) && in(gainHF, 0f, 1f)
                && in(gainLF, 0f, 1f) && in(decayTime, 0.1f, 20f) && in(decayHFRatio, 0.1f, 2f)
                && in(decayLFRatio, 0.1f, 2f) && in(reflectionsGain, 0f, 3.16f) && in(reflectionsDelay, 0f, 0.3f)
                && in(lateReverbGain, 0f, 10f) && in(lateReverbDelay, 0f, 0.1f) && in(echoTime, 0.075f, 0.25f)
                && in(echoDepth, 0f, 1f) && in(modulationTime, 0.04f, 4f) && in(modulationDepth, 0f, 1f)
                && in(airAbsorptionGainHF, 0.892f, 1f) && in(hfReference, 1000f, 20000f)
                && in(lfReference, 20f, 1000f) && in(roomRolloffFactor, 0f, 10f);
    }

    private static boolean in(float v, float lo, float hi) {
        return v >= lo && v <= hi;
    }
}
