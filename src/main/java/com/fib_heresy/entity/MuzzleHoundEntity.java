package com.fib_heresy.entity;

import com.Harbinger.Spore.Core.Seffects;
import com.Harbinger.Spore.Core.Sparticles;
import com.Harbinger.Spore.Sentities.BaseEntities.EvolvedInfected;
import com.fib_heresy.registry.ModSounds;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 铁嘴菌犬 (Muzzle Hound) — Mycelial-grafted military hound extending Spore's EvolvedInfected.
 * Features a riveted iron muzzle cage, 3 dorsal brass culture tubes, a telegraphed shield-break
 * lunge, and a rejection frenzy below 40% HP.
 */
public class MuzzleHoundEntity extends EvolvedInfected implements GeoEntity {
    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("animation.muzzle_hound.idle");
    private static final RawAnimation WALK_ANIM = RawAnimation.begin().thenLoop("animation.muzzle_hound.walk");
    private static final RawAnimation CHASE_ANIM = RawAnimation.begin().thenLoop("animation.muzzle_hound.chase");
    private static final RawAnimation WINDUP_ANIM = RawAnimation.begin().thenLoop("animation.muzzle_hound.windup");
    private static final RawAnimation ATTACK_ANIM = RawAnimation.begin().thenPlay("animation.muzzle_hound.attack");

    private static final EntityDataAccessor<Boolean> DATA_CHASING =
            SynchedEntityData.defineId(MuzzleHoundEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_WINDUP =
            SynchedEntityData.defineId(MuzzleHoundEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_FRENZY =
            SynchedEntityData.defineId(MuzzleHoundEntity.class, EntityDataSerializers.BOOLEAN);

    private static final int WINDUP_DURATION_TICKS = 10;
    private static final int LUNGE_ACTIVE_TICKS = 16;
    private static final int NORMAL_LUNGE_COOLDOWN = 180;
    private static final int FRENZY_LUNGE_COOLDOWN = 100;
    private static final int SHIELD_BREAK_TICKS = 80;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int windupTicks = 0;
    private int lungeActiveTicks = 0;
    private int lungeCooldown = 40;

    public MuzzleHoundEntity(EntityType<? extends EvolvedInfected> type, Level level) {
        super(type, level);
        this.setMaxUpStep(1.0F);
        this.xpReward = 12;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createMobAttributes()
                .add(Attributes.MAX_HEALTH, 48.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.36D)
                .add(Attributes.ATTACK_DAMAGE, 8.0D)
                .add(Attributes.FOLLOW_RANGE, 40.0D)
                .add(Attributes.ARMOR, 5.0D)
                .add(Attributes.ARMOR_TOUGHNESS, 1.5D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.30D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_CHASING, false);
        this.entityData.define(DATA_WINDUP, false);
        this.entityData.define(DATA_FRENZY, false);
    }

    public boolean isChasing() {
        return this.entityData.get(DATA_CHASING);
    }

    public boolean isWindingUp() {
        return this.entityData.get(DATA_WINDUP);
    }

    public boolean isFrenzied() {
        return this.entityData.get(DATA_FRENZY);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.25D, false));
        this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 1.0D));
    }

    @Override
    public void aiStep() {
        super.aiStep();

        if (this.level().isClientSide) {
            return;
        }

        boolean frenzied = this.getHealth() <= this.getMaxHealth() * 0.40F;
        this.entityData.set(DATA_FRENZY, frenzied);

        LivingEntity target = this.getTarget();
        this.entityData.set(DATA_CHASING, target != null);

        if (this.lungeCooldown > 0) {
            this.lungeCooldown--;
        }
        if (this.lungeActiveTicks > 0) {
            this.lungeActiveTicks--;
        }

        if (frenzied && this.tickCount % 12 == 0 && this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(Sparticles.SPORE_PARTICLE.get(),
                    this.getX(), this.getY() + 0.9D, this.getZ(),
                    2, 0.28D, 0.20D, 0.28D, 0.02D);
        }

        if (this.windupTicks > 0) {
            this.windupTicks--;
            this.getNavigation().stop();
            this.entityData.set(DATA_WINDUP, true);
            if (target != null) {
                this.getLookControl().setLookAt(target, 30.0F, 30.0F);
                if (this.windupTicks == 0) {
                    this.executeLunge(target, frenzied);
                }
            } else {
                this.windupTicks = 0;
                this.entityData.set(DATA_WINDUP, false);
            }
            return;
        }

        this.entityData.set(DATA_WINDUP, false);

        if (target != null && this.onGround() && this.lungeCooldown <= 0 && this.hasLineOfSight(target)) {
            double distSqr = this.distanceToSqr(target);
            if (distSqr >= 16.0D && distSqr <= 110.25D) {
                this.windupTicks = WINDUP_DURATION_TICKS;
                this.entityData.set(DATA_WINDUP, true);
                this.playSound(ModSounds.HOUND_LUNGE.get(), 1.0F, frenzied ? 1.08F : 0.94F);
                if (this.level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(Sparticles.SPORE_PARTICLE.get(),
                            this.getX(), this.getY() + 0.65D, this.getZ(),
                            6, 0.35D, 0.25D, 0.35D, 0.03D);
                }
            }
        }
    }

    private void executeLunge(LivingEntity target, boolean frenzied) {
        Vec3 dir = target.position().subtract(this.position());
        double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        if (horiz > 1.0E-4D) {
            double boost = frenzied ? 0.96D : 0.86D;
            this.setDeltaMovement(dir.x / horiz * boost, 0.32D, dir.z / horiz * boost);
            this.hasImpulse = true;
        }
        this.lungeActiveTicks = LUNGE_ACTIVE_TICKS;
        this.lungeCooldown = frenzied ? FRENZY_LUNGE_COOLDOWN : NORMAL_LUNGE_COOLDOWN;
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        boolean lungeHit = this.lungeActiveTicks > 0;
        boolean frenzied = this.isFrenzied();

        if (target instanceof Player player && player.isBlocking() && (lungeHit || frenzied)) {
            if (!this.level().isClientSide && !player.getUseItem().isEmpty()) {
                player.getCooldowns().addCooldown(player.getUseItem().getItem(), SHIELD_BREAK_TICKS);
                player.stopUsingItem();
                this.level().broadcastEntityEvent(player, (byte) 30);
            }
            this.playSound(ModSounds.HOUND_BITE.get(), 1.1F, 0.90F + this.random.nextFloat() * 0.14F);
        }

        boolean hit = super.doHurtTarget(target);
        if (hit && target instanceof LivingEntity living) {
            this.playSound(ModSounds.HOUND_BITE.get(), 0.95F, 0.92F + this.random.nextFloat() * 0.16F);
            living.addEffect(new MobEffectInstance(Seffects.MYCELIUM.get(), lungeHit ? 160 : 120, 0), this);
            if (lungeHit || frenzied) {
                living.addEffect(new MobEffectInstance(Seffects.CORROSION.get(), 80, 0), this);
                this.lungeActiveTicks = 0;
            }
        }
        return hit;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!this.level().isClientSide) {
            ShadowAbilityUtil.spawnSporeToxicCloud(this.level(), this.getX(), this.getY(), this.getZ(), this, 2.2F, 80);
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
            if (this.isWindingUp()) {
                return state.setAndContinue(WINDUP_ANIM);
            }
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
        return ModSounds.HOUND_AMBIENT.get();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return ModSounds.HOUND_HURT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return ModSounds.HOUND_DEATH.get();
    }
}
