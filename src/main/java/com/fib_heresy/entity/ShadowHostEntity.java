package com.fib_heresy.entity;

import com.Harbinger.Spore.Sentities.BaseEntities.Hyper;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 寄影者 (Shadow Host) — Hyper Evolved Enderman entity.
 * Inherits all Shadow Stalker traits (water sensitivity + toxic gas on water teleport)
 * and gains a phase-dodge mechanic:
 *  - Refills up to 3 dodge charges every 60 seconds (1200 ticks)
 *  - At most 1 dodge trigger every 5 seconds (100 ticks)
 *  - On incoming hit, splits visually into 3 distorted translucent Enderman silhouettes
 *    and ignores all damage and knockback for 0.5 seconds (10 ticks).
 */
public class ShadowHostEntity extends Hyper implements GeoEntity {
    public static final int MAX_DODGE_CHARGES = 3;
    public static final int DODGE_REFILL_INTERVAL_TICKS = 1200; // 60 seconds
    public static final int DODGE_COOLDOWN_TICKS = 100;         // 5 seconds
    public static final int DODGE_WINDOW_TICKS = 10;            // 0.5 seconds

    private static final EntityDataAccessor<Integer> DATA_DODGE_CHARGES =
            SynchedEntityData.defineId(ShadowHostEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_DODGE_VISUAL_TICKS =
            SynchedEntityData.defineId(ShadowHostEntity.class, EntityDataSerializers.INT);

    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("animation.shadow_host.idle");
    private static final RawAnimation WALK_ANIM = RawAnimation.begin().thenLoop("animation.shadow_host.walk");
    private static final RawAnimation ATTACK_ANIM = RawAnimation.begin().thenPlay("animation.shadow_host.attack");
    private static final RawAnimation DODGE_ANIM = RawAnimation.begin().thenPlay("animation.shadow_host.dodge_split");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private int dodgeRefillTimer = DODGE_REFILL_INTERVAL_TICKS;
    private int dodgeCooldownTicks = 0;
    private int teleportCooldown = 0;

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
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.2D, false));
        this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 1.0D));
        this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 12.0F));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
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

    public boolean isInDodgeWindow() {
        return this.getDodgeVisualTicks() > 0;
    }

    @Override
    public boolean isSensitiveToWater() {
        return true;
    }

    @Override
    public void aiStep() {
        super.aiStep();

        if (!this.level().isClientSide) {
            if (this.dodgeCooldownTicks > 0) {
                this.dodgeCooldownTicks--;
            }

            int visual = this.entityData.get(DATA_DODGE_VISUAL_TICKS);
            if (visual > 0) {
                this.entityData.set(DATA_DODGE_VISUAL_TICKS, visual - 1);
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
            return; // Ignore knockback for the entire 0.5s distortion window
        }
        super.knockback(strength, x, z);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.isInvulnerableTo(source)) {
            return false;
        }

        // Ignore incoming damage during active 0.5s distortion window
        if (this.isInDodgeWindow() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }

        // Trigger phase-dodge if a charge is available and 5s cooldown has elapsed
        if (!this.level().isClientSide
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && amount > 0.0F
                && this.getDodgeCharges() > 0
                && this.dodgeCooldownTicks <= 0) {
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
        this.dodgeCooldownTicks = DODGE_COOLDOWN_TICKS;
        this.entityData.set(DATA_DODGE_VISUAL_TICKS, DODGE_WINDOW_TICKS);

        this.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.1F, 1.35F);
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.REVERSE_PORTAL, this.getX(), this.getY() + 1.8D, this.getZ(), 24, 0.7D, 1.2D, 0.7D, 0.08D);
        }
        this.triggerAnim("action", "dodge_split");
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("DodgeCharges", this.getDodgeCharges());
        tag.putInt("DodgeRefillTimer", this.dodgeRefillTimer);
        tag.putInt("DodgeCooldown", this.dodgeCooldownTicks);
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
        if (tag.contains("DodgeCooldown")) {
            this.dodgeCooldownTicks = tag.getInt("DodgeCooldown");
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 4, state -> {
            if (this.swinging) {
                return state.setAndContinue(ATTACK_ANIM);
            }
            if (state.isMoving()) {
                return state.setAndContinue(WALK_ANIM);
            }
            return state.setAndContinue(IDLE_ANIM);
        }));
        controllers.add(new AnimationController<>(this, "action", 0, state -> software.bernie.geckolib.core.object.PlayState.STOP)
                .triggerableAnim("dodge_split", DODGE_ANIM));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.ENDERMAN_STARE;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENDERMAN_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENDERMAN_DEATH;
    }
}
