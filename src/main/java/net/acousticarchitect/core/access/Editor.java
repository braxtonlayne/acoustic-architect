package net.acousticarchitect.core.access;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * A player the owner of a zone or binding trusts: trusted players may edit and delete it like the owner. (The
 * permission check itself lives in the server rules.) The name is only for display; identity is the UUID.
 */
public record Editor(UUID id, String name) {
    public static final int MAX_NAME = 16;
    /** Most editors one zone or binding lists. */
    public static final int MAX_EDITORS = 16;

    public Editor {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
    }

    /** Copy with the name cut to {@link #MAX_NAME}. */
    public Editor sanitized() {
        return name.length() <= MAX_NAME ? this : new Editor(id, CoreCodec.truncate(name, MAX_NAME));
    }

    /** True if {@code player} is in the list. Allocation-free. */
    public static boolean contains(List<Editor> editors, UUID player) {
        for (int i = 0; i < editors.size(); i++) {
            if (editors.get(i).id.equals(player)) {
                return true;
            }
        }
        return false;
    }

    /** At most {@link #MAX_EDITORS} editors, the first of each id kept, names cut. Returns the same list if already clean. */
    public static List<Editor> sanitizeList(List<Editor> editors) {
        boolean clean = editors.size() <= MAX_EDITORS;
        for (int i = 0; clean && i < editors.size(); i++) {
            Editor e = editors.get(i);
            clean = e.name.length() <= MAX_NAME;
            for (int j = 0; clean && j < i; j++) {
                clean = !editors.get(j).id.equals(e.id);
            }
        }
        if (clean) {
            return editors;
        }
        List<Editor> out = new ArrayList<>(Math.min(editors.size(), MAX_EDITORS));
        for (int i = 0; i < editors.size() && out.size() < MAX_EDITORS; i++) {
            Editor e = editors.get(i);
            if (!contains(out, e.id)) {
                out.add(e.sanitized());
            }
        }
        return List.copyOf(out);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(id);
        buf.writeUtf(name, MAX_NAME);
    }

    public static Editor read(FriendlyByteBuf buf) {
        return new Editor(buf.readUUID(), buf.readUtf(MAX_NAME));
    }

    public static void writeList(FriendlyByteBuf buf, List<Editor> editors) {
        buf.writeVarInt(editors.size());
        for (int i = 0; i < editors.size(); i++) {
            editors.get(i).write(buf);
        }
    }

    public static List<Editor> readList(FriendlyByteBuf buf) {
        int n = CoreCodec.readCount(buf, 0, MAX_EDITORS);
        List<Editor> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            out.add(read(buf));
        }
        return sanitizeList(out);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putString("name", name);
        return tag;
    }

    public static ListTag saveList(List<Editor> editors) {
        ListTag list = new ListTag();
        for (int i = 0; i < editors.size(); i++) {
            list.add(editors.get(i).save());
        }
        return list;
    }

    /** Loads a list; entries without a UUID are skipped, the result is sanitized. */
    public static List<Editor> loadList(ListTag list) {
        List<Editor> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size() && i < 4 * MAX_EDITORS; i++) {
            if (list.get(i) instanceof CompoundTag c && c.hasUUID("id")) {
                out.add(new Editor(c.getUUID("id"), c.getString("name")));
            }
        }
        return sanitizeList(out);
    }

    /** Loads the {@code key} list of {@code tag}; absent means no editors. */
    public static List<Editor> loadList(CompoundTag tag, String key) {
        return tag.contains(key, Tag.TAG_LIST) ? loadList(tag.getList(key, Tag.TAG_COMPOUND)) : List.of();
    }
}
