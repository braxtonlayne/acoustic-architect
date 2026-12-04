package net.acousticarchitect.core.cue;

import io.netty.handler.codec.DecoderException;
import java.util.Objects;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Where a clip's audio comes from: a vanilla sound or a content-addressed custom upload. */
public sealed interface AudioSourceRef permits AudioSourceRef.Vanilla, AudioSourceRef.Custom {
    int MAX_NAME = 64;

    void write(FriendlyByteBuf buf);

    CompoundTag save();

    AudioSourceRef sanitized();

    static AudioSourceRef read(FriendlyByteBuf buf) {
        int kind = buf.readUnsignedByte();
        return switch (kind) {
            case 0 -> new Vanilla(CoreCodec.readId(buf));
            case 1 -> new Custom(buf.readUtf(64), buf.readUtf(MAX_NAME), CoreCodec.readEnum(buf, AudioFormat.values()),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarLong());
            default -> throw new DecoderException("Unknown audio source kind " + kind);
        };
    }

    static AudioSourceRef load(CompoundTag tag) {
        String kind = tag.getString("kind");
        return switch (kind) {
            case "vanilla" -> new Vanilla(CoreCodec.parseId(tag.getString("id")));
            case "custom" -> new Custom(tag.getString("sha256"), tag.getString("name"),
                    CoreCodec.loadEnum(tag, "format", AudioFormat.values()), tag.getInt("rate"),
                    tag.getInt("channels"), tag.getLong("samples"));
            default -> throw new IllegalArgumentException("Unknown audio source kind '" + kind + "'");
        };
    }

    /** A sound event id or a {@code sounds/...ogg} file location. */
    record Vanilla(ResourceLocation location) implements AudioSourceRef {
        public Vanilla {
            Objects.requireNonNull(location, "location");
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeByte(0);
            CoreCodec.writeId(buf, location);
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("kind", "vanilla");
            tag.putString("id", location.toString());
            return tag;
        }

        @Override
        public Vanilla sanitized() {
            return this;
        }
    }

    /** An uploaded file addressed by the lowercase hex SHA-256 of its bytes. */
    record Custom(String sha256, String displayName, AudioFormat format, int sampleRate, int channels,
                  long totalSamples) implements AudioSourceRef {
        public Custom {
            Objects.requireNonNull(sha256, "sha256");
            Objects.requireNonNull(displayName, "displayName");
            Objects.requireNonNull(format, "format");
            if (!CoreCodec.isLowerHex64(sha256)) {
                throw new IllegalArgumentException("sha256 must be 64 lowercase hex characters");
            }
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeByte(1);
            buf.writeUtf(sha256, 64);
            buf.writeUtf(displayName, MAX_NAME);
            CoreCodec.writeEnum(buf, format);
            buf.writeVarInt(sampleRate);
            buf.writeVarInt(channels);
            buf.writeVarLong(totalSamples);
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("kind", "custom");
            tag.putString("sha256", sha256);
            tag.putString("name", displayName);
            CoreCodec.saveEnum(tag, "format", format);
            tag.putInt("rate", sampleRate);
            tag.putInt("channels", channels);
            tag.putLong("samples", totalSamples);
            return tag;
        }

        @Override
        public Custom sanitized() {
            return new Custom(sha256, CoreCodec.truncate(displayName, MAX_NAME), format,
                    CoreCodec.clamp(sampleRate, 8000, 192000), CoreCodec.clamp(channels, 1, 2),
                    Math.max(0L, totalSamples));
        }
    }
}
