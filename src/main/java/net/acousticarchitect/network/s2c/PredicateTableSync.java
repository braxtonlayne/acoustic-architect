package net.acousticarchitect.network.s2c;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.predicate.PredicateIndex;
import net.acousticarchitect.core.predicate.ServerPredicate;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * Replaces the client's predicate id table: the score and advancement conditions of the player's dimension and the
 * bit position the server reports each one at. Sent when the table changes and on dimension change; every
 * predicate counts as false until the next {@link PredicateBitsSync}.
 */
public record PredicateTableSync(int[] ids, List<ServerPredicate> predicates) {
    public PredicateTableSync {
        predicates = List.copyOf(predicates);
    }

    public static PredicateTableSync of(PredicateIndex index) {
        IntArrayList ids = new IntArrayList();
        List<ServerPredicate> list = new ArrayList<>();
        for (int id = 0; id < index.highWater(); id++) {
            ServerPredicate p = index.predicate(id);
            if (p != null) {
                ids.add(id);
                list.add(p);
            }
        }
        return new PredicateTableSync(ids.toIntArray(), list);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(ids.length);
        for (int i = 0; i < ids.length; i++) {
            buf.writeVarInt(ids[i]);
            ServerPredicate.write(buf, predicates.get(i));
        }
    }

    public static PredicateTableSync decode(FriendlyByteBuf buf) {
        int n = CoreCodec.readCount(buf, 0, PredicateIndex.MAX_PREDICATES);
        int[] ids = new int[n];
        List<ServerPredicate> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ids[i] = buf.readVarInt();
            list.add(ServerPredicate.read(buf));
        }
        return new PredicateTableSync(ids, list);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onPredicateTable(this));
    }
}
