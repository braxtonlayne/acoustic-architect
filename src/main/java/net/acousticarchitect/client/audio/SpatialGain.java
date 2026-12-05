package net.acousticarchitect.client.audio;

import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.zone.Falloff;
import net.minecraft.core.Direction;

/**
 * The pure maths behind distance falloff and sound cones, so {@link AcousticSoundInstance} only feeds it numbers.
 * Everything here is allocation-free. The heard gain of a positional sound is
 * {@code falloff x cone x occlusion x fades}; the first two come from here.
 *
 * <p>Falloff: {@code LINEAR} stays the sound engine's own ramp (Minecraft's linear attenuation over the cue's
 * distance), so it is never recomputed here. {@code SMOOTH} and {@code FLAT} play with no engine attenuation (the
 * engine still pans by position) and the instance multiplies {@link Falloff#gainAt} of the listener distance into its
 * volume every tick; that reproduces the curve exactly, which OpenAL's distance models cannot (they have no
 * smoothstep or knee).
 *
 * <p>Cone: OpenAL cones are used when the source is mono (all positional cues are, since the mixer downmixes them), the
 * cue is positional and the device accepted the parameters; otherwise {@link #coneMode} selects {@code SOFTWARE}, where
 * the instance multiplies {@link Directivity#gainAlong} into its volume. OpenAL only spatialises mono buffers: a
 * stereo buffer would ignore the cone, which is why a non-mono positional source is routed to the software path.
 */
public final class SpatialGain {
    /** How a cone is applied to a sound. */
    public enum ConeMode {
        /** No cone: directivity off, or a sound with no position (UI_2D ignores directivity). */
        NONE,
        /** OpenAL's AL_CONE_* parameters on the source. */
        OPENAL,
        /** The instance volume is scaled by the cone gain. */
        SOFTWARE
    }

    private SpatialGain() {
    }

    /** Picks how the cone of a sound is applied. */
    public static ConeMode coneMode(boolean directivityEnabled, boolean positional, boolean mono, boolean openAlCones) {
        if (!directivityEnabled || !positional) {
            return ConeMode.NONE;
        }
        return mono && openAlCones ? ConeMode.OPENAL : ConeMode.SOFTWARE;
    }

    /** True when the instance must drive the distance gain itself (a non-LINEAR falloff on a positional sound). */
    public static boolean curveDrivenFalloff(Falloff falloff, boolean positional) {
        return positional && falloff != Falloff.LINEAR;
    }

    /** Gain of {@code falloff} at the distance from the listener (lx, ly, lz) to the source (sx, sy, sz). */
    public static float falloffGain(Falloff falloff, double sx, double sy, double sz, double lx, double ly, double lz,
                                    float attenuationDistance) {
        double dx = lx - sx;
        double dy = ly - sy;
        double dz = lz - sz;
        return falloff.gainAt((float) Math.sqrt(dx * dx + dy * dy + dz * dz), attenuationDistance);
    }

    /** Cone gain for a cone axis (ax, ay, az) and a listener at (lx, ly, lz) from a source at (sx, sy, sz). */
    public static float coneGain(Directivity cone, float ax, float ay, float az, double sx, double sy, double sz,
                                 double lx, double ly, double lz) {
        return cone.gainAlong(ax, ay, az, lx - sx, ly - sy, lz - sz);
    }

    /** The product of the spatial factors; each is in {@code [0, 1]}. */
    public static float combine(float falloff, float cone, float occlusion) {
        return falloff * cone * occlusion;
    }

    /** Writes the unit vector a block with this FACING / HORIZONTAL_FACING value points out of into {@code out[0..2]}. */
    public static void facingAxis(Direction facing, float[] out) {
        out[0] = facing.getStepX();
        out[1] = facing.getStepY();
        out[2] = facing.getStepZ();
    }

    /** True when {@code (ax, ay, az)} differs from {@code (bx, by, bz)} by more than about a degree (both unit length). */
    public static boolean axisChanged(float ax, float ay, float az, float bx, float by, float bz) {
        return ax * bx + ay * by + az * bz < 0.99985f;
    }
}
