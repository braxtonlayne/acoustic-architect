package net.acousticarchitect.storage;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tracks which owner has claimed which stored file. An owner is charged the full size of every distinct
 * file they claimed, even if another player uploaded the same bytes first, so deduplication cannot be
 * used to get around a quota. Not thread-safe; the server serializes access.
 */
public final class QuotaLedger {
    /** Result of a pre-upload quota check. */
    public enum CheckResult {
        /** The upload fits in the quota and may proceed. */
        OK,
        /** The owner already claims this file; nothing is charged. */
        ALREADY_OWNED,
        /** The upload would take the owner past the quota. */
        OVER_QUOTA
    }

    private static final String KEY_OWNERS = "owners";
    private static final String KEY_OWNER = "owner";
    private static final String KEY_FILES = "files";
    private static final String KEY_SHA = "sha";
    private static final String KEY_SIZE = "size";
    private static final String KEY_SIZES = "sizes";

    private final Map<UUID, Set<String>> claims = new HashMap<>();
    private final Map<UUID, Long> usage = new HashMap<>();
    private final Map<String, Set<UUID>> owners = new HashMap<>();
    private final Map<String, Long> sizes = new HashMap<>();

    /** Bytes charged to {@code owner} (0 if none). */
    public long usage(UUID owner) {
        return usage.getOrDefault(owner, 0L);
    }

    /**
     * Decides whether {@code owner} may upload a file. Files the owner already claims are never charged
     * again. Otherwise the upload must fit: current usage plus {@code size} must not exceed {@code quotaBytes}.
     */
    public CheckResult check(UUID owner, String sha, long size, long quotaBytes) {
        requireOwner(owner);
        requireSha(sha);
        if (size < 0 || quotaBytes < 0) {
            throw new IllegalArgumentException("size and quotaBytes must not be negative");
        }
        if (claims.containsKey(owner) && claims.get(owner).contains(sha)) {
            return CheckResult.ALREADY_OWNED;
        }
        if (usage(owner) + size > quotaBytes) {
            return CheckResult.OVER_QUOTA;
        }
        return CheckResult.OK;
    }

    /**
     * Records that {@code owner} claims {@code sha}, charging the full {@code size}. Claiming a file the
     * owner already has does nothing.
     *
     * @throws IllegalArgumentException if the hash is malformed or {@code size} disagrees with a known size
     */
    public void claim(UUID owner, String sha, long size) {
        requireOwner(owner);
        requireSha(sha);
        if (size < 0) {
            throw new IllegalArgumentException("size must not be negative");
        }
        Long known = sizes.get(sha);
        if (known != null && known != size) {
            throw new IllegalArgumentException("size " + size + " disagrees with recorded size " + known + " for " + sha);
        }
        Set<String> files = claims.computeIfAbsent(owner, k -> new HashSet<>());
        if (!files.add(sha)) {
            return;
        }
        sizes.put(sha, size);
        owners.computeIfAbsent(sha, k -> new HashSet<>()).add(owner);
        usage.merge(owner, size, Long::sum);
    }

    /**
     * Removes every claim by {@code owner}.
     *
     * @return the hashes that no owner references any more, i.e. safe to delete from disk
     */
    public Set<String> purge(UUID owner) {
        requireOwner(owner);
        Set<String> files = claims.remove(owner);
        usage.remove(owner);
        if (files == null) {
            return Collections.emptySet();
        }
        Set<String> unreferenced = new HashSet<>();
        for (String sha : files) {
            Set<UUID> holders = owners.get(sha);
            holders.remove(owner);
            if (holders.isEmpty()) {
                owners.remove(sha);
                sizes.remove(sha);
                unreferenced.add(sha);
            }
        }
        return Collections.unmodifiableSet(unreferenced);
    }

    /**
     * Removes every claim on {@code sha} (for garbage collection), refunding each holder's usage.
     *
     * @return the owners that held a claim, whose usage changed (empty if the file was unclaimed)
     */
    public Set<UUID> release(String sha) {
        requireSha(sha);
        Set<UUID> holders = owners.remove(sha);
        Long size = sizes.remove(sha);
        if (holders == null) {
            return Collections.emptySet();
        }
        for (UUID owner : holders) {
            Set<String> files = claims.get(owner);
            if (files != null) {
                files.remove(sha);
                if (files.isEmpty()) {
                    claims.remove(owner);
                }
            }
            long left = usage.getOrDefault(owner, 0L) - (size == null ? 0L : size);
            if (left > 0) {
                usage.put(owner, left);
            } else {
                usage.remove(owner);
            }
        }
        return Collections.unmodifiableSet(holders);
    }

    /** Every hash at least one owner claims (an unmodifiable copy). */
    public Set<String> claimedFiles() {
        return Collections.unmodifiableSet(new HashSet<>(owners.keySet()));
    }

    /** Hashes {@code owner} has claimed (an unmodifiable copy). */
    public Set<String> filesOf(UUID owner) {
        Set<String> files = claims.get(owner);
        return files == null ? Collections.emptySet() : Collections.unmodifiableSet(new HashSet<>(files));
    }

    /** Recorded size of {@code sha}, or 0 when no owner references it. */
    public long sizeOf(String sha) {
        return sizes.getOrDefault(sha, 0L);
    }

    /** True when at least one owner claims {@code sha}. */
    public boolean isReferenced(String sha) {
        Set<UUID> holders = owners.get(sha);
        return holders != null && !holders.isEmpty();
    }

    /** Serializes all claims and file sizes. */
    public CompoundTag save() {
        CompoundTag root = new CompoundTag();
        ListTag ownerList = new ListTag();
        for (Map.Entry<UUID, Set<String>> entry : claims.entrySet()) {
            CompoundTag ownerTag = new CompoundTag();
            ownerTag.putUUID(KEY_OWNER, entry.getKey());
            ListTag files = new ListTag();
            for (String sha : entry.getValue()) {
                files.add(StringTag.valueOf(sha));
            }
            ownerTag.put(KEY_FILES, files);
            ownerList.add(ownerTag);
        }
        ListTag sizeList = new ListTag();
        for (Map.Entry<String, Long> entry : sizes.entrySet()) {
            CompoundTag sizeTag = new CompoundTag();
            sizeTag.putString(KEY_SHA, entry.getKey());
            sizeTag.putLong(KEY_SIZE, entry.getValue());
            sizeList.add(sizeTag);
        }
        root.put(KEY_OWNERS, ownerList);
        root.put(KEY_SIZES, sizeList);
        return root;
    }

    /**
     * Rebuilds a ledger from {@link #save()} output.
     *
     * @throws IllegalArgumentException if the data is malformed
     */
    public static QuotaLedger load(CompoundTag tag) {
        QuotaLedger ledger = new QuotaLedger();
        ListTag sizeList = tag.getList(KEY_SIZES, Tag.TAG_COMPOUND);
        for (int i = 0; i < sizeList.size(); i++) {
            CompoundTag sizeTag = sizeList.getCompound(i);
            String sha = sizeTag.getString(KEY_SHA);
            requireSha(sha);
            long size = sizeTag.getLong(KEY_SIZE);
            if (size < 0) {
                throw new IllegalArgumentException("negative size in ledger for " + sha);
            }
            ledger.sizes.put(sha, size);
        }
        ListTag ownerList = tag.getList(KEY_OWNERS, Tag.TAG_COMPOUND);
        for (int i = 0; i < ownerList.size(); i++) {
            CompoundTag ownerTag = ownerList.getCompound(i);
            UUID owner = ownerTag.getUUID(KEY_OWNER);
            ListTag files = ownerTag.getList(KEY_FILES, Tag.TAG_STRING);
            for (int j = 0; j < files.size(); j++) {
                String sha = files.getString(j);
                Long size = ledger.sizes.get(sha);
                if (size == null) {
                    throw new IllegalArgumentException("ledger claims " + sha + " with no recorded size");
                }
                ledger.claim(owner, sha, size);
            }
        }
        return ledger;
    }

    private static void requireOwner(UUID owner) {
        if (owner == null) {
            throw new IllegalArgumentException("owner is required");
        }
    }

    private static void requireSha(String sha) {
        if (!Sha256.isValidHex(sha)) {
            throw new IllegalArgumentException("sha256 must be 64 lowercase hex characters");
        }
    }
}
