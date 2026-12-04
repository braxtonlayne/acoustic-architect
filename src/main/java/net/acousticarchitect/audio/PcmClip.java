package net.acousticarchitect.audio;

/**
 * Fully decoded audio: interleaved floats. The array is shared, not copied; treat it as immutable.
 *
 * @param interleaved frame-interleaved samples, length a multiple of {@code channels}
 * @param channels    1 or 2
 * @param sampleRate  Hz
 */
public record PcmClip(float[] interleaved, int channels, int sampleRate) {

    public PcmClip {
        if (interleaved == null) {
            throw new IllegalArgumentException("interleaved is null");
        }
        if (channels < 1 || channels > 2) {
            throw new IllegalArgumentException("channels must be 1 or 2: " + channels);
        }
        if (sampleRate <= 0) {
            throw new IllegalArgumentException("sampleRate must be > 0: " + sampleRate);
        }
        if (interleaved.length % channels != 0) {
            throw new IllegalArgumentException("sample count " + interleaved.length + " is not a multiple of " + channels);
        }
    }

    public int frames() {
        return interleaved.length / channels;
    }

    public double durationSeconds() {
        return (double) frames() / sampleRate;
    }
}
