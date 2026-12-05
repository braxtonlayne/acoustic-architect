package net.acousticarchitect.server;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.access.Editor;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.zone.AcousticZone;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /acoustic editors <zoneOrBindingId> list | add <player> | remove <name>}: the owner of a zone or binding (or
 * an op) shares it with trusted editors, who may then edit and delete it like the owner but never change this list
 * or the owner. The id is looked up in the source's dimension first, then in every other loaded one.
 */
public final class EditorsCommand {
    private static final int MAX_SUGGESTIONS = 50;

    private EditorsCommand() {
    }

    /** Suggests ids of the zones and bindings in the source's dimension that the source may share. */
    private static final SuggestionProvider<CommandSourceStack> SHAREABLE_IDS = (ctx, builder) -> {
        CommandSourceStack source = ctx.getSource();
        UUID actor = actorId(source);
        int permission = permission(source);
        String typed = builder.getRemaining();
        AcousticSavedData data = AcousticSavedData.get(source.getLevel());
        int added = 0;
        for (AcousticZone z : data.zones().values()) {
            if (added >= MAX_SUGGESTIONS) {
                break;
            }
            String id = z.id().toString();
            if (ZoneRules.mayModify(z.ownerUuid(), actor, permission) && CommandArgs.matchesPrefix(id, typed)) {
                builder.suggest(id, Component.literal(z.label()));
                added++;
            }
        }
        for (AcousticBinding b : data.bindings().values()) {
            if (added >= MAX_SUGGESTIONS) {
                break;
            }
            String id = b.id().toString();
            if (ZoneRules.mayModify(b.ownerUuid(), actor, permission) && CommandArgs.matchesPrefix(id, typed)) {
                builder.suggest(id, Component.literal(b.label()));
                added++;
            }
        }
        return builder.buildFuture();
    };

    /** Suggests the names of the entry's current editors. */
    private static final SuggestionProvider<CommandSourceStack> CURRENT_EDITORS = (ctx, builder) -> {
        Found found = find(ctx.getSource(), UuidArgument.getUuid(ctx, "id"));
        if (found != null) {
            String typed = builder.getRemaining();
            for (Editor e : found.editors()) {
                if (CommandArgs.matchesPrefix(e.name(), typed)) {
                    builder.suggest(e.name(), Component.literal(e.id().toString()));
                }
            }
        }
        return builder.buildFuture();
    };

    /** The {@code editors} node, added under {@code /acoustic}. */
    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("editors")
                .then(Commands.argument("id", UuidArgument.uuid())
                        .suggests(SHAREABLE_IDS)
                        .then(Commands.literal("list")
                                .executes(ctx -> list(ctx.getSource(), UuidArgument.getUuid(ctx, "id"))))
                        .then(Commands.literal("add")
                                .then(Commands.argument("player", GameProfileArgument.gameProfile())
                                        .executes(EditorsCommand::add)))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .suggests(CURRENT_EDITORS)
                                        .executes(ctx -> remove(ctx.getSource(), UuidArgument.getUuid(ctx, "id"),
                                                StringArgumentType.getString(ctx, "name"))))));
    }

    /** A zone or binding found by id: where it is and who may edit it. */
    private record Found(ServerLevel level, String label, UUID owner, String ownerName, List<Editor> editors) {
    }

    @Nullable
    private static Found find(CommandSourceStack source, UUID id) {
        Found here = findIn(source.getLevel(), id);
        if (here != null) {
            return here;
        }
        for (ServerLevel level : source.getServer().getAllLevels()) {
            if (level != source.getLevel()) {
                Found f = findIn(level, id);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    @Nullable
    private static Found findIn(ServerLevel level, UUID id) {
        AcousticSavedData data = AcousticSavedData.get(level);
        AcousticZone zone = data.getZone(id);
        if (zone != null) {
            return new Found(level, zone.label(), zone.ownerUuid(), zone.ownerName(), zone.editors());
        }
        AcousticBinding binding = data.getBinding(id);
        if (binding != null) {
            return new Found(level, binding.label(), binding.ownerUuid(), binding.ownerName(), binding.editors());
        }
        return null;
    }

    /** The source's player UUID, or the nil UUID for the console and command blocks. */
    private static UUID actorId(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        return player != null ? player.getUUID() : Util.NIL_UUID;
    }

    private static int permission(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        return player != null ? Perms.level(player) : 4;
    }

    private static int list(CommandSourceStack source, UUID id) {
        Found found = find(source, id);
        if (found == null) {
            source.sendFailure(Component.translatable("error.acoustic_architect.not_found"));
            return 0;
        }
        ZoneRules.Denial denial = ZoneRules.checkManageEditors(found.owner(), found.editors(), actorId(source),
                permission(source));
        if (denial != null) {
            source.sendFailure(Component.translatable(denial.key()));
            return 0;
        }
        if (found.editors().isEmpty()) {
            source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.editors.list.none",
                    found.label(), found.ownerName()), false);
            return 0;
        }
        StringBuilder names = new StringBuilder();
        for (Editor e : found.editors()) {
            if (names.length() > 0) {
                names.append(", ");
            }
            names.append(e.name().isEmpty() ? e.id().toString() : e.name());
        }
        source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.editors.list", found.label(),
                found.ownerName(), found.editors().size(), names.toString()).withStyle(ChatFormatting.GOLD), false);
        return found.editors().size();
    }

    private static int add(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        UUID id = UuidArgument.getUuid(ctx, "id");
        int done = 0;
        for (GameProfile profile : GameProfileArgument.getGameProfiles(ctx, "player")) {
            Found found = find(source, id);
            if (found == null) {
                source.sendFailure(Component.translatable("error.acoustic_architect.not_found"));
                return done;
            }
            String name = profile.getName() == null ? "" : profile.getName();
            done += report(source, ZoneService.addEditor(found.level(), actorId(source), permission(source), id,
                    new Editor(profile.getId(), name).sanitized()));
        }
        return done;
    }

    private static int remove(CommandSourceStack source, UUID id, String name) {
        Found found = find(source, id);
        if (found == null) {
            source.sendFailure(Component.translatable("error.acoustic_architect.not_found"));
            return 0;
        }
        UUID editor = editorByName(found.editors(), name);
        if (editor == null) {
            source.sendFailure(Component.translatable("commands.acoustic_architect.editors.not_listed", name,
                    found.label()));
            return 0;
        }
        return report(source, ZoneService.removeEditor(found.level(), actorId(source), permission(source), id,
                editor));
    }

    /** The editor whose name matches (case-insensitive) or whose UUID is {@code text}; null when none is listed. */
    @Nullable
    static UUID editorByName(List<Editor> editors, String text) {
        for (Editor e : editors) {
            if (e.name().equalsIgnoreCase(text) || e.id().toString().equalsIgnoreCase(text)) {
                return e.id();
            }
        }
        return null;
    }

    private static int report(CommandSourceStack source, ZoneService.Result result) {
        Component message = Component.translatable(result.key(), result.args().toArray());
        if (result.success()) {
            source.sendSuccess(() -> message, false);
            return 1;
        }
        source.sendFailure(message);
        return 0;
    }
}
