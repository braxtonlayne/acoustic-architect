package net.acousticarchitect.client.studio.impl;

import com.mojang.blaze3d.audio.Channel;
import java.util.function.Consumer;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.client.audio.AcousticSoundInstance;
import net.acousticarchitect.client.audio.PcmAudioStream;
import net.acousticarchitect.mixin.client.ChannelAccessor;
import net.acousticarchitect.mixin.client.SoundEngineAccessor;
import net.acousticarchitect.mixin.client.SoundManagerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.ChannelAccess;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.SOFTSourceLatency;

/**
 * Measures where one preview sound really is: asks its OpenAL source, on the sound thread, how far it has played
 * ({@code AL_SAMPLE_OFFSET} within the queued buffers, less the device's output latency when OpenAL reports it) and
 * publishes that to a {@link HeardClock} for the client thread. The engine decodes up to four seconds ahead of the
 * speakers, so counting what was decoded cannot place a playhead; the source's own position can.
 *
 * <p>The client thread asks for a measurement at most every {@link #INTERVAL_NANOS} and carries the last one forward
 * in between, so a frame costs one lock and a few multiplications. One probe serves one sound instance.
 */
public final class PlayheadProbe implements Consumer<Channel> {
    /** Time between measurements; the clock carries the playhead between them. */
    static final long INTERVAL_NANOS = 50_000_000L;
    /** This many measurements in a row that do not add up, and the probe gives up. */
    private static final int MAX_MISSES = 5;

    private static final int UNKNOWN = 0;
    private static final int AVAILABLE = 1;
    private static final int UNAVAILABLE = 2;
    /** Whether {@code AL_SOFT_source_latency} can be used; decided on the sound thread. */
    private static volatile int latencyQuery = UNKNOWN;
    private static volatile boolean warned;

    private final AcousticSoundInstance inst;
    private final HeardClock clock = new HeardClock();
    /** Scratch for the latency query: sample offset (32.32 fixed point), latency in nanoseconds. Sound thread only. */
    private final long[] offsetAndLatency = new long[2];
    private volatile boolean pending;
    private volatile boolean broken;
    /** Sound thread only. */
    private int misses;
    /** Client thread only. */
    private long lastRequestNanos;
    private boolean requested;

    public PlayheadProbe(AcousticSoundInstance inst) {
        this.inst = inst;
    }

    /** True once OpenAL has refused to be measured: {@link #heardFrames} then returns -1. */
    public boolean isBroken() {
        return broken;
    }

    /**
     * Frames of the stream heard at {@code nowNanos}: 0 until the source has been measured, and
     * {@link HeardClock#UNKNOWN} once OpenAL has refused to be measured (the caller then uses its estimate).
     * Client thread; schedules the next measurement when one is due.
     */
    public long heardFrames(long nowNanos, PcmAudioStream stream, int frameBytes) {
        if (broken) {
            return HeardClock.UNKNOWN;
        }
        if (!pending && (!requested || nowNanos - lastRequestNanos >= INTERVAL_NANOS)) {
            request(nowNanos);
        }
        long heard = clock.read(nowNanos, stream.bytesStreamed() / frameBytes);
        return heard == HeardClock.UNKNOWN ? 0L : heard;
    }

    private void request(long nowNanos) {
        ChannelAccess.ChannelHandle handle = ((SoundEngineAccessor) ((SoundManagerAccessor) Minecraft.getInstance()
                .getSoundManager()).acoustic_architect$getSoundEngine()).acoustic_architect$getInstanceToChannel()
                .get(inst);
        if (handle == null) {
            return;
        }
        requested = true;
        lastRequestNanos = nowNanos;
        pending = true;
        handle.execute(this);
    }

    /** Takes one measurement; sound thread (reached through {@code ChannelHandle#execute}). */
    @Override
    public void accept(Channel channel) {
        try {
            measure(channel);
        } catch (RuntimeException | LinkageError e) {
            fail("OpenAL source query failed: " + e);
        } finally {
            pending = false;
        }
    }

    private void measure(Channel channel) {
        PcmAudioStream stream = inst.pcmStream();
        if (stream == null) {
            return;
        }
        int source = ((ChannelAccessor) channel).acoustic_architect$getSource();
        AL10.alGetError();
        int state = AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE);
        int queued = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED);
        long latencyNanos = 0L;
        long offset = -1L;
        if (latencyQueryAvailable()) {
            offset = offsetWithLatency(source);
            latencyNanos = offsetAndLatency[1];
        }
        if (offset < 0L) {
            latencyNanos = 0L;
            offset = AL10.alGetSourcei(source, AL11.AL_SAMPLE_OFFSET);
        }
        long now = System.nanoTime();
        int error = AL10.alGetError();
        if (error != AL10.AL_NO_ERROR) {
            fail("OpenAL error 0x" + Integer.toHexString(error) + " reading the source position");
            return;
        }
        // The stream is read on this thread only, so its counters match the queue the source just reported.
        float rate = stream.getFormat().getSampleRate();
        long heard = HeardClock.heardFrames(stream.bytesStreamed(), stream.recentBytes(queued),
                stream.getFormat().getFrameSize(), offset, state == AL10.AL_STOPPED,
                HeardClock.latencyFrames(latencyNanos, rate));
        if (heard == HeardClock.UNKNOWN) {
            // keep the last good measurement; a queue we cannot account for now and then is not fatal
            if (++misses >= MAX_MISSES) {
                fail("the source's queue does not match the preview stream");
            }
            return;
        }
        misses = 0;
        clock.publish(heard, now, state == AL10.AL_PLAYING, rate);
    }

    /**
     * The source's sample offset from the latency query, which also fills {@link #offsetAndLatency}; {@code -1} (and
     * the query is not tried again) when this OpenAL cannot do it.
     */
    private long offsetWithLatency(int source) {
        try {
            SOFTSourceLatency.alGetSourcei64vSOFT(source, SOFTSourceLatency.AL_SAMPLE_OFFSET_LATENCY_SOFT,
                    offsetAndLatency);
            if (AL10.alGetError() == AL10.AL_NO_ERROR) {
                return offsetAndLatency[0] >> 32;
            }
        } catch (RuntimeException | LinkageError e) {
            // fall through: use the plain offset from now on
        }
        latencyQuery = UNAVAILABLE;
        return -1L;
    }

    private static boolean latencyQueryAvailable() {
        int known = latencyQuery;
        if (known == UNKNOWN) {
            known = AL10.alIsExtensionPresent("AL_SOFT_source_latency") ? AVAILABLE : UNAVAILABLE;
            latencyQuery = known;
        }
        return known == AVAILABLE;
    }

    /** Gives up on this sound: readers fall back to the decoded-bytes estimate. */
    private void fail(String reason) {
        broken = true;
        if (!warned) {
            warned = true;
            AcousticArchitect.LOG.warn("Studio playhead falls back to its estimate: {}", reason);
        }
    }
}
