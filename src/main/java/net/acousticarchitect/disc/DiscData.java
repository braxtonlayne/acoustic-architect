package net.acousticarchitect.disc;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/**
 * What a burned custom disc carries: the stored track, its length and who burned it. Kept in the stack's NBT under
 * {@code "AcousticDisc"}. The track is addressed by hash, so the disc holds no audio; it plays wherever the server's
 * library still has the file.
 *
 * @param source      the track (name, format, rate, channels and length as the library recorded them)
 * @param lengthTicks how long the jukebox plays it: the track length in game ticks
 * @param burnerName  the player who burned it (may be empty)
 */
public record DiscData(AudioSourceRef.Custom source, int lengthTicks, String burnerName) {
    public static final String TAG = "AcousticDisc";
    /** Longest track a disc plays: three hours. */
    public static final int MAX_LENGTH_TICKS = 20 * 60 * 60 * 3;
    public static final int MAX_BURNER = 16;
    private static final String KEY_SOURCE = "source";
    private static final String KEY_LENGTH = "length";
    private static final String KEY_BURNER = "burner";

    /** One tooltip line: a translation key and its arguments. */
    public record Line(String key, List<String> args) {
        public Line {
            args = List.copyOf(args);
        }
    }

    /** A disc for a stored track; the length comes from the track's frame count and sample rate. */
    public static DiscData of(AudioSourceRef.Custom source, String burnerName) {
        return new DiscData(source, lengthTicksFor(source.totalSamples(), source.sampleRate()), burnerName).sanitized();
    }

    /** Track length in ticks, rounded up, between 1 and {@link #MAX_LENGTH_TICKS}; 0 if the track has no length. */
    public static int lengthTicksFor(long frames, int sampleRate) {
        if (frames <= 0L || sampleRate <= 0) {
            return 0;
        }
        long ticks = (frames * 20L + sampleRate - 1L) / sampleRate;
        return (int) CoreCodec.clamp(ticks, 1L, (long) MAX_LENGTH_TICKS);
    }

    /** Copy with every value clamped to its legal range. */
    public DiscData sanitized() {
        return new DiscData(source.sanitized(), CoreCodec.clamp(lengthTicks, 0, MAX_LENGTH_TICKS),
                CoreCodec.truncate(burnerName, MAX_BURNER));
    }

    public String trackName() {
        return source.displayName();
    }

    /** The redstone comparator level of this track: 1 to 15, fixed by the track so every disc of it reads the same. */
    public int comparatorLevel() {
        return comparatorFor(source.sha256());
    }

    /** 1 to 15 from the first eight hex digits of a hash; allocation-free. */
    public static int comparatorFor(String sha256) {
        long v = 0L;
        int n = Math.min(8, sha256.length());
        for (int i = 0; i < n; i++) {
            int d = Character.digit(sha256.charAt(i), 16);
            v = (v << 4) | (d < 0 ? 0 : d);
        }
        return 1 + (int) (v % 15L);
    }

    /** Tooltip: track name, length, and who burned it. */
    public List<Line> tooltip() {
        List<Line> lines = new ArrayList<>(3);
        lines.add(new Line("item.acoustic_architect.custom_disc.track", List.of(trackName())));
        lines.add(new Line("item.acoustic_architect.custom_disc.length", List.of(formatLength(lengthTicks))));
        if (!burnerName.isEmpty()) {
            lines.add(new Line("item.acoustic_architect.custom_disc.burned_by", List.of(burnerName)));
        }
        return lines;
    }

    /** {@code m:ss}, or {@code h:mm:ss} from one hour up. */
    public static String formatLength(int ticks) {
        long seconds = Math.max(0, ticks) / 20L;
        long h = seconds / 3600L;
        long m = (seconds / 60L) % 60L;
        long s = seconds % 60L;
        if (h > 0) {
            return h + ":" + (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s;
        }
        return (seconds / 60L) + ":" + (s < 10 ? "0" : "") + s;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put(KEY_SOURCE, source.save());
        tag.putInt(KEY_LENGTH, lengthTicks);
        tag.putString(KEY_BURNER, burnerName);
        return tag;
    }

    /** Loads and sanitizes; throws {@link IllegalArgumentException} if the tag is damaged or not a custom track. */
    public static DiscData load(CompoundTag tag) {
        if (!tag.contains(KEY_SOURCE, Tag.TAG_COMPOUND)) {
            throw new IllegalArgumentException("A disc needs a track");
        }
        AudioSourceRef source = AudioSourceRef.load(tag.getCompound(KEY_SOURCE));
        if (!(source instanceof AudioSourceRef.Custom custom)) {
            throw new IllegalArgumentException("A disc plays a custom track only");
        }
        return new DiscData(custom, tag.getInt(KEY_LENGTH), tag.getString(KEY_BURNER)).sanitized();
    }

    /** The disc's data, or null if the stack has none (or a damaged one). */
    @Nullable
    public static DiscData read(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(TAG, Tag.TAG_COMPOUND)) {
            return null;
        }
        try {
            return load(root.getCompound(TAG));
        } catch (RuntimeException e) {
            return null;
        }
    }

    public void writeTo(ItemStack stack) {
        stack.getOrCreateTag().put(TAG, save());
    }

    /**
     * The stored length of a disc whose stack NBT is {@code stackTag}, or 0 if it has none. Allocation-free for a
     * disc that has data: the jukebox asks every tick while it plays.
     */
    public static int lengthTicksOf(@Nullable CompoundTag stackTag) {
        if (stackTag == null || !stackTag.contains(TAG, Tag.TAG_COMPOUND)) {
            return 0;
        }
        return CoreCodec.clamp(stackTag.getCompound(TAG).getInt(KEY_LENGTH), 0, MAX_LENGTH_TICKS);
    }

    /** The comparator level (0 if the disc has no track) read without building a {@link DiscData}; allocation-free. */
    public static int comparatorOf(@Nullable CompoundTag stackTag) {
        if (stackTag == null || !stackTag.contains(TAG, Tag.TAG_COMPOUND)) {
            return 0;
        }
        CompoundTag disc = stackTag.getCompound(TAG);
        if (!disc.contains(KEY_SOURCE, Tag.TAG_COMPOUND)) {
            return 0;
        }
        String sha = disc.getCompound(KEY_SOURCE).getString("sha256");
        return sha.isEmpty() ? 0 : comparatorFor(sha);
    }
}
