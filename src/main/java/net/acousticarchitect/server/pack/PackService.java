package net.acousticarchitect.server.pack;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.AAConfig;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.pack.PackException;
import net.acousticarchitect.pack.PackFiles;
import net.acousticarchitect.pack.PackName;
import net.acousticarchitect.pack.ZonePack;
import net.acousticarchitect.server.AcousticSavedData;
import net.acousticarchitect.server.Perms;
import net.acousticarchitect.server.ZoneService;
import net.acousticarchitect.server.audio.AudioService;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** {@code /acoustic export} and {@code import}: zip packs under {@code <world>/acoustic_architect/packs}. */
public final class PackService {
    private static final Logger LOG = LoggerFactory.getLogger(PackService.class);

    private PackService() {
    }

    private static Path packPath(MinecraftServer server, String name) {
        return server.getWorldPath(LevelResource.ROOT).resolve("acoustic_architect").resolve("packs")
                .resolve(name + ".zip");
    }

    private static void fail(CommandSourceStack source, String key, Object... args) {
        source.sendFailure(Component.translatable(key, args));
    }

    // ---- export ----

    /** Exports the zones and bindings within {@code radius} blocks of the player. Server thread. */
    public static int export(CommandSourceStack source, ServerPlayer player, String name, int radius) {
        if (!PackName.isValid(name)) {
            fail(source, "commands.acoustic_architect.pack.bad_name");
            return 0;
        }
        ServerLevel level = player.serverLevel();
        AcousticSavedData data = AcousticSavedData.get(level);
        ObjectArrayList<AcousticZone> found = new ObjectArrayList<>();
        data.zones().collectNear(player.getX(), player.getY(), player.getZ(), radius, found);
        List<AcousticBinding> bindings = new ArrayList<>();
        double radiusSq = (double) radius * radius;
        for (AcousticBinding b : data.bindings().values()) {
            if (b.target() instanceof BindingTarget.Block block) {
                if (player.distanceToSqr(block.x() + 0.5, block.y() + 0.5, block.z() + 0.5) <= radiusSq) {
                    bindings.add(b);
                }
            } else if (b.target() instanceof BindingTarget.EntityRule || b.target() instanceof BindingTarget.World) {
                bindings.add(b);
            }
        }
        ZonePack pack = ZonePack.fromWorld(player.blockPosition(), new ArrayList<>(found), bindings);
        if (pack.zones().isEmpty() && pack.bindings().isEmpty()) {
            fail(source, "commands.acoustic_architect.export.empty", radius);
            return 0;
        }
        AudioService audio = AudioService.current();
        if (!pack.audio().isEmpty() && audio == null) {
            fail(source, "commands.acoustic_architect.quota.unavailable");
            return 0;
        }
        MinecraftServer server = source.getServer();
        Path target = packPath(server, name);
        Util.ioPool().execute(() -> {
            try {
                List<PackFiles.RawAudio> files = new ArrayList<>();
                int missing = 0;
                for (String sha : pack.audio()) {
                    PackFiles.RawAudio raw = audio.readForExport(sha);
                    if (raw == null) {
                        missing++;
                    } else {
                        files.add(raw);
                    }
                }
                PackFiles.write(target, pack, files);
                int skipped = missing;
                server.execute(() -> source.sendSuccess(() -> Component.translatable(
                        "commands.acoustic_architect.export.done", name, pack.zones().size(), pack.bindings().size(),
                        files.size(), skipped), true));
            } catch (IOException | RuntimeException e) {
                LOG.warn("Could not export pack {}", name, e);
                server.execute(() -> fail(source, "commands.acoustic_architect.export.failed", String.valueOf(e.getMessage())));
            }
        });
        return pack.zones().size() + pack.bindings().size();
    }

    // ---- import ----

    /** Imports {@code packs/<name>.zip} at {@code at} (default: the player's block). Server thread. */
    public static int importPack(CommandSourceStack source, ServerPlayer player, String name, @Nullable BlockPos at) {
        if (!PackName.isValid(name)) {
            fail(source, "commands.acoustic_architect.pack.bad_name");
            return 0;
        }
        MinecraftServer server = source.getServer();
        Path file = packPath(server, name);
        ServerLevel level = player.serverLevel();
        BlockPos dest = at != null ? at.immutable() : player.blockPosition();
        UUID importer = player.getUUID();
        String importerName = player.getGameProfile().getName();
        boolean exempt = Perms.isOp(player);
        int maxAudioBytes = AAConfig.SERVER.maxSingleFileBytes.get();
        Util.ioPool().execute(() -> {
            PackFiles.Contents contents;
            try {
                contents = PackFiles.read(file, maxAudioBytes);
            } catch (NoSuchFileException e) {
                server.execute(() -> fail(source, "commands.acoustic_architect.import.missing", name));
                return;
            } catch (PackException e) {
                server.execute(() -> fail(source, "commands.acoustic_architect.import.invalid", e.getMessage()));
                return;
            } catch (IOException | RuntimeException e) {
                LOG.warn("Could not read pack {}", name, e);
                server.execute(() -> fail(source, "commands.acoustic_architect.import.invalid",
                        String.valueOf(e.getMessage())));
                return;
            }
            PackFiles.Contents read = contents;
            server.execute(() -> store(source, level, read, dest, name, importer, importerName, exempt));
        });
        return 1;
    }

    private static void store(CommandSourceStack source, ServerLevel level, PackFiles.Contents contents, BlockPos dest,
                              String name, UUID importer, String importerName, boolean exempt) {
        AudioService audio = AudioService.current();
        if (contents.audio().isEmpty()) {
            place(source, level, contents, dest, name, importer, importerName, 0);
            return;
        }
        if (audio == null) {
            fail(source, "commands.acoustic_architect.quota.unavailable");
            return;
        }
        audio.importFiles(importer, importerName, exempt, new ArrayList<>(contents.audio().values()),
                contents.pack().audioNames(), outcome -> {
                    if (!outcome.ok()) {
                        fail(source, outcome.key());
                        return;
                    }
                    place(source, level, contents, dest, name, importer, importerName, outcome.stored());
                });
    }

    private static void place(CommandSourceStack source, ServerLevel level, PackFiles.Contents contents, BlockPos dest,
                              String name, UUID importer, String importerName, int audioFiles) {
        ZonePack.Placed placed = contents.pack().place(dest, ZonePack.RANDOM_IDS, importer, importerName);
        int zones = 0;
        int bindings = 0;
        int skipped = 0;
        for (AcousticZone zone : placed.zones()) {
            if (ZoneService.placeZone(level, zone, true).success()) {
                zones++;
            } else {
                skipped++;
            }
        }
        for (AcousticBinding binding : placed.bindings()) {
            if (ZoneService.placeBinding(level, binding, true).success()) {
                bindings++;
            } else {
                skipped++;
            }
        }
        int z = zones;
        int b = bindings;
        int s = skipped;
        source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.import.done", name,
                dest.toShortString(), z, b, audioFiles, s), true);
    }
}
