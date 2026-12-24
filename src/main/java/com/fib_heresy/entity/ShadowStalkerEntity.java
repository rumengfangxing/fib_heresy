package com.fib_heresy.entity;

import com.Harbinger.Spore.Core.Seffects;
import com.Harbinger.Spore.Sentities.BaseEntities.EvolvedInfected;
import com.fib_heresy.registry.ModSounds;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 掠影者 (Shadow Stalker) — EvolvedInfected Enderman hybrid.
 * Applies Spore MYCELIUM infection on melee hit; sensitive to water and leaves a Spore toxic gas
 * cloud behind when teleporting away from water damage.
 */
public class ShadowStalkerEntity extends EvolvedInfected implements GeoEntity {
    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("animation.shadow_stalker.idle");
    private static final RawAnimation WALK_ANIM = RawAnimation.begin().thenLoop("animation.shadow_stalker.walk");
    private static final RawAnimation CHASE_ANIM = RawAnimation.begin().thenLoop("animation.shadow_stalker.chase");
    private static final RawAnimation ATTACK_ANIM = RawAnimation.begin().thenPlay("animation.shadow_stalker.attack");

    private static final EntityDataAccessor<Boolean> DATA_CHASING =
            SynchedEntityData.defineId(ShadowStalkerEntity.class, EntityDataSerializers.BOOLEAN);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int teleportCooldown = 0;
    private int chaseSoundCooldown = 0;

    public ShadowStalkerEntity(EntityType<? extends EvolvedInfected> type, Level level) {
        super(type, level);
        this.setMaxUpStep(1.0F);
        this.setPathfindingMalus(BlockPathTypes.WATER, -1.0F);
        this.xpReward = 14;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createMobAttributes()
                .add(Attributes.MAX_HEALTH, 65.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.34D)
                .add(Attributes.ATTACK_DAMAGE, 9.0D)
                .add(Attributes.FOLLOW_RANGE, 48.0D)
                .add(Attributes.ARMOR, 4.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.25D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_CHASING, false);
    }

    public boolean isChasing() {
        return this.entityData.get(DATA_CHASING);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15D, false));
        this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 1.0D));
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        boolean hit = super.doHurtTarget(target);
        if (hit && target instanceof LivingEntity living) {
            living.addEffect(new MobEffectInstance(Seffects.MYCELIUM.get(), 240, 0), this);
        }
        return hit;
    }

    @Override
    protected void customServerAiStep() {
        if (this.isSensitiveToWater() && this.isInWaterRainOrBubble() && this.tickCount % 20 == 0) {
            this.hurt(this.damageSources().drown(), 1.0F);
        }
        super.customServerAiStep();
    }

    @Override
    public boolean isSensitiveToWater() {
        return true;
    }

    @Override
    public void setTarget(LivingEntity target) {
        boolean newlyLocked = target != null && this.getTarget() != target;
        super.setTarget(target);
        if (!this.level().isClientSide && newlyLocked && this.chaseSoundCooldown <= 0) {
            this.playSound(ModSounds.SHADOW_CHASE.get(), 1.0F, 0.92F + this.random.nextFloat() * 0.16F);
            this.chaseSoundCooldown = 160;
        }
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (this.teleportCooldown > 0) {
            this.teleportCooldown--;
        }
        if (!this.level().isClientSide) {
            this.entityData.set(DATA_CHASING, this.getTarget() != null);
        }
        if (this.chaseSoundCooldown > 0) {
            this.chaseSoundCooldown--;
        }
        if (!this.level().isClientSide && this.teleportCooldown <= 0) {
            LivingEntity target = this.getTarget();
            if (target != null && this.distanceToSqr(target) > 144.0D && this.random.nextInt(40) == 0) {
                ShadowAbilityUtil.tryRandomTeleport(this, 10.0D);
                this.teleportCooldown = 100;
            }
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.isInvulnerableTo(source)) {
            return false;
        }
        boolean inWaterOrRain = this.isInWaterRainOrBubble();
        double oldX = this.getX();
        double oldY = this.getY();
        double oldZ = this.getZ();

        boolean result = super.hurt(source, amount);
        if (!this.level().isClientSide && result && inWaterOrRain) {
            if (ShadowAbilityUtil.tryRandomTeleport(this, 16.0D)) {
                ShadowAbilityUtil.spawnSporeToxicCloud(this.level(), oldX, oldY, oldZ, this, 3.2F, 160);
            }
        }
        return result;
    }

    private boolean isVisuallyMoving(boolean stateMoving) {
        return stateMoving
                || this.getDeltaMovement().horizontalDistanceSqr() > 1.0E-4D
                || this.walkAnimation.speed() > 0.05F;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 3, state -> {
            if (this.swinging) {
                return state.setAndContinue(ATTACK_ANIM);
            }
            if (isVisuallyMoving(state.isMoving())) {
                return state.setAndContinue(this.isChasing() ? CHASE_ANIM : WALK_ANIM);
            }
            return state.setAndContinue(IDLE_ANIM);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return ModSounds.SHADOW_AMBIENT.get();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return ModSounds.SHADOW_HURT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return ModSounds.SHADOW_DEATH.get();
    }
}
