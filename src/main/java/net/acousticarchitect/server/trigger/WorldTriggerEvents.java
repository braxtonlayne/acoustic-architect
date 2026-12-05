package net.acousticarchitect.server.trigger;

import javax.annotation.Nullable;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.raid.Raid;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.SleepFinishedTimeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Fires world event bindings ({@code BindingTarget.World}). Every hook returns after one check when the dimension has
 * no world binding ({@link BindingIndex#hasWorldBindings()}). Nothing polls: thunder is one boolean compare per level
 * tick (the edge of {@code isThundering}), raids come from {@code RaidMixin}, the rest from Forge events.
 *
 * <ul>
 *   <li>RAID_START when a raid spawns its first wave, RAID_END when it is won, lost or abandoned after starting;
 *       positioned at the raid centre.</li>
 *   <li>THUNDER_START / THUNDER_END and NIGHT_SKIPPED belong to the whole dimension (every area matches).</li>
 *   <li>PLAYER_DEATH, PLAYER_RESPAWN (not the return from the End) and ADVANCEMENT_EARNED are positioned at the
 *       player.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID)
public final class WorldTriggerEvents {
    private WorldTriggerEvents() {
    }

    /** The event being dispatched, reused (server thread only) so firing allocates nothing but the packets. */
    private static final class WorldCue implements WorldTriggerDispatch.WorldSink {
        @Nullable
        ServerLevel level;
        boolean positioned;
        double x;
        double y;
        double z;

        @Override
        public void fire(AcousticBinding binding, BindingTrigger trigger) {
            CueSender.playWorld(level, binding, trigger, positioned, x, y, z);
        }
    }

    private static final WorldCue CUE = new WorldCue();

    /** Fires the dimension's world bindings for an event; returns at once when it has none. */
    static int dispatch(ServerLevel level, BindingTrigger trigger, boolean positioned, double x, double y, double z,
                        @Nullable ResourceLocation advancement, boolean displayed) {
        LevelTriggerState state = TriggerRegistry.of(level);
        BindingIndex index = state.data().bindings();
        if (!index.hasWorldBindings()) {
            return 0;
        }
        WorldCue cue = CUE;
        cue.level = level;
        cue.positioned = positioned;
        cue.x = x;
        cue.y = y;
        cue.z = z;
        try {
            return WorldTriggerDispatch.fire(index.worldBindings(), trigger, positioned, x, y, z, advancement,
                    displayed, state.data().groups(), level.getGameTime(), TriggerRegistry.cooldowns(),
                    CueSender.chanceRandom(), cue);
        } finally {
            cue.level = null;
        }
    }

    // ---- thunder ----

    /** One boolean compare per level tick: fires on the edges of {@code isThundering}. */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
            return;
        }
        LevelTriggerState state = TriggerRegistry.of(level);
        boolean now = level.isThundering();
        if (state.thunderEdge(now)) {
            dispatch(level, now ? BindingTrigger.THUNDER_START : BindingTrigger.THUNDER_END, false, 0, 0, 0, null,
                    false);
        }
    }

    // ---- night skipped ----

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSleepFinished(SleepFinishedTimeEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            dispatch(level, BindingTrigger.NIGHT_SKIPPED, false, 0, 0, 0, null, false);
        }
    }

    // ---- players ----

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            firePlayer(player, BindingTrigger.PLAYER_DEATH, null, false);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!event.isEndConquered() && event.getEntity() instanceof ServerPlayer player) {
            firePlayer(player, BindingTrigger.PLAYER_RESPAWN, null, false);
        }
    }

    @SubscribeEvent
    public static void onAdvancement(AdvancementEvent.AdvancementEarnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Advancement advancement = event.getAdvancement();
            firePlayer(player, BindingTrigger.ADVANCEMENT_EARNED, advancement.getId(),
                    advancement.getDisplay() != null);
        }
    }

    private static void firePlayer(ServerPlayer player, BindingTrigger trigger, @Nullable ResourceLocation advancement,
                                   boolean displayed) {
        dispatch(player.serverLevel(), trigger, true, player.getX(), player.getY(), player.getZ(), advancement,
                displayed);
    }

    // ---- raids (called by RaidMixin) ----

    /** A raid spawned its first wave ({@code started}) or ended after starting. */
    public static void onRaid(Raid raid, boolean started) {
        if (raid.getLevel() instanceof ServerLevel level) {
            BlockPos center = raid.getCenter();
            dispatch(level, started ? BindingTrigger.RAID_START : BindingTrigger.RAID_END, true,
                    center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5, null, false);
        }
    }
}
