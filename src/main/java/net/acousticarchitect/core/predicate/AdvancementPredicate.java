package net.acousticarchitect.core.predicate;

import net.acousticarchitect.core.CoreCodec;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** True when the player has completed {@code advancement} ({@code done}) or has not completed it (not done). */
public record AdvancementPredicate(ResourceLocation advancement, boolean done) implements ServerPredicate {
    public void write(FriendlyByteBuf buf) {
        CoreCodec.writeId(buf, advancement);
        buf.writeBoolean(done);
    }

    public static AdvancementPredicate read(FriendlyByteBuf buf) {
        return new AdvancementPredicate(CoreCodec.readId(buf), buf.readBoolean());
    }
}
