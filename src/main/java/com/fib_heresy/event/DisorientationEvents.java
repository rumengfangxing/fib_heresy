package com.fib_heresy.event;

import com.Harbinger.Spore.Core.Seffects;
import com.fib_heresy.FibHeresy;
import com.fib_heresy.registry.ModEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Handles server-side {@code [迷乱]} mechanics:
 * <ul>
 *   <li>Multiplies Disorientation duration by Spore's MADNESS display level when MADNESS >= II
 *       (MADNESS I is exempt, MADNESS II -> x2, MADNESS III -> x3, etc.).</li>
 *   <li>Pauses AI on non-player {@link Mob}s for the duration of Disorientation, persisting a
 *       marker in NBT so AI is always cleanly restored after reload/expiry without unfreezing
 *       naturally NoAI mobs.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FibHeresy.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DisorientationEvents {
    private static final String NBT_PAUSED_AI = "fib_heresy_disorientation_paused_ai";
    private static final int MAX_SCALED_DURATION = 6000;
    private static final ThreadLocal<Boolean> SCALING_GUARD = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private DisorientationEvents() {}

    /**
     * Applies Disorientation to {@code target}, multiplying duration by Spore MADNESS level
     * starting from MADNESS II (level 2 -> x2, level 3 -> x3; MADNESS I is exempt).
     */
    public static void applyDisorientation(LivingEntity target, int baseDurationTicks, int amplifier, Entity source) {
        if (target.level().isClientSide) {
            return;
        }
        int scaledDuration = computeScaledDuration(target, baseDurationTicks);
        SCALING_GUARD.set(Boolean.TRUE);
        try {
            target.addEffect(
                    new MobEffectInstance(ModEffects.DISORIENTATION.get(), scaledDuration, amplifier, false, true, true),
                    source
            );
        } finally {
            SCALING_GUARD.set(Boolean.FALSE);
        }
    }

    public static int computeScaledDuration(LivingEntity target, int baseDurationTicks) {
        MobEffectInstance madness = target.getEffect(Seffects.MADNESS.get());
        if (madness == null) {
            return baseDurationTicks;
        }
        int madnessLevel = madness.getAmplifier() + 1;
        // Madness I (level 1) is exempt; Madness II+ multiplies duration by display level
        if (madnessLevel <= 1) {
            return baseDurationTicks;
        }
        long scaled = (long) baseDurationTicks * (long) madnessLevel;
        return (int) Math.min(MAX_SCALED_DURATION, scaled);
    }

    /**
     * Ensures external sources (e.g. /effect give or potions) also honor the MADNESS II+ multiplier.
     */
    @SubscribeEvent
    public static void onEffectAdded(MobEffectEvent.Added event) {
        if (Boolean.TRUE.equals(SCALING_GUARD.get())) {
            return;
        }
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        MobEffectInstance incoming = event.getEffectInstance();
        if (incoming.getEffect() != ModEffects.DISORIENTATION.get()) {
            return;
        }
        int baseDuration = incoming.getDuration();
        if (baseDuration <= 0) {
            return;
        }
        int scaled = computeScaledDuration(entity, baseDuration);
        if (scaled > baseDuration) {
            SCALING_GUARD.set(Boolean.TRUE);
            try {
                entity.addEffect(new MobEffectInstance(
                        ModEffects.DISORIENTATION.get(),
                        scaled,
                        incoming.getAmplifier(),
                        incoming.isAmbient(),
                        incoming.isVisible(),
                        incoming.showIcon()
                ), event.getEffectSource());
            } finally {
                SCALING_GUARD.set(Boolean.FALSE);
            }
        }
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !(entity instanceof Mob mob)) {
            return;
        }

        CompoundTag data = mob.getPersistentData();
        boolean disoriented = mob.hasEffect(ModEffects.DISORIENTATION.get());
        boolean pausedByUs = data.getBoolean(NBT_PAUSED_AI);

        if (disoriented) {
            if (!pausedByUs && !mob.isNoAi()) {
                data.putBoolean(NBT_PAUSED_AI, true);
                mob.getNavigation().stop();
                mob.setTarget(null);
                mob.setNoAi(true);
            } else if (pausedByUs) {
                mob.getNavigation().stop();
                mob.setTarget(null);
            }
        } else if (pausedByUs) {
            mob.setNoAi(false);
            data.remove(NBT_PAUSED_AI);
        }
    }
}
