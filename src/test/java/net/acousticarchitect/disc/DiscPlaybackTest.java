package net.acousticarchitect.disc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.acousticarchitect.client.audio.SoundCategories;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.network.s2c.DiscPlay;
import net.acousticarchitect.network.s2c.DiscStop;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.sounds.SoundSource;
import org.junit.jupiter.api.Test;

class DiscPlaybackTest {
    private static final AudioSourceRef.Custom SOURCE =
            new AudioSourceRef.Custom("ef".repeat(32), "Night Drive", AudioFormat.OGG, 44_100, 2, 44_100L * 100);
    private static final long POS = new BlockPos(-30, 70, 412).asLong();

    @Test
    void bindingIsAOneShotPositionalSoundAtTheJukebox() {
        AcousticBinding b = DiscPlayback.binding(POS, SOURCE, 2000, 0);
        assertEquals(DiscIds.bindingId(POS), b.id());
        assertEquals(new BindingTarget.Block(POS), b.target());
        assertEquals(SpatialMode.POSITIONAL_3D, b.spatialMode());
        assertEquals(Channel.SFX, b.channel());
        assertEquals(PlaybackMode.ONE_SHOT, b.cue().mode());
        assertEquals(DiscPlayback.RANGE, b.attenuationDistance());
        assertTrue(b.hasTrigger(BindingTrigger.BLOCK_INTERACT));
        assertEquals(SOURCE, b.cue().clips().get(0).source());
        assertEquals(0L, b.cue().clips().get(0).range().startSample());
        assertEquals(b, b.sanitized(), "everything is already inside its legal range");
    }

    @Test
    void lateArrivalStartsAtTheRightSample() {
        assertEquals(44_100L * 30, DiscPlayback.startSample(30 * 20, 100 * 20, 44_100, 44_100L * 100));
        AcousticBinding b = DiscPlayback.binding(POS, SOURCE, 100 * 20, 30 * 20);
        assertEquals(44_100L * 30, b.cue().clips().get(0).range().startSample());
        assertEquals(b, b.sanitized());
    }

    @Test
    void shortOrOutOfRangeOffsetsStartFromTheBeginning() {
        assertEquals(0L, DiscPlayback.startSample(0, 2000, 44_100, 1000));
        assertEquals(0L, DiscPlayback.startSample(DiscPlayback.MIN_OFFSET_TICKS - 1, 2000, 44_100, 4_410_000L));
        assertEquals(0L, DiscPlayback.startSample(2000, 2000, 44_100, 4_410_000L));
        assertEquals(0L, DiscPlayback.startSample(100, 2000, 0, 4_410_000L));
        assertEquals(999L, DiscPlayback.startSample(1999, 2000, 44_100, 1000L), "never past the last sample");
    }

    @Test
    void discBindingIdsAreRecognisableAndDistinctPerJukebox() {
        UUID a = DiscIds.bindingId(POS);
        UUID b = DiscIds.bindingId(POS + 1);
        assertTrue(DiscIds.isDisc(a));
        assertFalse(a.equals(b));
        assertFalse(DiscIds.isDisc(UUID.randomUUID()));
        assertTrue(DiscIds.isDisc(DiscIds.OWNER));
    }

    @Test
    void discsUseTheRecordsVolumeSlider() {
        assertEquals(SoundSource.RECORDS, SoundCategories.forCue(Channel.SFX, BindingTrigger.BLOCK_INTERACT, DiscIds.bindingId(POS)));
        assertEquals(SoundSource.BLOCKS, SoundCategories.forCue(Channel.SFX, BindingTrigger.BLOCK_INTERACT, UUID.randomUUID()));
    }

    @Test
    void discPlayRoundTripsOnTheWire() {
        DiscPlay sent = new DiscPlay(POS, SOURCE, 2000, 345);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        sent.encode(buf);
        assertEquals(sent, DiscPlay.decode(buf));
        assertEquals(0, buf.readableBytes());
        FriendlyByteBuf stop = new FriendlyByteBuf(Unpooled.buffer());
        new DiscStop(POS).encode(stop);
        assertEquals(new DiscStop(POS), DiscStop.decode(stop));
    }

    @Test
    void discPlayRefusesAVanillaSourceAndClampsNumbers() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeLong(POS);
        new AudioSourceRef.Vanilla(net.acousticarchitect.core.CoreCodec.parseId("minecraft:block.note_block.harp")).write(buf);
        buf.writeVarInt(5);
        buf.writeVarInt(5);
        org.junit.jupiter.api.Assertions.assertThrows(io.netty.handler.codec.DecoderException.class, () -> DiscPlay.decode(buf));
        FriendlyByteBuf wild = new FriendlyByteBuf(Unpooled.buffer());
        wild.writeLong(POS);
        SOURCE.write(wild);
        wild.writeVarInt(Integer.MAX_VALUE);
        wild.writeVarInt(-1);
        DiscPlay decoded = DiscPlay.decode(wild);
        assertEquals(DiscData.MAX_LENGTH_TICKS, decoded.lengthTicks());
        assertEquals(0, decoded.offsetTicks());
    }
}
