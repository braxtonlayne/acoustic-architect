package net.acousticarchitect.server.disc;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.disc.DiscData;
import net.acousticarchitect.disc.DiscPlayback;
import net.acousticarchitect.disc.JukeboxTable;
import net.acousticarchitect.item.CustomDiscItem;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.s2c.DiscPlay;
import net.acousticarchitect.network.s2c.DiscStop;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Custom discs in vanilla jukeboxes. The jukebox stays vanilla: it takes and ejects the disc, ticks its own timer,
 * pops the disc when broken and gives the comparator level. Our mixins only tell this class when a custom disc
 * starts or stops (and ask it for the disc's length and comparator level); this class keeps the table of playing
 * jukeboxes ({@link JukeboxTable}) and sends {@link DiscPlay}/{@link DiscStop} to the players who can hear them.
 * A jukebox whose chunk loads with a disc already playing is picked up on its first tick.
 */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID)
public final class JukeboxDiscs {
    private static final Map<ServerLevel, JukeboxTable> TABLES = new IdentityHashMap<>();

    private JukeboxDiscs() {
    }

    // ------------------------------------------------------------------------------------------ jukebox hooks

    /** The jukebox at {@code pos} started playing {@code stack}. */
    public static void onStart(ServerLevel level, BlockPos pos, ItemStack stack) {
        if (!(stack.getItem() instanceof CustomDiscItem)) {
            return;
        }
        DiscData disc = DiscData.read(stack);
        if (disc == null) {
            return; // a disc without a readable track is silent, like an unburned one
        }
        DiscHashes.get(level).add(disc.source().sha256());
        JukeboxTable.Playing playing = table(level).put(pos.asLong(), level.getGameTime(), disc);
        broadcast(level, pos, playing, 0);
    }

    /** The jukebox at {@code pos} stopped (ejected, broken or finished). */
    public static void onStop(ServerLevel level, BlockPos pos) {
        JukeboxTable table = TABLES.get(level);
        if (table == null) {
            return;
        }
        if (table.remove(pos.asLong()) != null) {
            DiscStop message = new DiscStop(pos.asLong());
            double range = DiscPlayback.RANGE + DiscPlayback.EXTRA_RANGE;
            for (ServerPlayer p : level.players()) {
                if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= range * range) {
                    AANetwork.sendTo(p, message);
                }
            }
        }
    }

    /**
     * Each tick of a jukebox that holds a custom disc and is playing it: if the table does not know it (the world
     * was just loaded, or its chunk was unloaded and loaded again), start it from where the jukebox's own timer is.
     * One identity-map and one primitive-map lookup, no allocation, for a jukebox that is already known.
     *
     * @param elapsedTicks how long the vanilla jukebox says the disc has been playing
     */
    public static void onTick(ServerLevel level, BlockPos pos, ItemStack stack, long elapsedTicks) {
        JukeboxTable table = TABLES.get(level);
        if (table != null && table.get(pos.asLong()) != null) {
            return;
        }
        DiscData disc = DiscData.read(stack);
        if (disc == null) {
            return;
        }
        DiscHashes.get(level).add(disc.source().sha256());
        JukeboxTable.Playing playing = table(level).put(pos.asLong(), level.getGameTime() - Math.max(0L, elapsedTicks), disc);
        int offset = playing.elapsed(level.getGameTime());
        if (offset < disc.lengthTicks()) {
            broadcast(level, pos, playing, offset);
        }
    }

    /** True if a custom disc's jukebox is known to be playing at {@code pos} (for tests and the e2e step). */
    public static boolean isPlaying(ServerLevel level, BlockPos pos) {
        JukeboxTable table = TABLES.get(level);
        return table != null && table.get(pos.asLong()) != null;
    }

    private static JukeboxTable table(ServerLevel level) {
        return TABLES.computeIfAbsent(level, l -> new JukeboxTable());
    }

    private static void broadcast(ServerLevel level, BlockPos pos, JukeboxTable.Playing playing, int offsetTicks) {
        DiscPlay message = new DiscPlay(playing.pos(), playing.disc().source(), playing.disc().lengthTicks(), offsetTicks);
        double range = DiscPlayback.RANGE + DiscPlayback.EXTRA_RANGE;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= range * range) {
                AANetwork.sendTo(p, message);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ events

    /** A player started tracking a chunk: a disc already playing in it starts for them at the right offset. */
    @SubscribeEvent
    public static void onChunkWatch(ChunkWatchEvent.Watch event) {
        JukeboxTable table = TABLES.get(event.getLevel());
        if (table == null) {
            return;
        }
        ObjectArrayList<JukeboxTable.Playing> here = table.inChunk(event.getPos().toLong());
        if (here == null) {
            return;
        }
        long now = event.getLevel().getGameTime();
        ServerPlayer player = event.getPlayer();
        for (int i = 0; i < here.size(); i++) {
            JukeboxTable.Playing playing = here.get(i);
            int offset = playing.elapsed(now);
            if (offset < playing.disc().lengthTicks()) {
                AANetwork.sendTo(player, new DiscPlay(playing.pos(), playing.disc().source(),
                        playing.disc().lengthTicks(), offset));
            }
        }
    }

    /** A chunk unloads: its jukeboxes restore themselves on their first tick when it loads again. */
    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        LevelAccessor level = event.getLevel();
        if (level instanceof ServerLevel serverLevel) {
            JukeboxTable table = TABLES.get(serverLevel);
            if (table != null) {
                table.removeChunk(event.getChunk().getPos().toLong());
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            TABLES.remove(level);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        TABLES.clear();
    }

    /** The table of a level, or null if no jukebox there plays a custom disc. */
    @Nullable
    static JukeboxTable tableOrNull(ServerLevel level) {
        return TABLES.get(level);
    }
}
