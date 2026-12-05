package net.acousticarchitect.disc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class JukeboxTableTest {
    private static DiscData disc() {
        return DiscData.of(new AudioSourceRef.Custom("cd".repeat(32), "T", AudioFormat.WAV, 44_100, 1, 44_100L * 60), "p");
    }

    private static long pos(int x, int y, int z) {
        return new BlockPos(x, y, z).asLong();
    }

    @Test
    void putGetRemove() {
        JukeboxTable table = new JukeboxTable();
        assertTrue(table.isEmpty());
        long p = pos(5, 64, -20);
        JukeboxTable.Playing playing = table.put(p, 1000L, disc());
        assertSame(playing, table.get(p));
        assertEquals(1, table.size());
        assertNull(table.get(pos(6, 64, -20)));
        assertSame(playing, table.remove(p));
        assertNull(table.get(p));
        assertNull(table.remove(p));
        assertTrue(table.isEmpty());
        assertNull(table.inChunk(JukeboxTable.chunkKeyOf(p)));
    }

    @Test
    void chunkIndexFollowsEntries() {
        JukeboxTable table = new JukeboxTable();
        long a = pos(1, 70, 1);
        long b = pos(15, 70, 15);
        long c = pos(16, 70, 0);
        table.put(a, 0L, disc());
        table.put(b, 0L, disc());
        table.put(c, 0L, disc());
        long chunk0 = ChunkPos.asLong(0, 0);
        assertEquals(chunk0, JukeboxTable.chunkKeyOf(a));
        assertEquals(2, table.inChunk(chunk0).size());
        assertEquals(1, table.inChunk(ChunkPos.asLong(1, 0)).size());
        table.remove(a);
        assertEquals(1, table.inChunk(chunk0).size());
        table.removeChunk(chunk0);
        assertNull(table.inChunk(chunk0));
        assertNull(table.get(b));
        assertNotNull(table.get(c));
    }

    @Test
    void replacingAPositionKeepsOneEntry() {
        JukeboxTable table = new JukeboxTable();
        long p = pos(0, 0, 0);
        table.put(p, 10L, disc());
        JukeboxTable.Playing second = table.put(p, 99L, disc());
        assertEquals(1, table.size());
        assertEquals(1, table.inChunk(JukeboxTable.chunkKeyOf(p)).size());
        assertSame(second, table.get(p));
    }

    @Test
    void elapsedNeverGoesNegative() {
        JukeboxTable.Playing playing = new JukeboxTable().put(pos(0, 0, 0), 500L, disc());
        assertEquals(0, playing.elapsed(400L));
        assertEquals(0, playing.elapsed(500L));
        assertEquals(250, playing.elapsed(750L));
    }

    @Test
    void lookupOfAJukeboxThatIsNotPlayingAllocatesNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        JukeboxTable table = new JukeboxTable();
        table.put(pos(100, 64, 100), 0L, disc());
        long probe = pos(3, 64, 3);
        int hits = 0;
        for (int i = 0; i < 50_000; i++) {
            hits += table.get(probe) == null ? 0 : 1;
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 200_000; i++) {
            hits += table.get(probe) == null ? 0 : 1;
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        assertEquals(0, hits);
        assertTrue(allocated < 4096, "allocated " + allocated + " bytes over 200000 lookups");
    }
}
