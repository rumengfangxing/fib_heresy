package com.fib_heresy.entity;

import com.Harbinger.Spore.Sentities.Utility.ScentEntity;
import com.fib_heresy.event.DisorientationEvents;
import com.fib_heresy.registry.HeresyTags;
import com.fib_heresy.registry.ModParticles;
import com.fib_heresy.registry.ModSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * 致幻毒气 (Hallucinogenic Gas) — Pale rose-pink recolor of Spore's {@link ScentEntity}.
 * Retains full ScentEntity summoning/overcharge behavior and renders using our 1:1 recolored
 * {@link ModParticles#HALLUCINOGENIC_SPORE} (derived directly from Spore's {@code spore_4.png}),
 * inflicting {@code [迷乱]} on approaching non-infected living entities before dissipating.
 */
public class HallucinogenicGasEntity extends ScentEntity {
    public static final double TRIGGER_RADIUS = 3.5D;
    public static final int BASE_DISORIENTATION_TICKS = 160; // 8 seconds

    private boolean hallucinationTriggered = false;

    public HallucinogenicGasEntity(EntityType<? extends ScentEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide || this.hallucinationTriggered || !this.isAlive()) {
            return;
        }
        if (this.tickCount % 4 != 0) {
            return;
        }

        AABB searchBox = this.getBoundingBox().inflate(TRIGGER_RADIUS);
        List<LivingEntity> candidates = this.level().getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                this::isValidDisorientationTarget
        );

        if (!candidates.isEmpty()) {
            this.hallucinationTriggered = true;
            for (LivingEntity target : candidates) {
                DisorientationEvents.applyDisorientation(target, BASE_DISORIENTATION_TICKS, 0, this);
            }
            this.emitDissipationBurst();
            this.discard();
        }
    }

    @Override
    public void aiStep() {
        if (!this.level().isClientSide) {
            super.aiStep();
            return;
        }

        // Mirror ScentEntity gentle float and emit denser recolored Spore gas sprites
        if (!this.onGround() && this.getDeltaMovement().y < 0.0D) {
            this.setDeltaMovement(this.getDeltaMovement().multiply(1.0D, 0.6D, 1.0D));
        }

        int count = this.getOvercharged() ? 6 : 4;
        for (int i = 0; i < count; i++) {
            double ox = (this.random.nextDouble() - 0.5D) * 1.45D;
            double oy = this.random.nextDouble() * 1.15D;
            double oz = (this.random.nextDouble() - 0.5D) * 1.45D;
            this.level().addParticle(
                    ModParticles.HALLUCINOGENIC_SPORE.get(),
                    this.getX() + ox,
                    this.getY() + 0.12D + oy,
                    this.getZ() + oz,
                    (this.random.nextDouble() - 0.5D) * 0.035D,
                    0.035D + this.random.nextDouble() * 0.028D,
                    (this.random.nextDouble() - 0.5D) * 0.035D
            );
        }
    }

    private boolean isValidDisorientationTarget(LivingEntity entity) {
        if (entity == this || !entity.isAlive() || entity.isSpectator()) {
            return false;
        }
        if (entity instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        return !HeresyTags.isInfectedFaction(entity);
    }

    private void emitDissipationBurst() {
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    ModParticles.HALLUCINOGENIC_SPORE.get(),
                    this.getX(), this.getY() + 0.55D, this.getZ(),
                    42, 0.85D, 0.60D, 0.85D, 0.08D
            );
        }
        this.playSound(ModSounds.SHADOW_AMBIENT.get(), 0.85F, 1.38F);
    }
}
