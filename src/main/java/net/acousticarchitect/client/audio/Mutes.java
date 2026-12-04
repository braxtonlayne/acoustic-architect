package net.acousticarchitect.client.audio;

import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.List;
import java.util.UUID;

/**
 * The client's anti-grief blocklist: creators and zones/bindings the player never wants to hear. Parsed once from the
 * config lists into UUID sets (see {@link #load}); lookups never allocate.
 */
public final class Mutes {
    private final ObjectOpenHashSet<UUID> creators = new ObjectOpenHashSet<>();
    private final ObjectOpenHashSet<UUID> zones = new ObjectOpenHashSet<>();

    public boolean isMuted(CueSource src) {
        return (!creators.isEmpty() && creators.contains(src.ownerUuid())) || (!zones.isEmpty() && zones.contains(src.id()));
    }

    public boolean isCreatorMuted(UUID creator) {
        return creators.contains(creator);
    }

    public boolean isZoneMuted(UUID zoneId) {
        return zones.contains(zoneId);
    }

    public void muteCreator(UUID creator) {
        creators.add(creator);
    }

    public void muteZone(UUID zoneId) {
        zones.add(zoneId);
    }

    /** Replaces both sets from config strings; entries that are not UUIDs are ignored. */
    public void load(List<? extends String> creatorStrings, List<? extends String> zoneStrings) {
        fill(creators, creatorStrings);
        fill(zones, zoneStrings);
    }

    public int creatorCount() {
        return creators.size();
    }

    public int zoneCount() {
        return zones.size();
    }

    private static void fill(ObjectOpenHashSet<UUID> set, List<? extends String> strings) {
        set.clear();
        for (int i = 0; i < strings.size(); i++) {
            try {
                set.add(UUID.fromString(strings.get(i)));
            } catch (IllegalArgumentException e) {
                // not a UUID: skipped (the config validator already rejects these)
            }
        }
    }
}
