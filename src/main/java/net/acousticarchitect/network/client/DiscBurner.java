package net.acousticarchitect.network.client;

import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.c2s.BurnDisc;
import net.acousticarchitect.network.s2c.EditResult;

/**
 * Client entry for burning a stored track onto a blank disc held in either hand (what a Studio "Burn to disc" button
 * calls). The server checks the disc, the track and the custom-audio rules; the callback gets its answer.
 */
public final class DiscBurner {
    private DiscBurner() {
    }

    /**
     * @param sha256   the track's hash (a clip in the library)
     * @param callback receives the server's {@link EditResult}: success with the track name, or the reason; may be null
     */
    public static void burn(String sha256, @Nullable Consumer<EditResult> callback) {
        AANetwork.sendToServer(new BurnDisc(ClientNetState.newRequest(callback), sha256));
    }
}
