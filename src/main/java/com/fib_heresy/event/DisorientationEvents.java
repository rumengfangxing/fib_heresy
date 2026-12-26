package com.fib_heresy.event;

import com.Harbinger.Spore.Core.Seffects;
import com.fib_heresy.FibHeresy;
import com.fib_heresy.network.ModNetwork;
import com.fib_heresy.registry.ModEffects;
import com.fib_heresy.registry.ModParticles;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * Handles server-side {@code [迷乱]} (Disorientation) mechanics:
 * <ul>
 *   <li>Multiplies Disorientation duration by Spore's MADNESS display level when MADNESS >= II
 *       (MADNESS I is exempt, MADNESS II -> x2, MADNESS III -> x3, etc.).</li>
 *   <li>Syncs Disorientation presence on all living entities to tracking clients via
 *       {@link ModNetwork#syncDisorientedState(LivingEntity, boolean)} so disoriented mobs
 *       and teammates reliably qualify as camera splice hosts.</li>
 *   <li>Dazes non-player {@link Mob}s without using {@code setNoAi(true)} (preserving gravity,
 *       knockback, and world physics): applies a transient -85% movement speed modifier, blocks
 *       aggro targeting, makes them look around randomly, and emits head-level pink spore cues.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FibHeresy.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DisorientationEvents {
    private static final String LEGACY_NBT_PAUSED_AI = "fib_heresy_disorientation_paused_ai";
    private static final UUID DAZED_SLOW_UUID = UUID.fromString("9c3c0e2a-4d7f-4a8e-b7b1-5e6c8a2d1f40");
    private static final AttributeModifier DAZED_SLOW_MODIFIER = new AttributeModifier(
            DAZED_SLOW_UUID,
            "fib_heresy_disorientation_daze",
            -0.85D,
            AttributeModifier.Operation.MULTIPLY_TOTAL
    );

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
            ModNetwork.syncDisorientedState(target, true);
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
        if (madnessLevel <= 1) {
            return baseDurationTicks;
        }
        long scaled = (long) baseDurationTicks * (long) madnessLevel;
        return (int) Math.min(MAX_SCALED_DURATION, scaled);
    }

    /**
     * Honors MADNESS II+ scaling for external sources (/effect, potions) and syncs client tracking.
     */
    @SubscribeEvent
    public static void onEffectAdded(MobEffectEvent.Added event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        MobEffectInstance incoming = event.getEffectInstance();
        if (incoming.getEffect() != ModEffects.DISORIENTATION.get()) {
            return;
        }

        if (!Boolean.TRUE.equals(SCALING_GUARD.get())) {
            int baseDuration = incoming.getDuration();
            if (baseDuration > 0) {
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
        }
        ModNetwork.syncDisorientedState(entity, true);
    }

    @SubscribeEvent
    public static void onEffectRemove(MobEffectEvent.Remove event) {
        LivingEntity entity = event.getEntity();
        if (!entity.level().isClientSide && event.getEffect() == ModEffects.DISORIENTATION.get()) {
            ModNetwork.syncDisorientedState(entity, false);
            removeDazeModifier(entity);
        }
    }

    @SubscribeEvent
    public static void onEffectExpired(MobEffectEvent.Expired event) {
        LivingEntity entity = event.getEntity();
        MobEffectInstance inst = event.getEffectInstance();
        if (!entity.level().isClientSide && inst != null && inst.getEffect() == ModEffects.DISORIENTATION.get()) {
            ModNetwork.syncDisorientedState(entity, false);
            removeDazeModifier(entity);
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer
                && event.getTarget() instanceof LivingEntity target
                && target.hasEffect(ModEffects.DISORIENTATION.get())) {
            ModNetwork.syncDisorientedStateTo(viewer, target, true);
        }
    }

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity entity = event.getEntity();
        if (!entity.level().isClientSide
                && event.getNewTarget() != null
                && entity.hasEffect(ModEffects.DISORIENTATION.get())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }

        boolean disoriented = entity.hasEffect(ModEffects.DISORIENTATION.get());

        // External readability: emit subtle pale-pink head spores on disoriented entities
        if (disoriented
                && entity.level() instanceof ServerLevel serverLevel
                && ((entity.tickCount + entity.getId()) % 8 == 0)) {
            serverLevel.sendParticles(
                    ModParticles.HALLUCINOGENIC_SPORE.get(),
                    entity.getX(),
                    entity.getEyeY() + 0.15D,
                    entity.getZ(),
                    2,
                    entity.getBbWidth() * 0.35D,
                    0.18D,
                    entity.getBbWidth() * 0.35D,
                    0.015D
            );
        }

        if (!(entity instanceof Mob mob)) {
            return;
        }

        // Backward-compatibility cleanup for any mob frozen by an older jar's setNoAi(true)
        CompoundTag data = mob.getPersistentData();
        if (data.getBoolean(LEGACY_NBT_PAUSED_AI)) {
            mob.setNoAi(false);
            data.remove(LEGACY_NBT_PAUSED_AI);
        }

        if (disoriented) {
            applyDazeModifier(mob);
            mob.getNavigation().stop();
            if (mob.getTarget() != null) {
                mob.setTarget(null);
            }
            // Dazed head-wandering: look around aimlessly every 14 ticks instead of freezing like a statue
            if ((mob.tickCount + mob.getId()) % 14 == 0) {
                double angle = mob.getRandom().nextDouble() * Math.PI * 2.0D;
                double dist = 2.5D + mob.getRandom().nextDouble() * 3.0D;
                double lookX = mob.getX() + Math.cos(angle) * dist;
                double lookY = mob.getEyeY() + (mob.getRandom().nextDouble() - 0.45D) * 1.6D;
                double lookZ = mob.getZ() + Math.sin(angle) * dist;
                mob.getLookControl().setLookAt(lookX, lookY, lookZ, 22.0F, 22.0F);
            }
        } else {
            removeDazeModifier(mob);
        }
    }

    private static void applyDazeModifier(LivingEntity entity) {
        AttributeInstance speed = entity.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(DAZED_SLOW_UUID) == null) {
            speed.addTransientModifier(DAZED_SLOW_MODIFIER);
        }
    }

    private static void removeDazeModifier(LivingEntity entity) {
        AttributeInstance speed = entity.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(DAZED_SLOW_UUID) != null) {
            speed.removeModifier(DAZED_SLOW_UUID);
        }
    }
}
