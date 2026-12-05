package net.acousticarchitect.core.group;

import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Which named groups of zones and bindings are switched off in one dimension. Groups are enabled unless listed here,
 * so an empty state (and every save from before groups existed) changes nothing. A zone or binding with the empty
 * group is in no group and always enabled.
 *
 * <p>{@link #isEnabled(String)} is called for every zone and binding on playback paths, so it must not allocate.
 * It is an early return for the empty group or an empty state, else one lookup in a fastutil open-addressing hash
 * set: {@link String#hashCode()} is cached inside the string after its first use, and the probe compares with
 * {@code equals} without boxing, iterators or temporary objects. A sorted list or a bitset of group ids would also be
 * allocation-free but needs a name-to-id table on every client; disabled sets are tiny, so hashing is simplest.
 *
 * <p>Single-threaded, like the rest of the per-dimension data.
 */
public final class GroupState {
    /** Longest group name. */
    public static final int MAX_NAME = 32;
    /** Most disabled groups one dimension keeps. */
    public static final int MAX_DISABLED = 256;

    private final ObjectOpenHashSet<String> disabled = new ObjectOpenHashSet<>();
    private int revision;

    /**
     * A group name as stored: lower case, spaces become {@code _}, anything outside {@code [a-z0-9_-]} is dropped,
     * at most {@link #MAX_NAME} characters. Returns {@code name} itself if it is already clean.
     */
    public static String sanitizeName(String name) {
        if (isValidName(name)) {
            return name;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(Math.min(lower.length(), MAX_NAME));
        for (int i = 0; i < lower.length() && sb.length() < MAX_NAME; i++) {
            char c = lower.charAt(i);
            if (isNameChar(c)) {
                sb.append(c);
            } else if (Character.isWhitespace(c)) {
                sb.append('_');
            }
        }
        return sb.toString();
    }

    /** True if {@code name} is empty or a valid group name. */
    public static boolean isValidName(String name) {
        if (name.length() > MAX_NAME) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            if (!isNameChar(name.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isNameChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-';
    }

    /** True unless {@code group} is non-empty and switched off. Allocation-free. */
    public boolean isEnabled(String group) {
        return group.isEmpty() || disabled.isEmpty() || !disabled.contains(group);
    }

    /**
     * Switches a group on or off; the name is sanitized first and the empty group cannot be switched off.
     *
     * @return true if the state changed (false also when the disabled set is full)
     */
    public boolean setEnabled(String group, boolean enabled) {
        String name = sanitizeName(group);
        if (name.isEmpty()) {
            return false;
        }
        boolean changed;
        if (enabled) {
            changed = disabled.remove(name);
        } else {
            changed = disabled.size() < MAX_DISABLED && disabled.add(name);
        }
        if (changed) {
            revision++;
        }
        return changed;
    }

    /** Replaces the whole state (a sync from the server). */
    public void replaceWith(GroupState other) {
        if (other == this) {
            return;
        }
        disabled.clear();
        disabled.addAll(other.disabled);
        revision++;
    }

    public void clear() {
        if (!disabled.isEmpty()) {
            disabled.clear();
            revision++;
        }
    }

    /** True when every group is enabled. */
    public boolean allEnabled() {
        return disabled.isEmpty();
    }

    /** Disabled group names, sorted (a new list; not for hot paths). */
    public List<String> disabledGroups() {
        List<String> out = new ArrayList<>(disabled);
        Collections.sort(out);
        return out;
    }

    /** Bumped on every change, so caches can tell the state moved. */
    public int revision() {
        return revision;
    }

    public void write(FriendlyByteBuf buf) {
        List<String> names = disabledGroups();
        buf.writeVarInt(names.size());
        for (String name : names) {
            buf.writeUtf(name, MAX_NAME);
        }
    }

    /** Reads a state; names are sanitized and empty ones skipped. */
    public static GroupState read(FriendlyByteBuf buf) {
        int n = CoreCodec.readCount(buf, 0, MAX_DISABLED);
        GroupState state = new GroupState();
        for (int i = 0; i < n; i++) {
            state.setEnabled(buf.readUtf(MAX_NAME), false);
        }
        return state;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (String name : disabledGroups()) {
            list.add(StringTag.valueOf(name));
        }
        tag.put("disabled", list);
        return tag;
    }

    /** Loads a saved state; invalid names are sanitized, empty ones skipped, at most {@link #MAX_DISABLED} kept. */
    public static GroupState load(CompoundTag tag) {
        GroupState state = new GroupState();
        ListTag list = tag.getList("disabled", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            state.setEnabled(list.getString(i), false);
        }
        return state;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof GroupState g && g.disabled.equals(disabled);
    }

    @Override
    public int hashCode() {
        return disabled.hashCode();
    }

    @Override
    public String toString() {
        return "GroupState" + disabledGroups();
    }
}
