package net.acousticarchitect;

import java.util.List;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

/**
 * Mod configuration: {@code acoustic_architect-server.toml} (per world, synced by Forge) and
 * {@code acoustic_architect-client.toml}. Registered from the mod constructor via {@link #register}.
 */
public final class AAConfig {
    public static final ForgeConfigSpec SERVER_SPEC;
    public static final Server SERVER;
    public static final ForgeConfigSpec CLIENT_SPEC;
    public static final Client CLIENT;

    static {
        ForgeConfigSpec.Builder sb = new ForgeConfigSpec.Builder();
        SERVER = new Server(sb);
        SERVER_SPEC = sb.build();
        ForgeConfigSpec.Builder cb = new ForgeConfigSpec.Builder();
        CLIENT = new Client(cb);
        CLIENT_SPEC = cb.build();
    }

    private AAConfig() {
    }

    public static void register(FMLJavaModLoadingContext context) {
        context.registerConfig(ModConfig.Type.SERVER, SERVER_SPEC);
        context.registerConfig(ModConfig.Type.CLIENT, CLIENT_SPEC);
    }

    /** Server settings. Read on the server thread only (values live in the world's serverconfig). */
    public static final class Server {
        public final ForgeConfigSpec.BooleanValue allowCustomUploads;
        public final ForgeConfigSpec.IntValue uploadPermissionLevel;
        public final ForgeConfigSpec.IntValue maxSingleFileBytes;
        public final ForgeConfigSpec.LongValue maxStorageQuotaPerPlayerBytes;
        public final ForgeConfigSpec.IntValue maxZoneVolumeBlocks;
        public final ForgeConfigSpec.IntValue maxZonesPerChunk;
        public final ForgeConfigSpec.IntValue uploadBytesPerSecond;
        public final ForgeConfigSpec.IntValue downloadBytesPerSecond;

        Server(ForgeConfigSpec.Builder b) {
            b.push("uploads");
            allowCustomUploads = b.comment("Allow players to upload their own .ogg/.wav audio. Off = vanilla sounds only (safe default).")
                    .define("allowCustomUploads", false);
            uploadPermissionLevel = b.comment("Permission level needed to upload (0 = any survival player, 2 = OPs/mapmakers).")
                    .defineInRange("uploadPermissionLevel", 0, 0, 4);
            maxSingleFileBytes = b.comment("Largest single audio file, in bytes.")
                    .defineInRange("maxSingleFileBytes", 8_388_608, 32_768, 67_108_864);
            maxStorageQuotaPerPlayerBytes = b.comment("Total audio storage each player may own, in bytes.")
                    .defineInRange("maxStorageQuotaPerPlayerBytes", 52_428_800L, 0L, 10_737_418_240L);
            uploadBytesPerSecond = b.comment("Per-player upload rate limit, so uploads cannot starve game packets.")
                    .defineInRange("uploadBytesPerSecond", 262_144, 16_384, 16_777_216);
            downloadBytesPerSecond = b.comment("Per-player rate at which the server sends custom audio to clients.")
                    .defineInRange("downloadBytesPerSecond", 524_288, 16_384, 16_777_216);
            b.pop();
            b.push("zones");
            maxZoneVolumeBlocks = b.comment("Largest zone volume for players below permission level 2.")
                    .defineInRange("maxZoneVolumeBlocks", 65_536, 1, Integer.MAX_VALUE);
            maxZonesPerChunk = b.comment("Most zones that may touch one chunk column.")
                    .defineInRange("maxZonesPerChunk", 16, 1, 256);
            b.pop();
        }
    }

    /** Client settings. */
    public static final class Client {
        public final ForgeConfigSpec.DoubleValue masterVolume;
        public final ForgeConfigSpec.IntValue maxClientCacheMB;
        public final ForgeConfigSpec.IntValue syncPreloadRadius;
        public final ForgeConfigSpec.BooleanValue customSubtitles;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> mutedCreators;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> mutedZones;
        public final ForgeConfigSpec.BooleanValue debugHud;
        public final ForgeConfigSpec.BooleanValue soundAroundCorners;

        Client(ForgeConfigSpec.Builder b) {
            masterVolume = b.comment("Master volume for all Acoustic Architect audio (multiplied with the vanilla category sliders).")
                    .defineInRange("masterVolume", 1.0, 0.0, 1.0);
            debugHud = b.comment("Show the acoustic debug panel (zones you are in, the winner per channel, what is playing). Also toggled by the Debug HUD key in Controls.")
                    .define("debugHud", false);
            soundAroundCorners = b.comment("Sounds behind a wall with an open doorway nearby are muffled less: the sound finds a short path through open cells to you. Zones still need their occlusion setting on.")
                    .define("soundAroundCorners", true);
            maxClientCacheMB = b.comment("Size of the downloaded custom audio cache (.minecraft/cache/acoustic_architect).")
                    .defineInRange("maxClientCacheMB", 512, 16, 16_384);
            syncPreloadRadius = b.comment("Download custom audio for zones within this many blocks.")
                    .defineInRange("syncPreloadRadius", 96, 16, 512);
            customSubtitles = b.comment("Show custom audio cues in the vanilla subtitle overlay (needs Subtitles on in the accessibility options).")
                    .define("customSubtitles", true);
            mutedCreators = b.comment("Player UUIDs whose zones and triggers you never hear (anti-grief blocklist).")
                    .defineListAllowEmpty("mutedCreators", List.of(), AAConfig::isUuidString);
            mutedZones = b.comment("Zone/binding UUIDs you never hear.")
                    .defineListAllowEmpty("mutedZones", List.of(), AAConfig::isUuidString);
        }
    }

    private static boolean isUuidString(Object o) {
        if (!(o instanceof String s) || s.length() != 36) {
            return false;
        }
        try {
            java.util.UUID.fromString(s);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
