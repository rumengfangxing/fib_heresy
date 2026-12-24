package com.fib_heresy.entity;

import com.Harbinger.Spore.Sentities.Utility.ScentEntity;
import com.fib_heresy.event.DisorientationEvents;
import com.fib_heresy.registry.HeresyTags;
import com.fib_heresy.registry.ModSounds;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

import java.util.List;

/**
 * 致幻毒气 (Hallucinogenic Gas) — Pale rose-pink variant of Spore's {@link ScentEntity}.
 * Retains full ScentEntity summoning/overcharge behavior while inflicting {@code [迷乱]}
 * on approaching non-infected living entities, then dissipating immediately with a recolored
 * burst matching Spore's original gas vanish.
 */
public class HallucinogenicGasEntity extends ScentEntity {
    public static final double TRIGGER_RADIUS = 3.5D;
    public static final int BASE_DISORIENTATION_TICKS = 160; // 8 seconds

    private static final DustParticleOptions PALE_PINK_GAS =
            new DustParticleOptions(new Vector3f(0.95F, 0.68F, 0.80F), 1.65F);
    private static final DustParticleOptions EERIE_LAVENDER_GAS =
            new DustParticleOptions(new Vector3f(0.84F, 0.72F, 0.92F), 1.35F);
    private static final DustParticleOptions OVERCHARGED_PINK_GAS =
            new DustParticleOptions(new Vector3f(0.98F, 0.56F, 0.76F), 1.85F);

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

        // Client side: mirror ScentEntity gentle float while replacing green/red particles with pale pink gas
        if (!this.onGround() && this.getDeltaMovement().y < 0.0D) {
            this.setDeltaMovement(this.getDeltaMovement().multiply(1.0D, 0.6D, 1.0D));
        }

        if (this.tickCount % 2 == 0) {
            DustParticleOptions primary = this.getOvercharged() ? OVERCHARGED_PINK_GAS : PALE_PINK_GAS;
            for (int i = 0; i < 3; i++) {
                double ox = (this.random.nextDouble() - 0.5D) * 1.4D;
                double oy = this.random.nextDouble() * 1.1D;
                double oz = (this.random.nextDouble() - 0.5D) * 1.4D;
                this.level().addParticle(
                        i == 2 ? EERIE_LAVENDER_GAS : primary,
                        this.getX() + ox,
                        this.getY() + 0.15D + oy,
                        this.getZ() + oz,
                        (this.random.nextDouble() - 0.5D) * 0.02D,
                        0.025D + this.random.nextDouble() * 0.02D,
                        (this.random.nextDouble() - 0.5D) * 0.02D
                );
            }
            if (this.random.nextInt(3) == 0) {
                this.level().addParticle(
                        ParticleTypes.MYCELIUM,
                        this.getX() + (this.random.nextDouble() - 0.5D) * 1.2D,
                        this.getY() + 0.2D + this.random.nextDouble() * 0.9D,
                        this.getZ() + (this.random.nextDouble() - 0.5D) * 1.2D,
                        0.0D, 0.02D, 0.0D
                );
            }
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
            serverLevel.sendParticles(PALE_PINK_GAS, this.getX(), this.getY() + 0.6D, this.getZ(),
                    28, 0.85D, 0.65D, 0.85D, 0.06D);
            serverLevel.sendParticles(EERIE_LAVENDER_GAS, this.getX(), this.getY() + 0.7D, this.getZ(),
                    18, 0.95D, 0.75D, 0.95D, 0.05D);
            serverLevel.sendParticles(ParticleTypes.MYCELIUM, this.getX(), this.getY() + 0.5D, this.getZ(),
                    14, 0.7D, 0.5D, 0.7D, 0.04D);
        }
        this.playSound(ModSounds.SHADOW_AMBIENT.get(), 0.85F, 1.38F);
    }
}
