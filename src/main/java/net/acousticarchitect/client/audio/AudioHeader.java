package net.acousticarchitect.client.audio;

/**
 * What the header of an audio file says: enough to decide whether a clip is short enough to play as a static sound.
 *
 * @param channels   1 or 2 (0 when unknown, treated as 2 for sizing)
 * @param sampleRate Hz, {@code > 0}
 * @param frames     total frames of the file, {@code > 0}
 */
public record AudioHeader(int channels, int sampleRate, long frames) {
    public AudioHeader {
        if (sampleRate <= 0 || frames <= 0) {
            throw new IllegalArgumentException("bad header: " + sampleRate + " Hz, " + frames + " frames");
        }
    }
}
