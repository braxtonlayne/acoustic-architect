package net.acousticarchitect.client.audio;

import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;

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

    /** Takes a creator off the blocklist; false if they were not on it. */
    public boolean unmuteCreator(UUID creator) {
        return creators.remove(creator);
    }

    /** Takes a zone or binding off the blocklist; false if it was not on it. */
    public boolean unmuteZone(UUID zoneId) {
        return zones.remove(zoneId);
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

    /**
     * A config list without {@code id}: every spelling of that UUID is dropped (upper case, duplicates), everything
     * else is kept in order, including entries that are not UUIDs.
     */
    public static List<String> without(List<? extends String> strings, UUID id) {
        List<String> out = new ArrayList<>(strings.size());
        for (int i = 0; i < strings.size(); i++) {
            String s = strings.get(i);
            if (!id.equals(parse(s))) {
                out.add(s);
            }
        }
        return out;
    }

    /** The UUID a config entry stands for, or null when it is not one. */
    @Nullable
    public static UUID parse(@Nullable String s) {
        if (s == null) {
            return null;
        }
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null; // the config validator already rejects these
        }
    }

    private static void fill(ObjectOpenHashSet<UUID> set, List<? extends String> strings) {
        set.clear();
        for (int i = 0; i < strings.size(); i++) {
            UUID id = parse(strings.get(i));
            if (id != null) {
                set.add(id);
            }
        }
    }
}
