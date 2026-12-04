package net.acousticarchitect.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ClientZoneCacheTest {
    private static final UUID OWNER = new UUID(1L, 2L);
    private final ClientZoneCache cache = ClientZoneCache.get();

    @BeforeEach
    @AfterEach
    void reset() {
        cache.clear();
    }

    private static AcousticZone box(int x0, int y0, int z0, int x1, int y1, int z1) {
        return AcousticZone.create(OWNER, "tester", new ZoneShape.Box(new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1)));
    }

    private static AcousticBinding mutedDoor(int x, int y, int z) {
        return AcousticBinding.create(OWNER, "tester", new BindingTarget.Block(BlockPos.asLong(x, y, z)),
                BindingTrigger.BLOCK_OPEN.bit()).withMuteVanillaSound(true);
    }

    @Test
    void mutedBlockBindingCancelsNearbySoundsOnly() {
        long chunk = ChunkPos.asLong(0, 0);
        cache.acceptChunk(chunk, List.of(), List.of(mutedDoor(5, 64, 5)));
        int blocks = SoundSource.BLOCKS.ordinal();
        assertTrue(cache.shouldMuteVanilla(5.5, 64.5, 5.5, blocks), "at the door");
        assertTrue(cache.shouldMuteVanilla(5.5, 65.5, 5.5, blocks), "upper half of the door");
        assertFalse(cache.shouldMuteVanilla(9.5, 64.5, 5.5, blocks), "four blocks away");
        cache.unloadChunk(chunk);
        assertFalse(cache.shouldMuteVanilla(5.5, 64.5, 5.5, blocks), "chunk unloaded");
    }

    @Test
    void removingTheBindingUnmutes() {
        AcousticBinding door = mutedDoor(5, 64, 5);
        cache.acceptChunk(ChunkPos.asLong(0, 0), List.of(), List.of(door));
        cache.removeBinding(door.id());
        assertFalse(cache.shouldMuteVanilla(5.5, 64.5, 5.5, SoundSource.BLOCKS.ordinal()));
    }

    @Test
    void silenceZoneMutesOnlyItsCategories() {
        int mask = 1 << SoundSource.WEATHER.ordinal();
        AcousticZone zone = box(0, 60, 0, 10, 70, 10).withSilence(true, mask);
        cache.putZone(zone);
        assertTrue(cache.shouldMuteVanilla(5, 65, 5, SoundSource.WEATHER.ordinal()));
        assertFalse(cache.shouldMuteVanilla(5, 65, 5, SoundSource.BLOCKS.ordinal()));
        assertFalse(cache.shouldMuteVanilla(50, 65, 5, SoundSource.WEATHER.ordinal()), "outside");
    }

    @Test
    void muteVanillaZoneMutesEverythingButMusicAndMaster() {
        cache.putZone(box(0, 60, 0, 10, 70, 10).withMuteVanillaSound(true));
        for (SoundSource source : SoundSource.values()) {
            boolean expected = source != SoundSource.MUSIC && source != SoundSource.MASTER;
            assertEquals(expected, cache.shouldMuteVanilla(5, 65, 5, source.ordinal()), source.name());
        }
    }

    @Test
    void zoneSpanningChunksStaysWhileAnyOfItsChunksIsLoaded() {
        AcousticZone wide = box(0, 60, 0, 40, 70, 10).withMuteVanillaSound(true);
        long c0 = ChunkPos.asLong(0, 0);
        long c2 = ChunkPos.asLong(2, 0);
        cache.acceptChunk(c0, List.of(wide), List.of());
        cache.acceptChunk(c2, List.of(wide), List.of());
        cache.unloadChunk(c0);
        assertNotNull(cache.zone(wide.id()), "still received for chunk 2");
        assertTrue(cache.shouldMuteVanilla(35, 65, 5, SoundSource.BLOCKS.ordinal()));
        cache.unloadChunk(c2);
        assertNull(cache.zone(wide.id()));
        assertFalse(cache.shouldMuteVanilla(35, 65, 5, SoundSource.BLOCKS.ordinal()));
    }

    @Test
    void editingAZoneOffMuteStopsMuting() {
        AcousticZone zone = box(0, 60, 0, 10, 70, 10).withMuteVanillaSound(true);
        cache.putZone(zone);
        cache.putZone(zone.withMuteVanillaSound(false));
        assertFalse(cache.shouldMuteVanilla(5, 65, 5, SoundSource.BLOCKS.ordinal()));
        cache.removeZone(zone.id());
        assertNull(cache.zone(zone.id()));
    }

    @Test
    void revisionAdvancesOnEveryChange() {
        long r0 = cache.revision();
        cache.putZone(box(0, 60, 0, 4, 64, 4));
        assertTrue(cache.revision() > r0);
    }

    @Test
    void muteCheckIsAllocationFree() {
        cache.acceptChunk(ChunkPos.asLong(0, 0), List.of(), List.of(mutedDoor(5, 64, 5)));
        cache.putZone(box(0, 60, 0, 10, 70, 10).withSilence(true, 1 << SoundSource.WEATHER.ordinal()));
        int blocks = SoundSource.BLOCKS.ordinal();
        int hits = 0;
        for (int i = 0; i < 20_000; i++) {
            hits += cache.shouldMuteVanilla(5.5 + (i & 7), 64.5, 5.5, blocks) ? 1 : 0;
        }
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 100_000; i++) {
            hits += cache.shouldMuteVanilla(5.5 + (i & 7), 64.5, 5.5, blocks) ? 1 : 0;
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        assertTrue(hits > 0);
        assertTrue(allocated < 2048, "allocated " + allocated + " bytes over 100k checks");
    }

    @Test
    void muteCancellationCounterCounts() {
        long before = ClientZoneCache.muteCancellations();
        ClientZoneCache.noteMuteCancelled();
        ClientZoneCache.noteMuteCancelled();
        assertEquals(before + 2, ClientZoneCache.muteCancellations());
    }
}
