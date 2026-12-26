package com.fib_heresy.entity;

import com.Harbinger.Spore.Sentities.Utility.ScentEntity;
import com.fib_heresy.event.DisorientationEvents;
import com.fib_heresy.registry.HeresyTags;
import com.fib_heresy.registry.ModParticles;
import com.fib_heresy.registry.ModSounds;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * 致幻毒气 (Hallucinogenic Gas) — Pale rose-pink recolor of Spore's {@link ScentEntity}.
 * Retains full ScentEntity summoning/overcharge behavior and renders using our 1:1 recolored
 * {@link ModParticles#HALLUCINOGENIC_SPORE}.
 * <p>
 * When a non-infected player or hostile mob enters {@link #TRIGGER_RADIUS}, the gas enters a
 * 10-tick (0.50s) arming telegraph (inward-swirling particles + escalating pressurized hiss),
 * giving alert players a brief window to sprint clear before it bursts and inflicts {@code [迷乱]}.
 */
public class HallucinogenicGasEntity extends ScentEntity {
    public static final double TRIGGER_RADIUS = 3.5D;
    public static final int BASE_DISORIENTATION_TICKS = 160; // 8 seconds
    public static final int ARMING_DURATION_TICKS = 10;      // 0.50s readable telegraph

    private static final EntityDataAccessor<Integer> DATA_ARMING_TICKS =
            SynchedEntityData.defineId(HallucinogenicGasEntity.class, EntityDataSerializers.INT);

    private boolean hallucinationDetonated = false;

    public HallucinogenicGasEntity(EntityType<? extends ScentEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_ARMING_TICKS, 0);
    }

    public int getArmingTicks() {
        return this.entityData.get(DATA_ARMING_TICKS);
    }

    public void setArmingTicks(int ticks) {
        this.entityData.set(DATA_ARMING_TICKS, ticks);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide || this.hallucinationDetonated || !this.isAlive()) {
            return;
        }

        int arming = this.getArmingTicks();
        if (arming > 0) {
            int next = arming + 1;
            if (next > ARMING_DURATION_TICKS) {
                this.detonate();
            } else {
                this.setArmingTicks(next);
            }
            return;
        }

        if (this.tickCount % 4 != 0) {
            return;
        }

        AABB searchBox = this.getBoundingBox().inflate(TRIGGER_RADIUS);
        List<LivingEntity> triggers = this.level().getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                this::isTriggerEntity
        );

        if (!triggers.isEmpty()) {
            this.setArmingTicks(1);
            this.playSound(ModSounds.GAS_ARMING.get(), 0.95F, 0.96F + this.random.nextFloat() * 0.08F);
        }
    }

    private void detonate() {
        this.hallucinationDetonated = true;
        AABB burstBox = this.getBoundingBox().inflate(TRIGGER_RADIUS);
        List<LivingEntity> targets = this.level().getEntitiesOfClass(
                LivingEntity.class,
                burstBox,
                this::isValidDisorientationTarget
        );
        for (LivingEntity target : targets) {
            DisorientationEvents.applyDisorientation(target, BASE_DISORIENTATION_TICKS, 0, this);
        }
        this.emitDissipationBurst();
        this.discard();
    }

    @Override
    public void aiStep() {
        if (!this.level().isClientSide) {
            super.aiStep();
            return;
        }

        if (!this.onGround() && this.getDeltaMovement().y < 0.0D) {
            this.setDeltaMovement(this.getDeltaMovement().multiply(1.0D, 0.6D, 1.0D));
        }

        int arming = this.getArmingTicks();
        if (arming > 0) {
            // Telegraph: denser spores rush inward toward the core as pressure builds
            float frac = Math.min(1.0F, arming / (float) ARMING_DURATION_TICKS);
            double spread = 1.65D - frac * 0.75D;
            for (int i = 0; i < 8; i++) {
                double ox = (this.random.nextDouble() - 0.5D) * 2.0D * spread;
                double oy = this.random.nextDouble() * 1.15D;
                double oz = (this.random.nextDouble() - 0.5D) * 2.0D * spread;
                this.level().addParticle(
                        ModParticles.HALLUCINOGENIC_SPORE.get(),
                        this.getX() + ox,
                        this.getY() + 0.12D + oy,
                        this.getZ() + oz,
                        -ox * 0.14D,
                        0.025D + this.random.nextDouble() * 0.02D,
                        -oz * 0.14D
                );
            }
            return;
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

    /**
     * Only non-infected players and hostile mobs trip the trap — passive animals and villagers
     * won't accidentally waste the gas cloud.
     */
    private boolean isTriggerEntity(LivingEntity entity) {
        if (!isValidDisorientationTarget(entity)) {
            return false;
        }
        return entity instanceof Player || entity instanceof Enemy;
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
        this.playSound(ModSounds.GAS_BURST.get(), 1.0F, 0.94F + this.random.nextFloat() * 0.12F);
    }
}
