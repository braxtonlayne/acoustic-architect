package net.acousticarchitect.core.spatial;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;

/** Bounded 6-neighbour flood fill that turns an enclosed space into a {@link ZoneShape.FloodRoom}. */
public final class FloodRoomSolver {
    private static final int[] DX = {1, -1, 0, 0, 0, 0};
    private static final int[] DY = {0, 0, 1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 0, 0, 1, -1};

    private FloodRoomSolver() {
    }

    /**
     * Fills outward from the origin through passable blocks. Runs on edit only (never per tick).
     *
     * @param maxBlocks cap on filled blocks, additionally limited to {@link ZoneShape.FloodRoom#MAX_BLOCKS}
     */
    public static FloodResult solve(int ox, int oy, int oz, int maxBlocks, BlockProbe probe) {
        if (!probe.inWorld(oy) || !probe.isPassable(ox, oy, oz)) {
            return FloodResult.Blocked.INSTANCE;
        }
        int cap = Math.min(maxBlocks, ZoneShape.FloodRoom.MAX_BLOCKS);
        if (cap < 1) {
            return new FloodResult.Leaked(0);
        }
        LongOpenHashSet visited = new LongOpenHashSet(Math.min(cap, 1024) * 2);
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        long start = BlockPos.asLong(ox, oy, oz);
        visited.add(start);
        queue.enqueue(start);
        int minX = ox;
        int minY = oy;
        int minZ = oz;
        int maxX = ox;
        int maxY = oy;
        int maxZ = oz;
        while (!queue.isEmpty()) {
            long cur = queue.dequeueLong();
            int cx = BlockPos.getX(cur);
            int cy = BlockPos.getY(cur);
            int cz = BlockPos.getZ(cur);
            for (int d = 0; d < 6; d++) {
                int nx = cx + DX[d];
                int ny = cy + DY[d];
                int nz = cz + DZ[d];
                if (!probe.inWorld(ny)) {
                    continue;
                }
                long key = BlockPos.asLong(nx, ny, nz);
                if (visited.contains(key) || !probe.isPassable(nx, ny, nz)) {
                    continue;
                }
                if (visited.size() >= cap) {
                    return new FloodResult.Leaked(visited.size());
                }
                visited.add(key);
                queue.enqueue(key);
                minX = Math.min(minX, nx);
                minY = Math.min(minY, ny);
                minZ = Math.min(minZ, nz);
                maxX = Math.max(maxX, nx);
                maxY = Math.max(maxY, ny);
                maxZ = Math.max(maxZ, nz);
            }
        }
        long sizeX = (long) maxX - minX + 1;
        long sizeY = (long) maxY - minY + 1;
        long sizeZ = (long) maxZ - minZ + 1;
        long volume = sizeX * sizeY * sizeZ;
        if (volume > ZoneShape.FloodRoom.MAX_BOUNDS_VOLUME) {
            return new FloodResult.Leaked(visited.size());
        }
        long[] bits = new long[(int) ((volume + 63L) >>> 6)];
        LongIterator it = visited.iterator();
        while (it.hasNext()) {
            long p = it.nextLong();
            int rx = BlockPos.getX(p) - minX;
            int ry = BlockPos.getY(p) - minY;
            int rz = BlockPos.getZ(p) - minZ;
            int index = (int) ((ry * sizeZ + rz) * sizeX + rx);
            bits[index >>> 6] |= 1L << (index & 63);
        }
        return new FloodResult.Ok(new ZoneShape.FloodRoom(new BlockPos(ox, oy, oz), minX, minY, minZ, (int) sizeX,
                (int) sizeY, (int) sizeZ, bits, visited.size()));
    }
}
