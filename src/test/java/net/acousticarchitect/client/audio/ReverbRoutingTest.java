package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.lang.management.ManagementFactory;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.core.zone.ZoneAcoustics;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** Which reverb a sound gets, and that choosing it every few ticks allocates nothing. */
class ReverbRoutingTest {
    private static final ZoneShape BOX = new ZoneShape.Box(new BlockPos(0, 0, 0), new BlockPos(9, 4, 9));

    @Test
    void keysPackPresetAndSend() {
        int key = ReverbRouting.key(ReverbPreset.CAVE, 0.65f);
        assertEquals(ReverbPreset.CAVE, ReverbRouting.preset(key));
        assertEquals(0.65f, ReverbRouting.send(key), 0.0011f);
        assertEquals(1f, ReverbRouting.send(ReverbRouting.key(ReverbPreset.HALL, 5f)));
        assertEquals(ReverbRouting.DRY, ReverbRouting.key(ReverbPreset.NONE, 1f));
        assertEquals(ReverbRouting.DRY, ReverbRouting.key(ReverbPreset.AUTO, 1f), "AUTO must be resolved first");
        assertEquals(ReverbRouting.DRY, ReverbRouting.key(ReverbPreset.HALL, 0f));
        assertEquals(ReverbRouting.DRY, ReverbRouting.key(ReverbPreset.HALL, 0.0001f));
        assertEquals(ReverbRouting.DRY, ReverbRouting.key(ReverbPreset.HALL, Float.NaN));
        assertEquals(ReverbPreset.NONE, ReverbRouting.preset(ReverbRouting.DRY));
        for (ReverbPreset p : ReverbPreset.values()) {
            if (p.isConcrete()) {
                assertNotEquals(ReverbRouting.DRY, ReverbRouting.key(p, 0.001f));
                assertEquals(p, ReverbRouting.preset(ReverbRouting.key(p, 0.5f)));
            }
        }
    }

    @Test
    void aZoneResolvesAuto() {
        AcousticZone auto = zone(new ZoneAcoustics(ReverbPreset.AUTO, 0.5f), 50);
        assertEquals(ReverbPreset.STONE_ROOM, ReverbRouting.preset(ReverbRouting.ofZone(auto)), "500 blocks");
        assertEquals(ReverbRouting.DRY, ReverbRouting.ofZone(zone(ZoneAcoustics.NONE, 50)));
    }

    @Test
    void theFirstReverbZoneInPriorityOrderWins() {
        AcousticZone dry = zone(ZoneAcoustics.NONE, 90);
        AcousticZone cave = zone(new ZoneAcoustics(ReverbPreset.CAVE, 0.3f), 60);
        AcousticZone hall = zone(new ZoneAcoustics(ReverbPreset.HALL, 0.8f), 20);
        ObjectArrayList<AcousticZone> zones = new ObjectArrayList<>();
        assertEquals(ReverbRouting.DRY, ReverbRouting.best(zones));
        zones.add(dry);
        assertEquals(ReverbRouting.DRY, ReverbRouting.best(zones));
        zones.add(cave);
        zones.add(hall);
        zones.sort(AcousticZone.PRIORITY_ORDER);
        assertEquals(ReverbPreset.CAVE, ReverbRouting.preset(ReverbRouting.best(zones)), "a dry zone does not hide it");
    }

    @Test
    void ownZoneThenEmitterThenListener() {
        int own = ReverbRouting.key(ReverbPreset.HALL, 0.5f);
        int emitter = ReverbRouting.key(ReverbPreset.CAVE, 0.5f);
        int listener = ReverbRouting.key(ReverbPreset.UNDERWATER, 0.5f);
        assertEquals(own, ReverbRouting.choose(own, emitter, listener));
        assertEquals(emitter, ReverbRouting.choose(ReverbRouting.DRY, emitter, listener));
        assertEquals(listener, ReverbRouting.choose(ReverbRouting.DRY, ReverbRouting.DRY, listener));
        assertEquals(ReverbRouting.DRY, ReverbRouting.choose(ReverbRouting.DRY, ReverbRouting.DRY, ReverbRouting.DRY));
    }

    @Test
    void routingAllocatesNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported());
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        ObjectArrayList<AcousticZone> zones = new ObjectArrayList<>();
        zones.add(zone(ZoneAcoustics.NONE, 90));
        zones.add(zone(new ZoneAcoustics(ReverbPreset.AUTO, 0.4f), 70));
        zones.add(zone(new ZoneAcoustics(ReverbPreset.HALL, 0.9f), 10));
        int sink = 0;
        for (int i = 0; i < 20_000; i++) {
            sink += step(zones, i);
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 100_000; i++) {
            sink += step(zones, i);
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        System.out.println("AUDIO-PERF reverb routing: 100000 choices allocated " + allocated + " bytes (" + sink + ")");
        assertTrue(allocated < 1024, "allocated " + allocated + " bytes");
    }

    private static int step(ObjectArrayList<AcousticZone> zones, int i) {
        int own = (i & 1) == 0 ? ReverbRouting.ofZone(zones.get(2)) : ReverbRouting.DRY;
        return ReverbRouting.choose(own, ReverbRouting.best(zones), ReverbRouting.DRY);
    }

    private static AcousticZone zone(ZoneAcoustics acoustics, int priority) {
        return AcousticZone.create(Fixtures.OWNER, "Steve", BOX).withPriority(priority).withAcoustics(acoustics);
    }
}
