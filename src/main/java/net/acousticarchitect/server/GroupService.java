package net.acousticarchitect.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.List;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.core.group.GroupUsage;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.s2c.GroupSync;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Zone and binding groups: {@code /acoustic group <name> on|off} and {@code /acoustic group list} (operators), the
 * per-dimension state in {@link AcousticSavedData#groups()}, and its sync to clients: a full {@link GroupSync} on login,
 * respawn and dimension change, a delta to every player of the dimension when a group is switched.
 *
 * <p>Switching a group off silences its zones and bindings for everyone in the dimension: the server stops firing the
 * bindings and each client fades out what of the group is playing. Groups are per dimension, like the zones.
 */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID)
public final class GroupService {
    private static final int MAX_SUGGESTIONS = 50;

    private GroupService() {
    }

    // ---- sync ----

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sendAll(player);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sendAll(player);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sendAll(player);
        }
    }

    /** Sends the player's dimension's whole group state (the client drops what it had). */
    public static void sendAll(ServerPlayer player) {
        AANetwork.sendTo(player, GroupSync.full(AcousticSavedData.get(player.serverLevel()).groups()));
    }

    /**
     * Switches a group of a dimension on or off, saves it and tells every player there.
     *
     * @return true if that changed anything
     */
    public static boolean setEnabled(ServerLevel level, String group, boolean enabled) {
        String name = GroupState.sanitizeName(group);
        if (name.isEmpty() || !AcousticSavedData.get(level).setGroupEnabled(name, enabled)) {
            return false;
        }
        GroupSync delta = GroupSync.delta(name, enabled);
        for (ServerPlayer p : level.players()) {
            AANetwork.sendTo(p, delta);
        }
        return true;
    }

    // ---- command ----

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    /** Adds {@code group} under {@code /acoustic} (Brigadier merges it with the other subcommands). */
    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("acoustic").then(groupNode()));
    }

    /** Suggests the groups of the source's dimension (in use or switched off). */
    private static final SuggestionProvider<CommandSourceStack> GROUP_NAMES = (ctx, builder) -> {
        String typed = builder.getRemaining();
        int added = 0;
        for (GroupUsage.Row row : rows(ctx.getSource().getLevel())) {
            if (CommandArgs.matchesPrefix(row.name(), typed)) {
                builder.suggest(row.name());
                if (++added >= MAX_SUGGESTIONS) {
                    break;
                }
            }
        }
        return builder.buildFuture();
    };

    private static LiteralArgumentBuilder<CommandSourceStack> groupNode() {
        return Commands.literal("group")
                .requires(source -> source.hasPermission(Perms.OP_LEVEL))
                .then(Commands.literal("list")
                        .executes(ctx -> list(ctx.getSource())))
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests(GROUP_NAMES)
                        .then(Commands.literal("on")
                                .executes(ctx -> toggle(ctx.getSource(), StringArgumentType.getString(ctx, "name"), true)))
                        .then(Commands.literal("off")
                                .executes(ctx -> toggle(ctx.getSource(), StringArgumentType.getString(ctx, "name"), false))));
    }

    private static List<GroupUsage.Row> rows(ServerLevel level) {
        AcousticSavedData data = AcousticSavedData.get(level);
        return GroupUsage.tally(data.zones().values(), data.bindings().values(), data.groups());
    }

    private static int toggle(CommandSourceStack source, String typed, boolean enabled) {
        String name = GroupState.sanitizeName(typed);
        if (name.isEmpty()) {
            source.sendFailure(Component.translatable("commands.acoustic_architect.group.invalid"));
            return 0;
        }
        ServerLevel level = source.getLevel();
        AcousticSavedData data = AcousticSavedData.get(level);
        if (data.groups().isEnabled(name) == enabled) {
            source.sendSuccess(() -> Component.translatable(enabled ? "commands.acoustic_architect.group.already_on"
                    : "commands.acoustic_architect.group.already_off", name), false);
            return 1;
        }
        if (!setEnabled(level, name, enabled)) {
            source.sendFailure(Component.translatable("commands.acoustic_architect.group.full", GroupState.MAX_DISABLED));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(enabled ? "commands.acoustic_architect.group.on"
                : "commands.acoustic_architect.group.off", name), true);
        if (!GroupUsage.inUse(data.zones().values(), data.bindings().values(), name)) {
            source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.group.unused", name)
                    .withStyle(ChatFormatting.GRAY), false);
        }
        return 1;
    }

    private static int list(CommandSourceStack source) {
        List<GroupUsage.Row> rows = rows(source.getLevel());
        if (rows.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.group.list.none"), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.group.list.header", rows.size()),
                false);
        for (GroupUsage.Row row : rows) {
            Component state = Component.translatable(row.enabled() ? "commands.acoustic_architect.group.state.on"
                    : "commands.acoustic_architect.group.state.off")
                    .withStyle(row.enabled() ? ChatFormatting.GREEN : ChatFormatting.RED);
            source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.group.list.entry", row.name(),
                    state, row.zones(), row.bindings()), false);
        }
        return rows.size();
    }
}
