package net.acousticarchitect.server;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.acousticarchitect.network.s2c.OpenTutorial;
import net.acousticarchitect.tutorial.TutorialIndex;
import net.acousticarchitect.server.pack.PackService;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.s2c.PlayBindingCue;
import net.acousticarchitect.network.s2c.StopBindingCue;
import net.acousticarchitect.server.audio.AudioGc;
import net.acousticarchitect.server.disc.DiscHashes;
import net.acousticarchitect.server.disc.DiscLookup;
import net.acousticarchitect.server.disc.DiscService;
import net.acousticarchitect.server.audio.LibraryIndex;
import net.acousticarchitect.server.trigger.CueSender;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.acousticarchitect.AAConfig;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.predicate.ScoreCondition;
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
 * {@code /acousticarchitect tutorial [chapter]} (also {@code /acoustic tutorial}) opens the tutorial for any player.
 * {@code /acoustic}: {@code list [radius]}, {@code delete <id>}, {@code quota [player]}, {@code play}, {@code stop},
 * {@code audio list|gc [confirm]}, {@code disc burn|give}, {@code editors} ({@link EditorsCommand}) and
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
        // The long name is the one players guess first; it only carries the tutorial.
        dispatcher.register(Commands.literal("acousticarchitect").then(tutorialNode()));
        dispatcher.register(Commands.literal("acoustic")
                .then(tutorialNode())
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
                                        .executes(ctx -> purge(ctx)))))
                .then(Commands.literal("play")
                        .requires(source -> source.hasPermission(Perms.OP_LEVEL))
                        .then(Commands.argument("binding", UuidArgument.uuid())
                                .suggests(BINDING_IDS)
                                .executes(ctx -> play(ctx, null, null))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> play(ctx, EntityArgument.getPlayers(ctx, "targets"), null))
                                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                                .executes(ctx -> play(ctx, EntityArgument.getPlayers(ctx, "targets"),
                                                        Vec3Argument.getVec3(ctx, "pos")))))))
                .then(Commands.literal("stop")
                        .requires(source -> source.hasPermission(Perms.OP_LEVEL))
                        .then(Commands.argument("binding", UuidArgument.uuid())
                                .suggests(BINDING_IDS)
                                .executes(ctx -> stop(ctx, null))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> stop(ctx, EntityArgument.getPlayers(ctx, "targets"))))))
                .then(Commands.literal("audio")
                        .requires(source -> source.hasPermission(Perms.OP_LEVEL))
                        .then(Commands.literal("list")
                                .executes(ctx -> audioList(ctx.getSource(), null))
                                .then(Commands.argument("player", GameProfileArgument.gameProfile())
                                        .executes(ctx -> audioListOf(ctx))))
                        .then(Commands.literal("gc")
                                .executes(ctx -> audioGc(ctx.getSource(), false))
                                .then(Commands.literal("confirm")
                                        .executes(ctx -> audioGc(ctx.getSource(), true)))))
                .then(discNode())
                .then(EditorsCommand.node())
                .then(Commands.literal("export")
                        .requires(source -> source.hasPermission(Perms.OP_LEVEL))
                        .then(Commands.argument("name", StringArgumentType.word())
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, MAX_RADIUS))
                                        .executes(ctx -> PackService.export(ctx.getSource(),
                                                ctx.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(ctx, "name"),
                                                IntegerArgumentType.getInteger(ctx, "radius"))))))
                .then(Commands.literal("import")
                        .requires(source -> source.hasPermission(Perms.OP_LEVEL))
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> PackService.importPack(ctx.getSource(),
                                        ctx.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(ctx, "name"), null))
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(ctx -> PackService.importPack(ctx.getSource(),
                                                ctx.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(ctx, "name"),
                                                BlockPosArgument.getBlockPos(ctx, "pos")))))));
    }

    // ---- discs ----

    /** Suggests the names of the stored tracks. */
    private static final SuggestionProvider<CommandSourceStack> DISC_TRACKS = (ctx, builder) -> {
        String typed = builder.getRemaining();
        for (DiscLookup.Candidate c : DiscService.candidates()) {
            if (CommandArgs.matchesPrefix(c.displayName(), typed)) {
                builder.suggest(c.displayName());
            }
        }
        return builder.buildFuture();
    };

    /** Suggests the hashes protected by discs (prefix-matched). */
    private static final SuggestionProvider<CommandSourceStack> DISC_HASHES = (ctx, builder) -> {
        String typed = builder.getRemaining();
        for (String sha : DiscHashes.get(ctx.getSource().getServer()).snapshot()) {
            if (CommandArgs.matchesPrefix(sha, typed)) {
                builder.suggest(sha);
            }
        }
        return builder.buildFuture();
    };

    /** {@code disc burn <track>} for any player holding a blank disc; {@code disc give <player> <track>} for ops. */
    private static LiteralArgumentBuilder<CommandSourceStack> discNode() {
        return Commands.literal("disc")
                .then(Commands.literal("burn")
                        .then(Commands.argument("track", StringArgumentType.greedyString())
                                .suggests(DISC_TRACKS)
                                .executes(ctx -> discBurn(ctx.getSource(), StringArgumentType.getString(ctx, "track")))))
                .then(Commands.literal("forget")
                        .requires(source -> source.hasPermission(Perms.OP_LEVEL))
                        .then(Commands.argument("hash", StringArgumentType.word())
                                .suggests(DISC_HASHES)
                                .executes(ctx -> discForget(ctx.getSource(), StringArgumentType.getString(ctx, "hash")))))
                .then(Commands.literal("give")
                        .requires(source -> source.hasPermission(Perms.OP_LEVEL))
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("track", StringArgumentType.greedyString())
                                        .suggests(DISC_TRACKS)
                                        .executes(ctx -> discGive(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"),
                                                StringArgumentType.getString(ctx, "track"))))));
    }

    /** The track {@code query} names, or null after telling the source why not. */
    private static String resolveTrack(CommandSourceStack source, String query) {
        DiscLookup.Match match = DiscLookup.find(DiscService.candidates(), query);
        if (match.kind() == DiscLookup.Kind.FOUND) {
            return match.sha256();
        }
        source.sendFailure(Component.translatable(match.kind() == DiscLookup.Kind.AMBIGUOUS
                ? "commands.acoustic_architect.disc.ambiguous" : "commands.acoustic_architect.disc.unknown", query));
        return null;
    }

    private static int discBurn(CommandSourceStack source, String query) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        String sha = resolveTrack(source, query);
        if (sha == null) {
            return 0;
        }
        ZoneService.Result result = DiscService.burn(player, sha);
        if (!result.success()) {
            source.sendFailure(Component.translatable(result.key(), result.args().toArray()));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(result.key(), result.args().toArray()), false);
        return 1;
    }

    private static int discForget(CommandSourceStack source, String prefix) {
        DiscHashes store = DiscHashes.get(source.getServer());
        List<String> found = store.matching(prefix);
        if (found.size() != 1) {
            source.sendFailure(Component.translatable(found.isEmpty() ? "commands.acoustic_architect.disc.forget.unknown"
                    : "commands.acoustic_architect.disc.forget.ambiguous", prefix));
            return 0;
        }
        String sha = found.get(0);
        store.forget(sha);
        source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.disc.forget.done",
                CommandArgs.shortHash(sha)), true);
        return 1;
    }

    private static int discGive(CommandSourceStack source, ServerPlayer target, String query) {
        String sha = resolveTrack(source, query);
        if (sha == null) {
            return 0;
        }
        ZoneService.Result result = DiscService.give(target, sha, source.getTextName());
        if (!result.success()) {
            source.sendFailure(Component.translatable(result.key(), result.args().toArray()));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(result.key(), result.args().toArray()), true);
        return 1;
    }

    // ---- tutorial ----

    /** Suggests the chapter ids of the tutorial shipped in the mod (prefix-matched). */
    private static final SuggestionProvider<CommandSourceStack> TUTORIAL_CHAPTERS = (ctx, builder) -> {
        String typed = builder.getRemaining();
        for (String id : TutorialIndex.builtinChapterIds()) {
            if (CommandArgs.matchesPrefix(id, typed)) {
                builder.suggest(id);
            }
        }
        return builder.buildFuture();
    };

    /** {@code tutorial [chapter]}: for any player. The server only tells the client to open its screen. */
    private static LiteralArgumentBuilder<CommandSourceStack> tutorialNode() {
        return Commands.literal("tutorial")
                .executes(ctx -> tutorial(ctx.getSource(), ""))
                .then(Commands.argument("chapter", StringArgumentType.word())
                        .suggests(TUTORIAL_CHAPTERS)
                        .executes(ctx -> tutorial(ctx.getSource(), StringArgumentType.getString(ctx, "chapter"))));
    }

    private static int tutorial(CommandSourceStack source, String chapter) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!chapter.isEmpty() && !TutorialIndex.builtinChapterIds().contains(chapter)) {
            source.sendFailure(Component.translatable("commands.acoustic_architect.tutorial.unknown", chapter));
            return 0;
        }
        AANetwork.sendTo(player, new OpenTutorial(chapter));
        return 1;
    }

    // ---- play / stop ----

    private static final int MAX_SUGGESTIONS = 50;

    /** Suggests ids of bindings in the source's dimension (prefix-matched, capped), labelled with their names. */
    private static final SuggestionProvider<CommandSourceStack> BINDING_IDS = (ctx, builder) -> {
        String typed = builder.getRemaining();
        int added = 0;
        for (AcousticBinding b : AcousticSavedData.get(ctx.getSource().getLevel()).bindings().values()) {
            String id = b.id().toString();
            if (CommandArgs.matchesPrefix(id, typed)) {
                builder.suggest(id, Component.literal(b.label()));
                if (++added >= MAX_SUGGESTIONS) {
                    break;
                }
            }
        }
        return builder.buildFuture();
    };

    /**
     * Fires a binding's cue as if its trigger happened, ignoring the cooldown. Without {@code targets} it goes to
     * whoever {@link CueSender#play} would reach in the binding's dimension.
     */
    private static int play(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> targets, Vec3 at) {
        CommandSourceStack source = ctx.getSource();
        UUID id = UuidArgument.getUuid(ctx, "binding");
        ServerLevel level = null;
        AcousticBinding binding = null;
        for (ServerLevel candidate : source.getServer().getAllLevels()) {
            binding = AcousticSavedData.get(candidate).getBinding(id);
            if (binding != null) {
                level = candidate;
                break;
            }
        }
        if (binding == null) {
            source.sendFailure(Component.translatable("commands.acoustic_architect.play.unknown", id.toString()));
            return 0;
        }
        BindingTrigger trigger = CommandArgs.pickTrigger(binding.triggersMask());
        int entityId = -1;
        Vec3 pos = at;
        if (binding.target() instanceof BindingTarget.Entity entityTarget) {
            Entity entity = level.getEntity(entityTarget.uuid());
            if (entity != null) {
                entityId = entity.getId();
                if (pos == null) {
                    pos = entity.position();
                }
            }
        }
        if (pos == null && binding.target() instanceof BindingTarget.Block block) {
            pos = new Vec3(block.x() + 0.5, block.y() + 0.5, block.z() + 0.5);
        }
        if (pos == null && binding.target() instanceof BindingTarget.World world && !world.isDimensionWide()) {
            pos = new Vec3(world.x() + 0.5, world.y() + 0.5, world.z() + 0.5);
        }
        if (pos == null) {
            pos = source.getPosition();
        }
        int analog = CommandArgs.analogPower(trigger);
        if (targets == null) {
            CueSender.play(level, binding, trigger, pos.x, pos.y, pos.z, entityId, analog);
            source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.play.done",
                    shortId(id)), true);
            return 1;
        }
        PlayBindingCue message = new PlayBindingCue(binding, trigger, pos.x, pos.y, pos.z, entityId, analog);
        for (ServerPlayer target : targets) {
            AANetwork.sendTo(target, message);
        }
        int count = targets.size();
        source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.play.done_targets",
                shortId(id), count), true);
        return count;
    }

    private static int stop(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> targets) {
        CommandSourceStack source = ctx.getSource();
        UUID id = UuidArgument.getUuid(ctx, "binding");
        if (targets == null) {
            for (ServerLevel level : source.getServer().getAllLevels()) {
                CueSender.stop(level, id);
            }
            source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.stop.done", shortId(id)), true);
            return 1;
        }
        StopBindingCue message = new StopBindingCue(id);
        for (ServerPlayer target : targets) {
            AANetwork.sendTo(target, message);
        }
        int count = targets.size();
        source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.stop.done_targets",
                shortId(id), count), true);
        return count;
    }

    // ---- audio list / gc ----

    /** Cues of every zone and binding in every dimension. */
    private static List<SoundCueProfile> allCues(MinecraftServer server) {
        List<SoundCueProfile> cues = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            AcousticSavedData data = AcousticSavedData.get(level);
            for (AcousticZone zone : data.zones().values()) {
                cues.add(zone.cue());
            }
            for (AcousticBinding binding : data.bindings().values()) {
                cues.add(binding.cue());
            }
        }
        return cues;
    }

    private static int audioListOf(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        int count = 0;
        for (GameProfile profile : GameProfileArgument.getGameProfiles(ctx, "player")) {
            count += audioList(ctx.getSource(), profile);
        }
        return count;
    }

    private static int audioList(CommandSourceStack source, GameProfile only) {
        AudioService audio = AudioService.current();
        if (audio == null) {
            source.sendFailure(Component.translatable("commands.acoustic_architect.quota.unavailable"));
            return 0;
        }
        Map<String, Integer> refs = AudioGc.referenceCounts(allCues(source.getServer()));
        Set<String> onDiscs = DiscHashes.get(source.getServer()).snapshot();
        Set<String> mine = only == null ? null : audio.claimedBy(only.getId());
        List<LibraryIndex.Entry> entries = new ArrayList<>();
        for (LibraryIndex.Entry e : audio.libraryEntries()) {
            if (mine == null || mine.contains(e.sha256())) {
                entries.add(e);
            }
        }
        source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.audio.list.header",
                entries.size()), false);
        int shown = 0;
        for (LibraryIndex.Entry e : entries) {
            if (shown++ >= MAX_LISTED) {
                int more = entries.size() - MAX_LISTED;
                source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.list.more", more), false);
                break;
            }
            int used = refs.getOrDefault(e.sha256(), 0);
            MutableComponent line = Component.translatable("commands.acoustic_architect.audio.list.entry",
                    CommandArgs.shortHash(e.sha256()), e.displayName(), e.ownerName(), megabytes(e.sizeBytes()), used);
            line.withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    Component.literal(e.sha256()))));
            if (onDiscs.contains(e.sha256())) {
                line.append(Component.translatable("commands.acoustic_architect.audio.list.on_discs"));
            }
            source.sendSuccess(() -> line, false);
        }
        return entries.size();
    }

    private static int audioGc(CommandSourceStack source, boolean confirm) {
        AudioService audio = AudioService.current();
        if (audio == null) {
            source.sendFailure(Component.translatable("commands.acoustic_architect.quota.unavailable"));
            return 0;
        }
        // Recomputed on every run, including confirm, so anything referenced since the preview is kept.
        List<String> doomed = AudioGc.unreferenced(audio.storedHashes(),
                AudioGc.withDiscs(AudioGc.referencedHashes(allCues(source.getServer())),
                        DiscHashes.get(source.getServer()).snapshot()), audio.activeUploadHashes());
        if (doomed.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.audio.gc.none"), false);
            return 0;
        }
        if (!confirm) {
            long bytes = 0;
            int shown = 0;
            for (String sha : doomed) {
                bytes += audio.sizeOf(sha);
                if (shown++ < MAX_LISTED) {
                    LibraryIndex.Entry e = audio.libraryEntry(sha);
                    Component line = Component.translatable("commands.acoustic_architect.audio.gc.entry",
                            CommandArgs.shortHash(sha), e == null ? "?" : e.displayName(),
                            e == null ? "?" : e.ownerName(), megabytes(audio.sizeOf(sha)));
                    source.sendSuccess(() -> line, false);
                }
            }
            if (doomed.size() > MAX_LISTED) {
                int more = doomed.size() - MAX_LISTED;
                source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.list.more", more), false);
            }
            int count = doomed.size();
            String size = megabytes(bytes);
            source.sendSuccess(() -> Component.translatable("commands.acoustic_architect.audio.gc.preview", count,
                    size).append(" ").append(Component.translatable("commands.acoustic_architect.audio.gc.confirm")
                    .withStyle(style -> style.withColor(ChatFormatting.RED).withUnderlined(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,
                                    "/acoustic audio gc confirm")))), false);
            return count;
        }
        audio.deleteFiles(doomed, result -> {
            Component message = Component.translatable("commands.acoustic_architect.audio.gc.done", result.deleted(),
                    megabytes(result.freedBytes()), result.failed());
            source.sendSuccess(() -> message, true);
        });
        return doomed.size();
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
            appendConditions(line, zone.conditions());
            if (canTeleport) {
                line.append(" ").append(teleportLink((s.minX() + s.maxX() + 1) / 2.0, s.minY(),
                        (s.minZ() + s.maxZ() + 1) / 2.0));
            }
            if (ZoneRules.mayModify(zone.ownerUuid(), zone.editors(), player.getUUID(), permission)) {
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
            appendConditions(line, binding.conditions());
            if (canTeleport && binding.target() instanceof BindingTarget.Block block) {
                line.append(" ").append(teleportLink(block.x() + 0.5, block.y(), block.z() + 0.5));
            }
            if (ZoneRules.mayModify(binding.ownerUuid(), binding.editors(), player.getUUID(), permission)) {
                line.append(" ").append(deleteLink(binding.id()));
            }
            source.sendSuccess(() -> line, false);
        }
        return zones.size() + bindings.size();
    }

    /** Adds a readable note when the entry has a score or advancement condition (the ones only commands can set). */
    private static void appendConditions(MutableComponent line, Conditions c) {
        if (!c.hasServerPredicates()) {
            return;
        }
        MutableComponent parts = Component.empty();
        ScoreCondition score = c.score();
        if (score != null) {
            Component holder = score.isOwn()
                    ? Component.translatable("commands.acoustic_architect.list.condition.holder_self")
                    : Component.literal(score.holder());
            parts.append(Component.translatable("commands.acoustic_architect.list.condition.score",
                    score.objective(), holder, score.min(), score.max()));
        }
        if (c.advancement() != null) {
            if (score != null) {
                parts.append("; ");
            }
            parts.append(Component.translatable(c.advancementDone()
                    ? "commands.acoustic_architect.list.condition.advancement_done"
                    : "commands.acoustic_architect.list.condition.advancement_not_done", c.advancement().toString()));
        }
        line.append(" ").append(Component.translatable("commands.acoustic_architect.list.conditions", parts)
                .withStyle(ChatFormatting.YELLOW));
    }

    private static Component targetText(BindingTarget target) {
        if (target instanceof BindingTarget.Block block) {
            return Component.translatable("commands.acoustic_architect.target.block", block.x(), block.y(), block.z());
        }
        if (target instanceof BindingTarget.Entity entity) {
            return Component.translatable("commands.acoustic_architect.target.entity", shortId(entity.uuid()));
        }
        if (target instanceof BindingTarget.World world) {
            return world.isDimensionWide() ? Component.translatable("commands.acoustic_architect.target.world_all")
                    : Component.translatable("commands.acoustic_architect.target.world", world.radius(), world.x(),
                    world.y(), world.z());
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
