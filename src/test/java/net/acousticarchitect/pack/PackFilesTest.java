package net.acousticarchitect.pack;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.storage.Sha256;
import net.acousticarchitect.storage.StoredFormat;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PackFilesTest {
    private static final int MAX_AUDIO = 1 << 20;

    private static byte[] fixture(String name) throws IOException {
        try (InputStream in = PackFilesTest.class.getResourceAsStream("/fixtures/" + name)) {
            return in.readAllBytes();
        }
    }

    private static ZonePack packListing(String... shas) {
        return new ZonePack(ZonePack.VERSION, BlockPos.ZERO, null,
                List.of(Fixtures.richZone(Fixtures.allShapes().get(0))), List.of(), List.of(shas));
    }

    private static byte[] zip(Object... namesAndBytes) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (int i = 0; i < namesAndBytes.length; i += 2) {
                out.putNextEntry(new ZipEntry((String) namesAndBytes[i]));
                out.write((byte[]) namesAndBytes[i + 1]);
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static byte[] json(ZonePack pack) {
        return pack.toJson().toString().getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void writeThenReadRoundTripsPackAndAudio(@TempDir Path dir) throws Exception {
        byte[] wav = fixture("tone_mono_22k.wav");
        byte[] ogg = fixture("tone_stereo_44k.ogg");
        String wavSha = Sha256.hex(wav);
        String oggSha = Sha256.hex(ogg);
        ZonePack pack = packListing(wavSha, oggSha);
        Path file = dir.resolve("sub").resolve("x.zip");
        PackFiles.write(file, pack, List.of(new PackFiles.RawAudio(wavSha, StoredFormat.WAV, wav),
                new PackFiles.RawAudio(oggSha, StoredFormat.OGG, ogg)));
        PackFiles.Contents read = PackFiles.read(file, MAX_AUDIO);
        assertEquals(pack, read.pack());
        assertEquals(2, read.audio().size());
        assertArrayEquals(wav, read.audio().get(wavSha).data());
        assertEquals(StoredFormat.OGG, read.audio().get(oggSha).info().format());
        assertEquals(List.of(), PackFiles.missingAudio(read));
        try (var listing = Files.list(file.getParent())) {
            assertEquals(1, listing.count(), "no temp file left behind");
        }
    }

    @Test
    void zipSlipAndOtherUnexpectedNamesAreRefused() throws Exception {
        byte[] pack = json(packListing());
        byte[] wav = fixture("tone_mono_22k.wav");
        String sha = Sha256.hex(wav);
        String[] bad = {"../evil.txt", "/etc/passwd", "audio/../../evil.wav", "audio/" + sha + "/../x.wav",
                "audio\\" + sha + ".wav", "C:/x.wav", "evil.txt", "./pack.json", "audio/" + sha + ".exe",
                "audio/" + sha.toUpperCase(java.util.Locale.ROOT) + ".wav", "audio/short.wav",
                "pack.json/../../x", "audio/" + sha + ".wav/"};
        for (String name : bad) {
            assertFalse(PackFiles.isAllowedEntryName(name), name);
            byte[] zipped = zip("pack.json", pack, name, wav);
            PackException e = assertThrows(PackException.class, () -> PackFiles.read(zipped, 1 << 24, MAX_AUDIO), name);
            assertTrue(e.getMessage().startsWith("Unexpected entry"), e.getMessage());
        }
        assertTrue(PackFiles.isAllowedEntryName("pack.json"));
        assertTrue(PackFiles.isAllowedEntryName("audio/" + sha + ".wav"));
        assertTrue(PackFiles.isAllowedEntryName("audio/" + sha + ".ogg"));
    }

    @Test
    void audioMustMatchItsHashFormatAndTheListing() throws Exception {
        byte[] wav = fixture("tone_mono_22k.wav");
        byte[] ogg = fixture("tone_mono_22k.ogg".replace("tone_mono_22k.ogg", "sweep_mono_22k.ogg"));
        String wavSha = Sha256.hex(wav);
        String oggSha = Sha256.hex(ogg);
        String wrongHash = "0".repeat(64);
        byte[] listed = json(packListing(wavSha, oggSha, wrongHash));

        assertThrows(PackException.class, () -> PackFiles.read(zip("pack.json", listed,
                "audio/" + wrongHash + ".wav", wav), 1 << 24, MAX_AUDIO), "hash mismatch");
        assertThrows(PackException.class, () -> PackFiles.read(zip("pack.json", listed,
                "audio/" + wavSha + ".ogg", wav), 1 << 24, MAX_AUDIO), "wav bytes under an ogg name");
        assertThrows(PackException.class, () -> PackFiles.read(zip("pack.json", json(packListing()),
                "audio/" + wavSha + ".wav", wav), 1 << 24, MAX_AUDIO), "not listed in pack.json");
        byte[] junk = "RIFFjunkjunkjunk".getBytes(StandardCharsets.US_ASCII);
        String junkSha = Sha256.hex(junk);
        assertThrows(PackException.class, () -> PackFiles.read(zip("pack.json", json(packListing(junkSha)),
                "audio/" + junkSha + ".wav", junk), 1 << 24, MAX_AUDIO), "invalid audio");
        assertThrows(PackException.class, () -> PackFiles.read(zip("pack.json", listed,
                "audio/" + wavSha + ".wav", wav), 1 << 24, 100), "over the per-file cap");
        PackFiles.Contents ok = PackFiles.read(zip("pack.json", listed, "audio/" + wavSha + ".wav", wav), 1 << 24,
                MAX_AUDIO);
        assertEquals(List.of(oggSha, wrongHash), PackFiles.missingAudio(ok), "listed but not in the zip");
    }

    @Test
    void sizeBudgetAndStructureAreEnforced() throws Exception {
        byte[] pack = json(packListing());
        assertThrows(PackException.class, () -> PackFiles.read(zip("pack.json", pack), 50, MAX_AUDIO), "budget");
        assertThrows(PackException.class, () -> PackFiles.read(zip("audio/", new byte[0]), 1 << 24, MAX_AUDIO),
                "no pack.json");
        assertThrows(PackException.class, () -> PackFiles.read(zip("pack.json", "garbage".getBytes(
                StandardCharsets.UTF_8)), 1 << 24, MAX_AUDIO), "bad json");
        assertEquals(1, PackFiles.read(zip("pack.json", pack), 1 << 24, MAX_AUDIO).pack().zones().size());
    }

    @Test
    void largeZoneRoundsThroughTheZip(@TempDir Path dir) throws Exception {
        ZoneShape big = new ZoneShape.Box(new BlockPos(-100, 0, -100), new BlockPos(100, 50, 100));
        ZonePack pack = new ZonePack(ZonePack.VERSION, new BlockPos(1, 2, 3), null,
                List.of(Fixtures.richZone(big)), List.of(), List.of());
        Path file = dir.resolve("big.zip");
        PackFiles.write(file, pack, List.of());
        assertEquals(pack, PackFiles.read(file, MAX_AUDIO).pack());
    }
}
