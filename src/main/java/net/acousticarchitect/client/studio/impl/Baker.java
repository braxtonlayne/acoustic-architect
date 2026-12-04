package net.acousticarchitect.client.studio.impl;

import net.acousticarchitect.audio.AudioFormatException;
import net.acousticarchitect.audio.EdgeFades;
import net.acousticarchitect.audio.OggPageSlicer;
import net.acousticarchitect.audio.PcmClip;
import net.acousticarchitect.audio.WavWriter;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.ClipRange;

/**
 * Bake Trim: turns the selection into a smaller standalone file plus the range that must be stored in the cue to play
 * the same audio. Ogg is sliced at page level (no re-encode), so the slice starts a little before the selection and
 * the residual range carries the exact offsets, the normalize gain and the 5 ms edge fades; WAV is cut exactly with
 * gain and fades written into the samples. Pure and thread-safe; meant for a worker thread.
 */
final class Baker {
    static final int EDGE_FADE_MS = Handles.TRIM_FADE_MS;

    /** The new file and the range to store with it. */
    record Result(byte[] file, AudioFormat format, ClipRange residual) {
    }

    private Baker() {
    }

    /**
     * @param ogg    the whole source Ogg Vorbis file
     * @param start  first selected frame
     * @param end    one past the last selected frame
     * @param loop   loop point, {@code start <= loop < end}
     * @param gainDb normalize gain, kept in the residual range
     */
    static Result bakeOgg(byte[] ogg, long start, long end, long loop, float gainDb) throws AudioFormatException {
        OggPageSlicer.Slice slice = OggPageSlicer.slice(ogg, start, end);
        long off = slice.frameOffset();
        ClipRange residual = new ClipRange(start - off, end - off, loop - off, gainDb, EDGE_FADE_MS);
        return new Result(slice.ogg(), AudioFormat.OGG, residual);
    }

    /** WAV: exact PCM slice with the gain and 5 ms fades applied to the samples; the residual keeps only the loop point. */
    static Result bakeWav(PcmClip source, long start, long end, long loop, float gainDb) {
        int ch = source.channels();
        int frames = Math.toIntExact(end - start);
        float[] out = new float[frames * ch];
        System.arraycopy(source.interleaved(), (int) start * ch, out, 0, out.length);
        if (gainDb != 0f) {
            float g = Handles.linear(gainDb);
            for (int i = 0; i < out.length; i++) {
                out[i] *= g;
            }
        }
        int fade = EdgeFades.msToFrames(EDGE_FADE_MS, source.sampleRate());
        EdgeFades.apply(out, frames, ch, fade, fade);
        byte[] wav = WavWriter.write16(new PcmClip(out, ch, source.sampleRate()));
        return new Result(wav, AudioFormat.WAV, new ClipRange(0L, -1L, loop - start, 0f, 0));
    }
}
