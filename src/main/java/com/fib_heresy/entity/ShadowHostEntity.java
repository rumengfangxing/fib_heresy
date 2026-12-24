package com.fib_heresy.entity;

import com.Harbinger.Spore.Core.Seffects;
import com.Harbinger.Spore.Sentities.BaseEntities.Hyper;
import com.fib_heresy.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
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
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 寄影者 (Shadow Host) — Hyper Evolved Enderman entity.
 * Applies Spore MYCELIUM + CORROSION on melee hit; inherits water sensitivity + toxic gas on
 * water teleport, and gains a relentless phase-dodge mechanic:
 *  - Refills up to 3 dodge charges every 60 seconds (1200 ticks)
 *  - No internal trigger cooldown: can trigger all 3 dodges consecutively once each window ends
 *  - On incoming hit, splits visually into 3 widely-separated distorted translucent silhouettes
 *    and ignores all damage and knockback for 0.8 seconds (16 ticks).
 */
public class ShadowHostEntity extends Hyper implements GeoEntity {
    public static final int MAX_DODGE_CHARGES = 3;
    public static final int DODGE_REFILL_INTERVAL_TICKS = 1200; // 60 seconds (unchanged)
    public static final int DODGE_WINDOW_TICKS = 16;            // 0.8 seconds

    private static final EntityDataAccessor<Integer> DATA_DODGE_CHARGES =
            SynchedEntityData.defineId(ShadowHostEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_CHASING =
            SynchedEntityData.defineId(ShadowHostEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_DODGE_VISUAL_TICKS =
            SynchedEntityData.defineId(ShadowHostEntity.class, EntityDataSerializers.INT);

    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("animation.shadow_host.idle");
    private static final RawAnimation WALK_ANIM = RawAnimation.begin().thenLoop("animation.shadow_host.walk");
    private static final RawAnimation CHASE_ANIM = RawAnimation.begin().thenLoop("animation.shadow_host.chase");
    private static final RawAnimation ATTACK_ANIM = RawAnimation.begin().thenPlay("animation.shadow_host.attack");
    private static final RawAnimation DODGE_ANIM = RawAnimation.begin().thenPlay("animation.shadow_host.dodge_split");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private int dodgeRefillTimer = DODGE_REFILL_INTERVAL_TICKS;
    private int teleportCooldown = 0;
    private int chaseSoundCooldown = 0;

    public ShadowHostEntity(EntityType<? extends Hyper> type, Level level) {
        super(type, level);
        this.setMaxUpStep(1.25F);
        this.setPathfindingMalus(BlockPathTypes.WATER, -1.0F);
        this.xpReward = 28;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createMobAttributes()
                .add(Attributes.MAX_HEALTH, 120.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.37D)
                .add(Attributes.ATTACK_DAMAGE, 13.0D)
                .add(Attributes.FOLLOW_RANGE, 56.0D)
                .add(Attributes.ARMOR, 8.0D)
                .add(Attributes.ARMOR_TOUGHNESS, 4.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.45D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_DODGE_CHARGES, MAX_DODGE_CHARGES);
        this.entityData.define(DATA_DODGE_VISUAL_TICKS, 0);
        this.entityData.define(DATA_CHASING, false);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.2D, false));
        this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 1.0D));
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        boolean hit = super.doHurtTarget(target);
        if (hit && target instanceof LivingEntity living) {
            living.addEffect(new MobEffectInstance(Seffects.MYCELIUM.get(), 320, 1), this);
            living.addEffect(new MobEffectInstance(Seffects.CORROSION.get(), 120, 0), this);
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

    public int getDodgeCharges() {
        return this.entityData.get(DATA_DODGE_CHARGES);
    }

    public void setDodgeCharges(int charges) {
        this.entityData.set(DATA_DODGE_CHARGES, Math.max(0, Math.min(MAX_DODGE_CHARGES, charges)));
    }

    public int getDodgeVisualTicks() {
        return this.entityData.get(DATA_DODGE_VISUAL_TICKS);
    }

    public boolean isChasing() {
        return this.entityData.get(DATA_CHASING);
    }

    public boolean isInDodgeWindow() {
        return this.getDodgeVisualTicks() > 0;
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
            this.playSound(ModSounds.SHADOW_CHASE.get(), 1.2F, 0.72F + this.random.nextFloat() * 0.14F);
            this.chaseSoundCooldown = 160;
        }
    }

    @Override
    public void aiStep() {
        super.aiStep();

        if (!this.level().isClientSide) {
            int visual = this.entityData.get(DATA_DODGE_VISUAL_TICKS);
            if (visual > 0) {
                this.entityData.set(DATA_DODGE_VISUAL_TICKS, visual - 1);
            }

            this.entityData.set(DATA_CHASING, this.getTarget() != null);
            if (this.chaseSoundCooldown > 0) {
                this.chaseSoundCooldown--;
            }

            // Every 60 seconds, replenish dodge charges back up to MAX_DODGE_CHARGES (3)
            if (this.dodgeRefillTimer > 0) {
                this.dodgeRefillTimer--;
            } else {
                this.setDodgeCharges(MAX_DODGE_CHARGES);
                this.dodgeRefillTimer = DODGE_REFILL_INTERVAL_TICKS;
            }

            if (this.teleportCooldown > 0) {
                this.teleportCooldown--;
            } else {
                LivingEntity target = this.getTarget();
                if (target != null && this.distanceToSqr(target) > 121.0D && this.random.nextInt(32) == 0) {
                    ShadowAbilityUtil.tryRandomTeleport(this, 12.0D);
                    this.teleportCooldown = 80;
                }
            }
        }
    }

    @Override
    public void knockback(double strength, double x, double z) {
        if (this.isInDodgeWindow()) {
            return;
        }
        super.knockback(strength, x, z);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.isInvulnerableTo(source)) {
            return false;
        }

        if (this.isInDodgeWindow() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }

        // Consecutive phase-dodge with no 5s cooldown (skip drowning/water ticks)
        if (!this.level().isClientSide
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && !source.is(DamageTypeTags.IS_DROWNING)
                && amount > 0.0F
                && this.getDodgeCharges() > 0) {
            triggerPhaseDodge();
            return false;
        }

        boolean inWaterOrRain = this.isInWaterRainOrBubble();
        double oldX = this.getX();
        double oldY = this.getY();
        double oldZ = this.getZ();

        boolean result = super.hurt(source, amount);
        if (!this.level().isClientSide && result && inWaterOrRain) {
            if (ShadowAbilityUtil.tryRandomTeleport(this, 18.0D)) {
                ShadowAbilityUtil.spawnSporeToxicCloud(this.level(), oldX, oldY, oldZ, this, 4.0F, 200);
            }
        }
        return result;
    }

    private void triggerPhaseDodge() {
        this.setDodgeCharges(this.getDodgeCharges() - 1);
        this.entityData.set(DATA_DODGE_VISUAL_TICKS, DODGE_WINDOW_TICKS);

        this.playSound(ModSounds.SHADOW_DODGE.get(), 1.25F, 0.92F + this.random.nextFloat() * 0.16F);
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.REVERSE_PORTAL, this.getX(), this.getY() + 1.9D, this.getZ(), 32, 1.1D, 1.4D, 1.1D, 0.1D);
        }
        this.triggerAnim("action", "dodge_split");
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("DodgeCharges", this.getDodgeCharges());
        tag.putInt("DodgeRefillTimer", this.dodgeRefillTimer);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("DodgeCharges")) {
            this.setDodgeCharges(tag.getInt("DodgeCharges"));
        }
        if (tag.contains("DodgeRefillTimer")) {
            this.dodgeRefillTimer = tag.getInt("DodgeRefillTimer");
        }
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
        controllers.add(new AnimationController<>(this, "action", 0, state -> PlayState.STOP)
                .triggerableAnim("dodge_split", DODGE_ANIM));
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
