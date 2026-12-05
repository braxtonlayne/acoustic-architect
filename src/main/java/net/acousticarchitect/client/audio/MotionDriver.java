package net.acousticarchitect.client.audio;

import java.util.function.Consumer;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.spatial.Doppler;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.spatial.MovingSource;
import net.acousticarchitect.core.spatial.VelocityTracker;
import net.acousticarchitect.core.zone.AcousticZone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.sounds.ChannelAccess;

/**
 * Wave J moving sounds and Doppler for one {@link AcousticSoundInstance}: moves the sound along its zone's or binding's
 * {@link MotionPath} each tick and keeps the OpenAL source velocity ({@link DopplerEffect}) in step with the path, the
 * entity it rides on and the listener. Client thread, allocation-free per tick (the sound-thread task is one reused
 * {@link Consumer}).
 *
 * <p>Only positional (mono, not relative) sounds that are not SCATTER voices are driven; for anything else
 * {@link #enabled()} is false and the instance keeps its own position. Anchors: a zone's route starts at its shape's
 * minimum corner ({@link AcousticZone#motionAnchor}), a binding's at the position its trigger fired at, an entity
 * binding's at the entity (followed every tick). A zone without a route stays at its centre as before.
 *
 * <p>An edit that replaces the source in place ({@link AcousticSoundInstance#replaceSource}) is picked up on the next
 * tick: the new route and factor apply from the current time on.
 */
public final class MotionDriver {
    /** Velocity change (blocks per second, per axis) worth sending to the sound thread. */
    private static final float SEND_DELTA = 0.05f;

    private final AcousticSoundInstance inst;
    private final boolean enabled;
    private final double baseX;
    private final double baseY;
    private final double baseZ;
    private final MovingSource moving = new MovingSource();
    private final VelocityTracker listener = new VelocityTracker();
    private final double[] scratch = new double[3];
    private final double[] rel = new double[3];
    private Object origin;
    private boolean following;
    private double approach;
    private float pitchFactor = 1f;
    private final float[] sent = new float[3];
    private volatile float pendingX;
    private volatile float pendingY;
    private volatile float pendingZ;
    private final Consumer<com.mojang.blaze3d.audio.Channel> velocityTask =
            channel -> DopplerEffect.apply(channel, pendingX, pendingY, pendingZ);

    /**
     * @param enabled true for a positional, non-SCATTER sound
     * @param x       the position the instance starts at (zone centre, or where the binding fired)
     */
    MotionDriver(AcousticSoundInstance inst, CueSource src, boolean enabled, double x, double y, double z) {
        this.inst = inst;
        this.enabled = enabled;
        this.baseX = x;
        this.baseY = y;
        this.baseZ = z;
        this.origin = src.origin();
        if (enabled) {
            moving.start(pathOf(origin), dopplerOf(origin), x, y, z);
            placeAnchor();
            syncToSharedTimeline();
        }
    }

    /**
     * A synced-start zone's route runs on the zone's shared timeline, like its audio
     * ({@link AcousticSoundInstance#syncTo}): the clock starts at {@code gameTime - syncAnchorTick}, so every player
     * hears the sound at the same point of the route. Done for every synced zone with a route, looping or not.
     */
    private void syncToSharedTimeline() {
        if (origin instanceof AcousticZone zone && zone.syncedStart() && moving.moving()) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null) {
                moving.setElapsedTicks(MovingSource.syncedElapsedTicks(level.getGameTime(), zone.syncAnchorTick()));
            }
        }
    }

    private static MotionPath pathOf(Object origin) {
        if (origin instanceof AcousticZone zone) {
            return zone.motion();
        }
        if (origin instanceof AcousticBinding binding) {
            return binding.motion();
        }
        return MotionPath.NONE;
    }

    private static float dopplerOf(Object origin) {
        if (origin instanceof AcousticZone zone) {
            return zone.doppler();
        }
        if (origin instanceof AcousticBinding binding) {
            return binding.doppler();
        }
        return 0f;
    }

    /** A zone route is anchored at the zone's minimum corner; a stationary zone sound stays at its centre. */
    private void placeAnchor() {
        if (following) {
            return;
        }
        if (origin instanceof AcousticZone zone && moving.moving()) {
            zone.motionAnchor(scratch);
            moving.setAnchor(scratch[0], scratch[1], scratch[2]);
        } else {
            moving.setAnchor(baseX, baseY, baseZ);
        }
    }

    /** The followed entity is at (x, y, z) this tick; call before {@link #tick}. */
    void follow(double x, double y, double z) {
        if (enabled) {
            following = true;
            moving.followAnchor(x, y, z);
        }
    }

    /** The followed entity is gone: the route continues from where it was last seen. */
    void stopFollowing() {
        moving.stopFollowing();
    }

    /**
     * Advances one tick: takes an edited route, moves along it and, when Doppler is on, updates the velocity for the
     * listener at (lx, ly, lz) and queues it to the sound thread if it changed.
     */
    void tick(CueSource src, double lx, double ly, double lz) {
        if (!enabled) {
            return;
        }
        if (src.origin() != origin) {
            origin = src.origin();
            moving.configure(pathOf(origin), dopplerOf(origin));
            placeAnchor();
        }
        moving.tick();
        updateDoppler(lx, ly, lz);
    }

    private void updateDoppler(double lx, double ly, double lz) {
        if (moving.dopplerOn()) {
            listener.sample(lx, ly, lz);
            Doppler.relativeVelocity(moving.vx(), moving.vy(), moving.vz(), listener.vx(), listener.vy(), listener.vz(),
                    moving.doppler(), rel);
            approach = Doppler.approachSpeed(moving.x(), moving.y(), moving.z(), rel[0], rel[1], rel[2], lx, ly, lz);
            pitchFactor = Doppler.pitchFactor(approach);
        } else {
            listener.reset();
            rel[0] = 0;
            rel[1] = 0;
            rel[2] = 0;
            approach = 0;
            pitchFactor = 1f;
        }
        if (DopplerEffect.isAvailable()) {
            pushVelocity();
        }
    }

    private void pushVelocity() {
        float x = (float) rel[0];
        float y = (float) rel[1];
        float z = (float) rel[2];
        if (Math.abs(x - sent[0]) < SEND_DELTA && Math.abs(y - sent[1]) < SEND_DELTA && Math.abs(z - sent[2]) < SEND_DELTA
                && !(x == 0f && y == 0f && z == 0f && (sent[0] != 0f || sent[1] != 0f || sent[2] != 0f))) {
            return;
        }
        ChannelAccess.ChannelHandle handle = inst.channelHandle();
        if (handle == null) {
            return; // not started yet: try again next tick
        }
        sent[0] = x;
        sent[1] = y;
        sent[2] = z;
        pendingX = x;
        pendingY = y;
        pendingZ = z;
        handle.execute(velocityTask);
    }

    // ---------------------------------------------------------------------------------------------- queries

    /** True when this driver places the sound (positional and not a SCATTER voice). */
    public boolean enabled() {
        return enabled;
    }

    /** True while a route moves the sound. */
    public boolean moving() {
        return enabled && moving.moving();
    }

    /** True while Doppler is on for this sound. */
    public boolean dopplerOn() {
        return enabled && moving.dopplerOn();
    }

    public double x() {
        return moving.x();
    }

    public double y() {
        return moving.y();
    }

    public double z() {
        return moving.z();
    }

    /** Seconds along the route since the sound started. */
    public double seconds() {
        return moving.seconds();
    }

    public MotionPath path() {
        return moving.path();
    }

    public float dopplerFactor() {
        return moving.doppler();
    }

    public double anchorX() {
        return moving.anchorX();
    }

    public double anchorY() {
        return moving.anchorY();
    }

    public double anchorZ() {
        return moving.anchorZ();
    }

    /** World velocity of the sound (route plus anchor), blocks per second. */
    public double velocityX() {
        return moving.vx();
    }

    public double velocityY() {
        return moving.vy();
    }

    public double velocityZ() {
        return moving.vz();
    }

    /** The velocity last queued to OpenAL (relative to the listener, scaled by the factor); zero without Doppler. */
    public float sentVelocityX() {
        return sent[0];
    }

    public float sentVelocityY() {
        return sent[1];
    }

    public float sentVelocityZ() {
        return sent[2];
    }

    /** Scaled speed at which the sound closes in on the listener (positive approaching), blocks per second. */
    public double approachSpeed() {
        return approach;
    }

    /** The pitch multiplier the Doppler shift gives right now (1 without Doppler). */
    public float pitchFactor() {
        return pitchFactor;
    }

    /** The pitch multiplier the instance applies itself: only when OpenAL velocity is unusable. */
    float fallbackPitch() {
        return DopplerEffect.isAvailable() ? 1f : pitchFactor;
    }

    /** Result text of the last OpenAL velocity operation (dev diagnostics). */
    public static String status() {
        return DopplerEffect.lastResult();
    }
}
