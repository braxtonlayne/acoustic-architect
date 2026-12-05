package net.acousticarchitect.disc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class DiscDataTest {
    private static final String SHA = "ab".repeat(32);

    private static AudioSourceRef.Custom track(String name, long frames, int rate) {
        return new AudioSourceRef.Custom(SHA, name, AudioFormat.OGG, rate, 2, frames);
    }

    /** What the stack's NBT looks like once the data is written to it. */
    private static CompoundTag stackTag(DiscData data) {
        CompoundTag root = new CompoundTag();
        root.put(DiscData.TAG, data.save());
        return root;
    }

    @Test
    void roundTripsThroughNbt() {
        DiscData data = DiscData.of(track("Night Drive", 44_100L * 205, 44_100), "Braxton");
        DiscData back = DiscData.load(data.save());
        assertEquals(data, back);
        assertEquals(205 * 20, back.lengthTicks());
        assertEquals("Braxton", back.burnerName());
        assertEquals("Night Drive", back.trackName());
    }

    @Test
    void lengthIsRoundedUpAndClamped() {
        assertEquals(1, DiscData.lengthTicksFor(1, 48_000));
        assertEquals(20, DiscData.lengthTicksFor(48_000, 48_000));
        assertEquals(21, DiscData.lengthTicksFor(48_001, 48_000));
        assertEquals(0, DiscData.lengthTicksFor(0, 48_000));
        assertEquals(0, DiscData.lengthTicksFor(100, 0));
        assertEquals(DiscData.MAX_LENGTH_TICKS, DiscData.lengthTicksFor(Long.MAX_VALUE / 100, 8_000));
    }

    @Test
    void sanitizedClampsEveryValue() {
        DiscData wild = new DiscData(track("x".repeat(200), 10, 44_100), Integer.MAX_VALUE, "a".repeat(40));
        DiscData clean = wild.sanitized();
        assertEquals(DiscData.MAX_LENGTH_TICKS, clean.lengthTicks());
        assertEquals(DiscData.MAX_BURNER, clean.burnerName().length());
        assertEquals(AudioSourceRef.MAX_NAME, clean.trackName().length());
        assertEquals(0, new DiscData(track("n", 10, 44_100), -5, "").sanitized().lengthTicks());
    }

    @Test
    void damagedTagsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> DiscData.load(new CompoundTag()));
        CompoundTag vanilla = new CompoundTag();
        vanilla.put("source", new AudioSourceRef.Vanilla(ResourceLocation.parse("minecraft:block.note_block.harp")).save());
        assertThrows(IllegalArgumentException.class, () -> DiscData.load(vanilla));
        CompoundTag badHash = DiscData.of(track("t", 100, 44_100), "p").save();
        badHash.getCompound("source").putString("sha256", "nothex");
        assertThrows(IllegalArgumentException.class, () -> DiscData.load(badHash));
    }

    @Test
    void lengthFormat() {
        assertEquals("0:00", DiscData.formatLength(0));
        assertEquals("0:09", DiscData.formatLength(9 * 20));
        assertEquals("3:25", DiscData.formatLength(205 * 20));
        assertEquals("10:00", DiscData.formatLength(600 * 20));
        assertEquals("1:01:01", DiscData.formatLength(3661 * 20));
        assertEquals("0:00", DiscData.formatLength(-40));
    }

    @Test
    void tooltipHasTrackLengthAndBurner() {
        DiscData data = DiscData.of(track("Night Drive", 44_100L * 205, 44_100), "Braxton");
        List<DiscData.Line> lines = data.tooltip();
        assertEquals(3, lines.size());
        assertEquals("item.acoustic_architect.custom_disc.track", lines.get(0).key());
        assertEquals(List.of("Night Drive"), lines.get(0).args());
        assertEquals("item.acoustic_architect.custom_disc.length", lines.get(1).key());
        assertEquals(List.of("3:25"), lines.get(1).args());
        assertEquals("item.acoustic_architect.custom_disc.burned_by", lines.get(2).key());
        assertEquals(List.of("Braxton"), lines.get(2).args());
        assertEquals(2, new DiscData(track("T", 100, 44_100), 5, "").tooltip().size());
    }

    @Test
    void comparatorLevelIsOneToFifteenAndFollowsTheTrack() {
        for (int i = 0; i < 64; i++) {
            String sha = String.format("%08x", i * 7919 + 13) + "0".repeat(56);
            int level = DiscData.comparatorFor(sha);
            assertTrue(level >= 1 && level <= 15, "level " + level);
        }
        DiscData a = DiscData.of(track("A", 1000, 44_100), "p");
        assertEquals(DiscData.comparatorFor(SHA), a.comparatorLevel());
        assertEquals(a.comparatorLevel(), DiscData.comparatorOf(stackTag(a)));
        assertEquals(0, DiscData.comparatorOf(null));
        assertEquals(0, DiscData.comparatorOf(new CompoundTag()));
    }

    @Test
    void lengthAndComparatorCanBeReadFromTheStackTagWithoutBuildingTheData() {
        DiscData data = DiscData.of(track("T", 44_100L * 30, 44_100), "p");
        CompoundTag tag = stackTag(data);
        assertEquals(600, DiscData.lengthTicksOf(tag));
        assertEquals(0, DiscData.lengthTicksOf(null));
        assertEquals(0, DiscData.lengthTicksOf(new CompoundTag()));
    }

    @Test
    void jukeboxPerTickReadsAllocateNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        CompoundTag tag = stackTag(DiscData.of(track("T", 44_100L * 30, 44_100), "p"));
        long sink = 0;
        for (int i = 0; i < 50_000; i++) {
            sink += DiscData.lengthTicksOf(tag) + DiscData.comparatorOf(tag);
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 100_000; i++) {
            sink += DiscData.lengthTicksOf(tag) + DiscData.comparatorOf(tag);
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        assertTrue(sink > 0);
        assertTrue(allocated < 4096, "allocated " + allocated + " bytes over 100000 reads");
    }
}
