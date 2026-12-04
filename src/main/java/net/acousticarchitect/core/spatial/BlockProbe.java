package net.acousticarchitect.core.spatial;

/** World access for {@link FloodRoomSolver}; implemented by the server over a Level, and by fakes in tests. */
public interface BlockProbe {
    /**
     * True if sound can travel through this block: air, blocks without a full collision shape and open doors are
     * passable; walls, closed doors, trapdoors and gates are not. Unloaded blocks should count as not passable.
     */
    boolean isPassable(int x, int y, int z);

    /** True if {@code y} is inside the world's build height. */
    boolean inWorld(int y);
}
