package net.acousticarchitect.network.s2c;

import java.util.Objects;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * The disabled zone/binding groups of the player's dimension. A full sync ({@code full != null}) replaces the client's
 * {@code ClientZoneCache.groups()} on login, respawn and dimension change; a delta switches one group on or off after
 * {@code /acoustic group}. Wire: a boolean (full), then either the {@link GroupState} or the name and the new state.
 */
public record GroupSync(@Nullable GroupState full, String group, boolean enabled) {
    public GroupSync {
        Objects.requireNonNull(group, "group");
    }

    /** Replaces every group state on the client (a snapshot of {@code state} is taken). */
    public static GroupSync full(GroupState state) {
        GroupState copy = new GroupState();
        copy.replaceWith(state);
        return new GroupSync(copy, "", true);
    }

    /** Switches one group on or off. */
    public static GroupSync delta(String group, boolean enabled) {
        return new GroupSync(null, GroupState.sanitizeName(group), enabled);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(full != null);
        if (full != null) {
            full.write(buf);
        } else {
            buf.writeUtf(group, GroupState.MAX_NAME);
            buf.writeBoolean(enabled);
        }
    }

    /** Decodes; group names are sanitized. */
    public static GroupSync decode(FriendlyByteBuf buf) {
        if (buf.readBoolean()) {
            return full(GroupState.read(buf));
        }
        String group = buf.readUtf(GroupState.MAX_NAME);
        return delta(group, buf.readBoolean());
    }

    /** Applies this message to a client's group state. */
    public void applyTo(GroupState state) {
        if (full != null) {
            state.replaceWith(full);
        } else {
            state.setEnabled(group, enabled);
        }
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onGroupSync(this));
    }
}
