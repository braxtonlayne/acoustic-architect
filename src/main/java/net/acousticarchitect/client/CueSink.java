package net.acousticarchitect.client;

import java.util.UUID;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTrigger;

/**
 * Where server-fired binding triggers go on the client. The network layer calls {@link #fire}/{@link #stop} when a
 * {@code PlayBindingCue}/{@code StopBindingCue} message arrives; the client audio mixer implements it and installs
 * itself with {@link #install} during client setup.
 */
public interface CueSink {
    /**
     * A binding trigger fired on the server.
     *
     * @param binding     the binding (already in {@link ClientZoneCache}, sent again so the client never misses it)
     * @param trigger     which trigger fired
     * @param x           sound position (block centre or entity position)
     * @param entityId    network entity id for entity triggers (the sound follows it), or -1
     * @param analogPower redstone power 0..15 for REDSTONE_ANALOG, else -1
     */
    void fire(AcousticBinding binding, BindingTrigger trigger, double x, double y, double z, int entityId, int analogPower);

    /** Stop (fade out) any playback started by this binding, e.g. boss music when the boss dies. */
    void stop(UUID bindingId);

    /** Holder for the installed sink. */
    final class Holder {
        private static CueSink sink;

        private Holder() {
        }
    }

    static void install(CueSink sink) {
        Holder.sink = sink;
    }

    /** The installed sink; throws if the client audio system was not set up (a programming error). */
    static CueSink get() {
        CueSink sink = Holder.sink;
        if (sink == null) {
            throw new IllegalStateException("Acoustic Architect client audio is not installed");
        }
        return sink;
    }
}
