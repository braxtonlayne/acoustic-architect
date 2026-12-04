package net.acousticarchitect.network.s2c;

import java.util.function.Supplier;
import net.acousticarchitect.client.tutorial.TutorialOpener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** {@code /acousticarchitect tutorial [chapter]}: opens the tutorial screen, at a chapter if one was named. */
public record OpenTutorial(String chapter) {
    /** Longest chapter id (see {@code TutorialParser}); an empty string means "no particular chapter". */
    public static final int MAX_CHAPTER_ID = 40;

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(chapter, MAX_CHAPTER_ID);
    }

    public static OpenTutorial decode(FriendlyByteBuf buf) {
        return new OpenTutorial(buf.readUtf(MAX_CHAPTER_ID));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> TutorialOpener.open(chapter));
    }
}
