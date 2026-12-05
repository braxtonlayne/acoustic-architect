package net.acousticarchitect.core.binding;

import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * A sound cone for a binding (OpenAL's cone model). Inside {@code innerAngle / 2} of the axis the gain is 1, outside
 * {@code outerAngle / 2} it is {@code outerGain}, and it is interpolated linearly between. The axis is given by
 * {@code yaw}/{@code pitch} (Minecraft convention: yaw 0 looks along +Z, yaw -90 along +X, pitch -90 straight up) or,
 * with {@code followFacing} on a block target, by the block's FACING / HORIZONTAL_FACING property.
 */
public record Directivity(boolean enabled, boolean followFacing, float yaw, float pitch, float innerAngle,
                          float outerAngle, float outerGain) {
    /** No cone: the sound is omnidirectional. */
    public static final Directivity OFF = new Directivity(false, false, 0f, 0f, 360f, 360f, 1f);

    /** Gain 0..1 for a listener at offset (dx, dy, dz) from the source, using this record's yaw/pitch axis. */
    public float gainToward(double dx, double dy, double dz) {
        if (!enabled) {
            return 1f;
        }
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double cp = Math.cos(pitchRad);
        return gainAlong(-Math.sin(yawRad) * cp, -Math.sin(pitchRad), Math.cos(yawRad) * cp, dx, dy, dz);
    }

    /**
     * Gain 0..1 for a listener at offset (dx, dy, dz) from the source when the cone axis is (ax, ay, az) (any length;
     * used for {@code followFacing}). Allocation-free.
     */
    public float gainAlong(double ax, double ay, double az, double dx, double dy, double dz) {
        if (!enabled) {
            return 1f;
        }
        double lenA = Math.sqrt(ax * ax + ay * ay + az * az);
        double lenD = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (lenA < 1e-9 || lenD < 1e-9) {
            return 1f;
        }
        double cos = (ax * dx + ay * dy + az * dz) / (lenA * lenD);
        double angle = Math.toDegrees(Math.acos(cos < -1.0 ? -1.0 : Math.min(cos, 1.0)));
        double inner = innerAngle * 0.5;
        double outer = outerAngle * 0.5;
        if (angle <= inner) {
            return 1f;
        }
        if (angle >= outer) {
            return outerGain;
        }
        double t = (angle - inner) / (outer - inner);
        return (float) (1.0 + t * (outerGain - 1.0));
    }

    /**
     * Writes the unit vector a (yaw, pitch) in degrees points along into {@code out[0..2]}; same convention as
     * {@link #gainToward}. Allocation-free.
     */
    public static void directionFor(float yaw, float pitch, float[] out) {
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double cp = Math.cos(pitchRad);
        out[0] = (float) (-Math.sin(yawRad) * cp);
        out[1] = (float) -Math.sin(pitchRad);
        out[2] = (float) (Math.cos(yawRad) * cp);
    }

    public Directivity sanitized() {
        float inner = CoreCodec.clamp(innerAngle, 0f, 360f);
        return new Directivity(enabled, followFacing, CoreCodec.clamp(yaw, -180f, 180f),
                CoreCodec.clamp(pitch, -90f, 90f), inner, CoreCodec.clamp(outerAngle, inner, 360f),
                CoreCodec.clamp(outerGain, 0f, 1f));
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(enabled);
        buf.writeBoolean(followFacing);
        buf.writeFloat(yaw);
        buf.writeFloat(pitch);
        buf.writeFloat(innerAngle);
        buf.writeFloat(outerAngle);
        buf.writeFloat(outerGain);
    }

    public static Directivity read(FriendlyByteBuf buf) {
        return new Directivity(buf.readBoolean(), buf.readBoolean(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("enabled", enabled);
        tag.putBoolean("followFacing", followFacing);
        tag.putFloat("yaw", yaw);
        tag.putFloat("pitch", pitch);
        tag.putFloat("inner", innerAngle);
        tag.putFloat("outer", outerAngle);
        tag.putFloat("outerGain", outerGain);
        return tag;
    }

    /** Missing keys load as the {@link #OFF} values. */
    public static Directivity load(CompoundTag tag) {
        return new Directivity(tag.getBoolean("enabled"), tag.getBoolean("followFacing"), tag.getFloat("yaw"),
                tag.getFloat("pitch"), tag.contains("inner") ? tag.getFloat("inner") : 360f,
                tag.contains("outer") ? tag.getFloat("outer") : 360f,
                tag.contains("outerGain") ? tag.getFloat("outerGain") : 1f);
    }
}
