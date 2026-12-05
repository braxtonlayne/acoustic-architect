package net.acousticarchitect.disc;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/**
 * The jukeboxes of one level that are playing a custom disc, by position and by chunk. This is the only state of
 * the disc feature on the server: the jukebox itself is vanilla (it ticks and saves its own disc), so a late
 * joiner is answered from here and nothing of ours ticks. Server thread only.
 */
public final class JukeboxTable {
    /** One jukebox playing a disc since game time {@code startTick}. */
    public static final class Playing {
        private final long pos;
        private final long startTick;
        private final DiscData disc;

        Playing(long pos, long startTick, DiscData disc) {
            this.pos = pos;
            this.startTick = startTick;
            this.disc = disc;
        }

        public long pos() {
            return pos;
        }

        public long startTick() {
            return startTick;
        }

        public DiscData disc() {
            return disc;
        }

        /** Ticks the disc has been playing at game time {@code now}; never negative. */
        public int elapsed(long now) {
            long e = now - startTick;
            return e <= 0L ? 0 : (int) Math.min(e, Integer.MAX_VALUE);
        }
    }

    private final Long2ObjectOpenHashMap<Playing> byPos = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<ObjectArrayList<Playing>> byChunk = new Long2ObjectOpenHashMap<>();

    /** The playing jukebox at {@code posLong}, or null; one primitive-map lookup, no allocation. */
    @Nullable
    public Playing get(long posLong) {
        return byPos.get(posLong);
    }

    /** The jukeboxes playing in a chunk ({@code ChunkPos#toLong}), or null if none; do not modify the list. */
    @Nullable
    public ObjectArrayList<Playing> inChunk(long chunkKey) {
        return byChunk.get(chunkKey);
    }

    public boolean isEmpty() {
        return byPos.isEmpty();
    }

    public int size() {
        return byPos.size();
    }

    /** Records a jukebox that started playing, replacing any earlier entry at the position. */
    public Playing put(long posLong, long startTick, DiscData disc) {
        remove(posLong);
        Playing playing = new Playing(posLong, startTick, disc);
        byPos.put(posLong, playing);
        byChunk.computeIfAbsent(chunkKeyOf(posLong), k -> new ObjectArrayList<>(2)).add(playing);
        return playing;
    }

    /** Forgets a jukebox; returns what it was playing, or null. */
    @Nullable
    public Playing remove(long posLong) {
        Playing playing = byPos.remove(posLong);
        if (playing != null) {
            long key = chunkKeyOf(posLong);
            ObjectArrayList<Playing> list = byChunk.get(key);
            if (list != null) {
                list.remove(playing);
                if (list.isEmpty()) {
                    byChunk.remove(key);
                }
            }
        }
        return playing;
    }

    /** Forgets every jukebox of a chunk that unloads (its disc restores itself when the chunk loads again). */
    public void removeChunk(long chunkKey) {
        ObjectArrayList<Playing> list = byChunk.remove(chunkKey);
        if (list != null) {
            for (int i = 0; i < list.size(); i++) {
                byPos.remove(list.get(i).pos());
            }
        }
    }

    public void clear() {
        byPos.clear();
        byChunk.clear();
    }

    /** {@link ChunkPos#toLong} of the chunk holding {@code BlockPos#asLong} {@code posLong}. */
    public static long chunkKeyOf(long posLong) {
        return ChunkPos.asLong(BlockPos.getX(posLong) >> 4, BlockPos.getZ(posLong) >> 4);
    }
}
