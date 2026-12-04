package net.acousticarchitect.server;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Collection;
import java.util.Locale;
import java.util.UUID;
import net.acousticarchitect.AAConfig;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.server.audio.AudioService;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * {@code /acoustic}: {@code list [radius]}, {@code delete <id>}, {@code quota [player]} and
 * {@code purge player <player>}. All text is translatable under {@code commands.acoustic_architect.*}.
 */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID)
public final class AcousticCommand {
    public static final int DEFAULT_RADIUS = 32;
    public static final int MAX_RADIUS = 256;
    /** Most entries shown per kind in one {@code list}. */
    public static final int MAX_LISTED = 20;

    private AcousticCommand() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("acoustic")
                .then(Commands.literal("list")
                        .executes(ctx -> list(ctx.getSource(), DEFAULT_RADIUS))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, MAX_RADIUS))
                                .executes(ctx -> list(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "radius")))))
                .then(Commands.literal("delete")
                        .then(Commands.argument("id", UuidArgument.uuid())
                                .executes(ctx -> delete(ctx.getSource(), UuidArgument.getUuid(ctx, "id")))))
                .then(Commands.literal("quota")
                        .executes(ctx -> quota(ctx.getSource(), ctx.getSource().getPlayerOrException().getGameProfile()))
                        .then(Commands.argument("player", GameProfileArgument.gameProfile())
                                .requires(source -> source.hasPermission(Perms.OP_LEVEL))
                                .executes(ctx -> quotaOf(ctx))))
                .then(Commands.literal("purge")
                        .requires(source -> source.hasPermission(Perms.OP_LEVEL))
                        .then(Commands.literal("player")
                                .then(Commands.argument("player", GameProfileArgument.gameProfile())
                                        .executes(ctx -> purge(ctx))))));
    }

    // ---- list ----

    private static int list(CommandSourceStack source, int radius) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        AcousticSavedData data = AcousticSavedData.get(level);
        boolean canTeleport = source.hasPermission(Perms.OP_LEVEL);
        int permission = Perms.level(player);

        ObjectArrayList<AcousticZone> zones = new ObjectArrayList<>();
        data.zones().collectNear(player.getX(), player.getY(), player.getZ(), radius, zones);
        java.util.List<AcousticBinding> bindings = new java.util.ArrayList<>();
        double radiusSq = (double) radius * radius;
        for (AcousticBinding b : data.bindings().values()) {
            if (!(b.target() instanceof BindingTarget.Block block)
                    || player.distanceToSqr(block.x() + 0.5, block.y() + 0.5, block.z() + 0.5) <= radiusSq) {
                bindings.add(b);
            }
        }
        source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.list.header", zones.size(),
                bindings.size(), radius).withStyle(ChatFormatting.GOLD), false);
        int shown = 0;
        for (AcousticZone zone : zones) {
            if (shown++ >= MAX_LISTED) {
                int more = zones.size() - MAX_LISTED;
                source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.list.more", more), false);
                break;
            }
            ZoneShape s = zone.shape();
            MutableComponent line = Component.translatable("commands.acoustic_architect.list.zone", zone.label(),
                    Component.translatable("commands.acoustic_architect.shape." + s.type().name().toLowerCase(Locale.ROOT)),
                    zone.ownerName(), hashes(zone.cue()), shortId(zone.id()));
            line.withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    Component.literal(zone.id().toString()))));
            if (canTeleport) {
                line.append(" ").append(teleportLink((s.minX() + s.maxX() + 1) / 2.0, s.minY(),
                        (s.minZ() + s.maxZ() + 1) / 2.0));
            }
            if (ZoneRules.mayModify(zone.ownerUuid(), player.getUUID(), permission)) {
                line.append(" ").append(deleteLink(zone.id()));
            }
            source.sendSuccess(() -> line, false);
        }
        shown = 0;
        for (AcousticBinding binding : bindings) {
            if (shown++ >= MAX_LISTED) {
                int more = bindings.size() - MAX_LISTED;
                source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.list.more", more), false);
                break;
            }
            MutableComponent line = Component.translatable("commands.acoustic_architect.list.binding",
                    binding.label(), targetText(binding.target()), binding.ownerName(), hashes(binding.cue()),
                    shortId(binding.id()));
            line.withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    Component.literal(binding.id().toString()))));
            if (canTeleport && binding.target() instanceof BindingTarget.Block block) {
                line.append(" ").append(teleportLink(block.x() + 0.5, block.y(), block.z() + 0.5));
            }
            if (ZoneRules.mayModify(binding.ownerUuid(), player.getUUID(), permission)) {
                line.append(" ").append(deleteLink(binding.id()));
            }
            source.sendSuccess(() -> line, false);
        }
        return zones.size() + bindings.size();
    }

    private static Component targetText(BindingTarget target) {
        if (target instanceof BindingTarget.Block block) {
            return Component.translatable("commands.acoustic_architect.target.block", block.x(), block.y(), block.z());
        }
        if (target instanceof BindingTarget.Entity entity) {
            return Component.translatable("commands.acoustic_architect.target.entity", shortId(entity.uuid()));
        }
        BindingTarget.EntityRule rule = (BindingTarget.EntityRule) target;
        return Component.translatable("commands.acoustic_architect.target.rule",
                rule.entityType() == null ? "*" : rule.entityType().toString(),
                rule.customName() == null ? "*" : rule.customName());
    }

    private static MutableComponent teleportLink(double x, double y, double z) {
        String command = String.format(Locale.ROOT, "/tp @s %.1f %.1f %.1f", x, y, z);
        return Component.translatable("commands.acoustic_architect.list.teleport").withStyle(style -> style
                .withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    private static MutableComponent deleteLink(UUID id) {
        return Component.translatable("commands.acoustic_architect.list.delete").withStyle(style -> style
                .withColor(ChatFormatting.RED).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/acoustic delete " + id)));
    }

    private static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }

    /** Comma-separated short hashes of the cue's custom clips (and vanilla ids), or a dash. */
    private static String hashes(SoundCueProfile cue) {
        StringBuilder out = new StringBuilder();
        for (CueClip clip : cue.clips()) {
            if (out.length() > 0) {
                out.append(", ");
            }
            if (clip.source() instanceof AudioSourceRef.Custom custom) {
                out.append(custom.sha256(), 0, 8);
            } else if (clip.source() instanceof AudioSourceRef.Vanilla vanilla) {
                out.append(vanilla.location().getPath());
            }
        }
        return out.length() == 0 ? "-" : out.toString();
    }

    // ---- delete ----

    private static int delete(CommandSourceStack source, UUID id) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ZoneService.Result result = ZoneService.deleteById(player, player.serverLevel(), id);
        Component message = Component.translatable(result.key(), result.args().toArray());
        if (result.success()) {
            source.sendSuccess(() -> message, false);
            return 1;
        }
        source.sendFailure(message);
        return 0;
    }

    // ---- quota ----

    private static int quotaOf(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        Collection<GameProfile> profiles = GameProfileArgument.getGameProfiles(ctx, "player");
        int count = 0;
        for (GameProfile profile : profiles) {
            count += quota(ctx.getSource(), profile);
        }
        return count;
    }

    private static int quota(CommandSourceStack source, GameProfile profile) {
        AudioService audio = AudioService.current();
        if (audio == null) {
            source.sendFailure(Component.translatable("commands.acoustic_architect.quota.unavailable"));
            return 0;
        }
        long used = audio.usage(profile.getId());
        long quota = AAConfig.SERVER.maxStorageQuotaPerPlayerBytes.get();
        source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.quota.line", profile.getName(),
                megabytes(used), megabytes(quota), audio.fileCount(profile.getId())), false);
        return 1;
    }

    private static String megabytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f MiB", bytes / 1_048_576.0);
    }

    // ---- purge ----

    private static int purge(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        int total = 0;
        for (GameProfile profile : GameProfileArgument.getGameProfiles(ctx, "player")) {
            ZoneService.PurgeResult removed = ZoneService.removeAllOwnedBy(source.getServer(), profile.getId());
            AudioService audio = AudioService.current();
            int files = audio == null ? 0 : audio.purgePlayer(profile.getId());
            source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.purge.done",
                    profile.getName(), removed.zones(), removed.bindings(), files), true);
            total++;
        }
        return total;
    }
}
