package net.acousticarchitect.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import java.util.List;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.network.s2c.GroupSync;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

/** The group sync message: a full state replaces, a delta switches one group; both survive the wire. */
class GroupSyncTest {
    private static GroupSync wire(GroupSync message) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        message.encode(buf);
        GroupSync back = GroupSync.decode(buf);
        assertEquals(0, buf.readableBytes(), "every byte read");
        return back;
    }

    @Test
    void fullSyncReplacesTheClientState() {
        GroupState server = new GroupState();
        server.setEnabled("boss_music", false);
        server.setEnabled("rain-fx", false);
        GroupSync message = GroupSync.full(server);
        server.setEnabled("later", false);
        assertEquals(List.of("boss_music", "rain-fx"), message.full().disabledGroups(), "a snapshot, not a view");
        GroupSync back = wire(message);
        GroupState client = new GroupState();
        client.setEnabled("stale", false);
        back.applyTo(client);
        assertEquals(List.of("boss_music", "rain-fx"), client.disabledGroups());
        assertNotSame(server, back.full());
        GroupState none = new GroupState();
        wire(GroupSync.full(new GroupState())).applyTo(client);
        assertEquals(none, client);
    }

    @Test
    void deltaSwitchesOneGroup() {
        GroupState client = new GroupState();
        GroupSync off = wire(GroupSync.delta("Boss Music", false));
        assertNull(off.full());
        assertEquals("boss_music", off.group(), "names are sanitized");
        off.applyTo(client);
        assertFalse(client.isEnabled("boss_music"));
        assertTrue(client.isEnabled("other"));
        wire(GroupSync.delta("boss_music", true)).applyTo(client);
        assertTrue(client.allEnabled());
    }
}
