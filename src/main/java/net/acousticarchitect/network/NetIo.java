package net.acousticarchitect.network;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.network.FriendlyByteBuf;

/** Bounded read helpers shared by every message decoder: nothing a peer sends can size an allocation unchecked. */
public final class NetIo {
    /** Longest id/hash string (a SHA-256 in hex). */
    public static final int SHA_LEN = 64;
    /** Longest translation key or argument string in a reply. */
    public static final int MAX_KEY = 128;

    private NetIo() {
    }

    public static void writeSha(FriendlyByteBuf buf, String sha) {
        buf.writeUtf(sha, SHA_LEN);
    }

    /** Reads a 64-character lowercase hex hash or throws {@link DecoderException}. */
    public static String readSha(FriendlyByteBuf buf) {
        String sha = buf.readUtf(SHA_LEN);
        if (!CoreCodec.isLowerHex64(sha)) {
            throw new DecoderException("Malformed sha256");
        }
        return sha;
    }

    /** Reads a count in {@code [0, max]} then that many elements. */
    public static <T> List<T> readList(FriendlyByteBuf buf, int max, Function<FriendlyByteBuf, T> reader) {
        int n = CoreCodec.readCount(buf, 0, max);
        List<T> out = new ArrayList<>(Math.min(n, 64));
        for (int i = 0; i < n; i++) {
            out.add(reader.apply(buf));
        }
        return out;
    }
}
