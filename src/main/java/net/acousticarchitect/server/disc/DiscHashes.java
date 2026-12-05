package net.acousticarchitect.server.disc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Every track hash that was ever burned onto a disc on this server (or seen playing from one). Discs are items that can
 * be anywhere, so they cannot be counted; {@code audio gc} treats these hashes as referenced instead. Stored once, in
 * the overworld's data storage. Server thread only.
 */
public final class DiscHashes extends SavedData {
    public static final String DATA_NAME = "acoustic_architect_discs";

    private final Set<String> hashes = new HashSet<>();

    public DiscHashes() {
    }

    /** The store of this server. */
    public static DiscHashes get(MinecraftServer server) {
        return get(server.overworld());
    }

    public static DiscHashes get(ServerLevel anyLevel) {
        ServerLevel overworld = anyLevel.getServer().overworld();
        return overworld.getDataStorage().computeIfAbsent(DiscHashes::load, DiscHashes::new, DATA_NAME);
    }

    /** Reads saved data; a missing or malformed list is an empty set. */
    public static DiscHashes load(CompoundTag tag) {
        DiscHashes data = new DiscHashes();
        ListTag list = tag.getList("hashes", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            String sha = list.getString(i);
            if (CoreCodec.isLowerHex64(sha)) {
                data.hashes.add(sha);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (String sha : sorted()) {
            list.add(StringTag.valueOf(sha));
        }
        tag.put("hashes", list);
        return tag;
    }

    /** Remembers a hash; returns true (and marks the data dirty) if it was new. Malformed hashes are ignored. */
    public boolean add(String sha) {
        if (!CoreCodec.isLowerHex64(sha) || !hashes.add(sha)) {
            return false;
        }
        setDirty();
        return true;
    }

    public boolean contains(String sha) {
        return hashes.contains(sha);
    }

    public int size() {
        return hashes.size();
    }

    /** A copy of the hashes. */
    public Set<String> snapshot() {
        return new HashSet<>(hashes);
    }

    /** The hashes starting with {@code prefix} (case-insensitive), sorted. */
    public List<String> matching(String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String sha : hashes) {
            if (!p.isEmpty() && sha.startsWith(p)) {
                out.add(sha);
            }
        }
        Collections.sort(out);
        return out;
    }

    /** Releases a hash from disc protection; returns true (and marks the data dirty) if it was held. */
    public boolean forget(String sha) {
        if (!hashes.remove(sha)) {
            return false;
        }
        setDirty();
        return true;
    }

    private List<String> sorted() {
        List<String> out = new ArrayList<>(hashes);
        Collections.sort(out);
        return out;
    }
}
