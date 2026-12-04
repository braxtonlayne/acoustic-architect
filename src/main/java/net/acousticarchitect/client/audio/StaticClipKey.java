package net.acousticarchitect.client.audio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;

/**
 * Identity of one prepared static clip: the audio source, the clipped range with its processing, the downmix and the
 * baked gain. Per-play pitch and volume jitter are NOT part of it: they are applied by the sound instance.
 *
 * @param source     stable identity of the file (see {@link AudioResolver.Located#identity()})
 * @param startSample first frame
 * @param endSample   end frame, {@code -1} for end of file
 * @param normalizeGainDb the clip's baked gain in dB
 * @param edgeFadeMs  edge fade length
 * @param mono        downmixed for 3D playback
 * @param gain        linear PCM gain (already quantized)
 */
public record StaticClipKey(String source, long startSample, long endSample, float normalizeGainDb, int edgeFadeMs,
                            boolean mono, float gain) {
    /** Namespace of the synthetic sound locations. */
    public static final String NAMESPACE = "acoustic_architect";
    /** Path prefix of the synthetic sound locations (before Minecraft adds {@code sounds/} and {@code .ogg}). */
    public static final String PATH_PREFIX = "pcm/";

    public StaticClipKey {
        Objects.requireNonNull(source, "source");
    }

    /** The resource path part of the synthetic location: {@code pcm/<32 hex>}; stable for equal keys. */
    public String path() {
        String canonical = source + '|' + startSample + '|' + endSample + '|' + Float.floatToIntBits(normalizeGainDb)
                + '|' + edgeFadeMs + '|' + mono + '|' + Float.floatToIntBits(gain);
        byte[] hash;
        try {
            hash = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        StringBuilder sb = new StringBuilder(PATH_PREFIX.length() + 32).append(PATH_PREFIX);
        for (int i = 0; i < 16; i++) {
            sb.append(Character.forDigit((hash[i] >> 4) & 15, 16)).append(Character.forDigit(hash[i] & 15, 16));
        }
        return sb.toString();
    }
}
