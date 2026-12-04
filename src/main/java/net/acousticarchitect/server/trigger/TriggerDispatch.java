package net.acousticarchitect.server.trigger;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.minecraft.resources.ResourceLocation;

/** Pure matching of a trigger against bindings, with cooldowns. */
public final class TriggerDispatch {
    private TriggerDispatch() {
    }

    /**
     * Fires every binding in {@code bindings} that has {@code trigger} and is off cooldown.
     *
     * @param bindings the array from {@link BindingIndex#at(long)} (may be null)
     * @return the number of bindings fired
     */
    public static int fireAll(@Nullable AcousticBinding[] bindings, BindingTrigger trigger, long pos, int analogPower,
                              long gameTime, CooldownTracker cooldowns, TriggerSink sink) {
        if (bindings == null) {
            return 0;
        }
        int fired = 0;
        for (AcousticBinding b : bindings) {
            if (b.hasTrigger(trigger) && cooldowns.tryFire(b.id(), gameTime, b.cue().cooldownTicks())) {
                sink.fire(b, trigger, pos, analogPower);
                fired++;
            }
        }
        return fired;
    }

    /**
     * Like {@link #fireAll} for two triggers that happen together (opening a chest is both an interact and an
     * open): each binding is checked against its cooldown once, then fires every one of the two triggers it has.
     */
    public static int fireBoth(@Nullable AcousticBinding[] bindings, BindingTrigger a, BindingTrigger b, long pos,
                               long gameTime, CooldownTracker cooldowns, TriggerSink sink) {
        if (bindings == null) {
            return 0;
        }
        int fired = 0;
        for (AcousticBinding binding : bindings) {
            boolean hasA = binding.hasTrigger(a);
            boolean hasB = binding.hasTrigger(b);
            if ((hasA || hasB) && cooldowns.tryFire(binding.id(), gameTime, binding.cue().cooldownTicks())) {
                if (hasA) {
                    sink.fire(binding, a, pos, -1);
                    fired++;
                }
                if (hasB) {
                    sink.fire(binding, b, pos, -1);
                    fired++;
                }
            }
        }
        return fired;
    }

    /** True if an entity rule applies to an entity of this type and custom name. */
    public static boolean ruleMatches(BindingTarget.EntityRule rule, @Nullable ResourceLocation typeId,
                                      @Nullable String customName) {
        if (rule.entityType() != null && !rule.entityType().equals(typeId)) {
            return false;
        }
        return rule.customName() == null || rule.customName().equals(customName);
    }

    /**
     * Calls {@code action} for every binding that targets this entity (by UUID first, then by rule) and has
     * {@code trigger}. No cooldown is applied.
     */
    public static void forEachMatch(BindingIndex index, UUID entityUuid, @Nullable ResourceLocation typeId,
                                    @Nullable String customName, BindingTrigger trigger,
                                    Consumer<AcousticBinding> action) {
        AcousticBinding[] direct = index.forEntity(entityUuid);
        if (direct != null) {
            for (AcousticBinding b : direct) {
                if (b.hasTrigger(trigger)) {
                    action.accept(b);
                }
            }
        }
        for (int i = 0; i < index.entityRules().size(); i++) {
            AcousticBinding b = index.entityRules().get(i);
            if (b.hasTrigger(trigger) && b.target() instanceof BindingTarget.EntityRule rule
                    && ruleMatches(rule, typeId, customName)) {
                action.accept(b);
            }
        }
    }

    /** What the dispatcher may ask about the entity; only read when a rule with the trigger exists. */
    public interface EntityView {
        @Nullable
        ResourceLocation typeId();

        @Nullable
        String customName();
    }

    /** Receives each binding that matched an entity trigger and is off cooldown. */
    public interface EntitySink {
        void fire(AcousticBinding binding, BindingTrigger trigger);
    }

    /**
     * Fires the bindings matching an entity for {@code trigger} (by UUID first, then by rule), honouring cooldowns.
     * This runs for every hurt and death of every mob once the dimension has any entity binding, so it allocates
     * nothing: no lambdas, and the entity's type and name are read at most once and only if a rule has the trigger.
     *
     * @return the number fired
     */
    public static int fireEntity(BindingIndex index, UUID entityUuid, EntityView entity, BindingTrigger trigger,
                                 long gameTime, CooldownTracker cooldowns, EntitySink sink) {
        int fired = 0;
        AcousticBinding[] direct = index.forEntity(entityUuid);
        if (direct != null) {
            for (AcousticBinding b : direct) {
                if (b.hasTrigger(trigger) && cooldowns.tryFire(b.id(), gameTime, b.cue().cooldownTicks())) {
                    sink.fire(b, trigger);
                    fired++;
                }
            }
        }
        ObjectArrayList<AcousticBinding> rules = index.entityRules();
        boolean read = false;
        ResourceLocation typeId = null;
        String customName = null;
        for (int i = 0; i < rules.size(); i++) {
            AcousticBinding b = rules.get(i);
            if (!b.hasTrigger(trigger) || !(b.target() instanceof BindingTarget.EntityRule rule)) {
                continue;
            }
            if (!read) {
                typeId = entity.typeId();
                customName = entity.customName();
                read = true;
            }
            if (ruleMatches(rule, typeId, customName)
                    && cooldowns.tryFire(b.id(), gameTime, b.cue().cooldownTicks())) {
                sink.fire(b, trigger);
                fired++;
            }
        }
        return fired;
    }
}
