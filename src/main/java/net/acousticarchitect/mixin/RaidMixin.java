package net.acousticarchitect.mixin;

import net.acousticarchitect.server.trigger.WorldTriggerEvents;
import net.minecraft.world.entity.raid.Raid;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Raid start and end for world event bindings (Forge 1.20.1 has no raid events). The hooks sit on the rare field
 * writes, not on every raid tick: {@code started = true} when a wave spawns (a start only the first time), and
 * {@code status = ...} when an ongoing raid is won or lost; {@link Raid#stop()} of a started, still ongoing raid (it
 * timed out, left its village or the difficulty went peaceful) is an end too.
 */
@Mixin(Raid.class)
public abstract class RaidMixin {
    @Shadow
    public abstract boolean isStarted();

    @Shadow
    public abstract boolean isOver();

    @Shadow
    public abstract boolean isStopped();

    @Inject(method = "tick()V", at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/raid/Raid;started:Z", opcode = Opcodes.PUTFIELD))
    private void acoustic_architect$started(CallbackInfo ci) {
        if (!isStarted()) {
            WorldTriggerEvents.onRaid((Raid) (Object) this, true);
        }
    }

    @Inject(method = "tick()V", at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/raid/Raid;status:Lnet/minecraft/world/entity/raid/Raid$RaidStatus;",
            opcode = Opcodes.PUTFIELD))
    private void acoustic_architect$ended(CallbackInfo ci) {
        if (isStarted() && !isOver() && !isStopped()) {
            WorldTriggerEvents.onRaid((Raid) (Object) this, false);
        }
    }

    @Inject(method = "stop()V", at = @At("HEAD"))
    private void acoustic_architect$stopped(CallbackInfo ci) {
        if (isStarted() && !isOver() && !isStopped()) {
            WorldTriggerEvents.onRaid((Raid) (Object) this, false);
        }
    }
}
