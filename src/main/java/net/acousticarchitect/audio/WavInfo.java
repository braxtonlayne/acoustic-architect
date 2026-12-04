package net.acousticarchitect.audio;

/**
 * Header facts of a RIFF/WAVE file.
 *
 * @param channels      1 or 2
 * @param sampleRate    Hz
 * @param bitsPerSample 8, 16, 24 (integer PCM) or 32 (IEEE float)
 * @param floatFormat   true for IEEE float samples
 * @param frames        sample frames in the data chunk
 * @param dataOffset    byte offset of the first sample in the file
 */
public record WavInfo(int channels, int sampleRate, int bitsPerSample, boolean floatFormat, long frames, int dataOffset) {
    public double durationSeconds() {
        return (double) frames / sampleRate;
    }
}
