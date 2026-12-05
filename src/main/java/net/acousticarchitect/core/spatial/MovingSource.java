package net.acousticarchitect.core.spatial;

/**
 * Where one playing sound is and how fast it moves: its anchor (a zone's minimum corner, the block or point a binding
 * fired at, or the entity it follows) plus its {@link MotionPath} evaluated at the time since the sound started.
 * One per playing instance, advanced once per game tick on the client thread; allocation-free after construction.
 *
 * <p>Time is counted in game ticks, so a paused game (which stops ticking sounds) also pauses the route. The velocity is
 * the path's own velocity plus the anchor's (an entity the sound rides on), and is what the Doppler shift is computed
 * from; a stationary path with a Doppler factor still shifts when its entity moves.
 */
public final class MovingSource {
    private MotionPath path = MotionPath.NONE;
    private float doppler;
    private double ax;
    private double ay;
    private double az;
    private final VelocityTracker anchorVelocity = new VelocityTracker();
    private long ticks;
    private final double[] scratch = new double[3];
    private double x;
    private double y;
    private double z;
    private double vx;
    private double vy;
    private double vz;

    /** Starts a new sound instance at time 0 with this route, Doppler factor and anchor. */
    public void start(MotionPath path, float doppler, double anchorX, double anchorY, double anchorZ) {
        ticks = 0;
        anchorVelocity.reset();
        configure(path, doppler);
        setAnchor(anchorX, anchorY, anchorZ);
    }

    /** Takes an edited route and factor while playing; the time since the start is kept. */
    public void configure(MotionPath path, float doppler) {
        this.path = path == null ? MotionPath.NONE : path;
        this.doppler = Float.isNaN(doppler) ? 0f : Math.max(0f, Math.min(doppler, Doppler.MAX_FACTOR));
        compute();
    }

    /** Moves the anchor without giving it a velocity (a zone edit, a fixed binding position). */
    public void setAnchor(double anchorX, double anchorY, double anchorZ) {
        ax = anchorX;
        ay = anchorY;
        az = anchorZ;
        compute();
    }

    /**
     * Moves the anchor to where the followed entity is this tick; the change since the last call becomes the anchor's
     * velocity. Call before {@link #tick}.
     */
    public void followAnchor(double anchorX, double anchorY, double anchorZ) {
        anchorVelocity.sample(anchorX, anchorY, anchorZ);
        ax = anchorX;
        ay = anchorY;
        az = anchorZ;
    }

    /** The followed entity is gone: the anchor stays where it was and stops moving. */
    public void stopFollowing() {
        anchorVelocity.reset();
    }

    /** Advances one game tick and recomputes position and velocity. */
    public void tick() {
        ticks++;
        compute();
    }

    /** Sets the elapsed time in ticks (e.g. to join a synced start late) and recomputes. */
    public void setElapsedTicks(long elapsed) {
        ticks = Math.max(0L, elapsed);
        compute();
    }

    /**
     * Ticks a synced-start sound's route has run on the shared timeline: {@code gameTime - anchorTick}, 0 when the
     * clock is behind the anchor or there is no anchor ({@code anchorTick <= 0}). Every player who computes this from
     * the same level game time is at the same point of the route; LOOP and PING_PONG wrap, ONCE holds at its end.
     */
    public static long syncedElapsedTicks(long gameTime, long anchorTick) {
        if (anchorTick <= 0L || gameTime <= anchorTick) {
            return 0L;
        }
        return gameTime - anchorTick;
    }

    private void compute() {
        double t = seconds();
        path.positionAt(t, scratch);
        x = ax + scratch[0];
        y = ay + scratch[1];
        z = az + scratch[2];
        path.velocityAt(t, scratch);
        vx = scratch[0] + anchorVelocity.vx();
        vy = scratch[1] + anchorVelocity.vy();
        vz = scratch[2] + anchorVelocity.vz();
    }

    /** Seconds since the start, as the route reads them. */
    public double seconds() {
        return ticks * VelocityTracker.TICK_SECONDS;
    }

    /** True when the route moves the sound away from its anchor over time. */
    public boolean moving() {
        return !path.isStationary();
    }

    /** True when the Doppler factor is on. */
    public boolean dopplerOn() {
        return Doppler.enabled(doppler);
    }

    public MotionPath path() {
        return path;
    }

    public float doppler() {
        return doppler;
    }

    /** World position: anchor plus the route offset now. */
    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    /** World velocity in blocks per second: route plus anchor. */
    public double vx() {
        return vx;
    }

    public double vy() {
        return vy;
    }

    public double vz() {
        return vz;
    }

    public double anchorX() {
        return ax;
    }

    public double anchorY() {
        return ay;
    }

    public double anchorZ() {
        return az;
    }
}
