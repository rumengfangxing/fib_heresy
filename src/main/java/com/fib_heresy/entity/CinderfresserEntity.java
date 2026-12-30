package com.fib_heresy.entity;

import com.Harbinger.Spore.Core.Ssounds;
import com.Harbinger.Spore.Sentities.BaseEntities.HohlMultipart;
import com.Harbinger.Spore.Sentities.Calamities.Hohlfresser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * 烬噬魔 (Cinderfresser) — Charred Nether apex variant of Spore's {@link Hohlfresser}.
 * <ul>
 *   <li>Charge-up dash that instantaneously shatters low-hardness blocks ({@code 0 < hardness <= 1.5},
 *       such as Netherrack, Soul Sand/Soil, Nylium, Magma, Basalt, Blackstone) with zero drops,
 *       while leaving harder blocks to normal Hohlfresser breaking/navigation.</li>
 *   <li>Ranged bile/tumor attacks removed — pure aggressive burrowing melee predator.</li>
 *   <li>Significantly tighter turning agility and faster chase steering.</li>
 *   <li>Charred volcanic-basalt &amp; molten-ember appearance across head and all segments, fully fire/lava immune.</li>
 *   <li>Pairs with {@code CinderfresserQuakeHandler} for distance-scaled subterranean earthquake shake
 *       that weakens once its head surfaces.</li>
 * </ul>
 */
public class CinderfresserEntity extends Hohlfresser {

    public static final float SOFT_BLOCK_MAX_HARDNESS = 1.5F;

    private static final EntityDataAccessor<Boolean> DATA_CHARGING =
            SynchedEntityData.defineId(CinderfresserEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_DASHING =
            SynchedEntityData.defineId(CinderfresserEntity.class, EntityDataSerializers.BOOLEAN);

    private int dashHitCooldown = 0;

    public CinderfresserEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.setAdapted(true);
        this.setHealth(this.getMaxHealth());
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Hohlfresser.createAttributes()
                .add(Attributes.MOVEMENT_SPEED, 0.31D)
                .add(Attributes.FOLLOW_RANGE, 80.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_CHARGING, false);
        this.entityData.define(DATA_DASHING, false);
    }

    public boolean isCharging() {
        return this.entityData.get(DATA_CHARGING);
    }

    public void setCharging(boolean charging) {
        this.entityData.set(DATA_CHARGING, charging);
    }

    public boolean isDashing() {
        return this.entityData.get(DATA_DASHING);
    }

    public void setDashing(boolean dashing) {
        this.entityData.set(DATA_DASHING, dashing);
    }

    /**
     * Returns true when the worm's head has emerged from underground into open air/fluid,
     * used by the client earthquake handler to attenuate camera shake during direct combat.
     */
    public boolean isHeadSurfaced() {
        if (this.isUnderground()) {
            return false;
        }
        BlockPos eyePos = BlockPos.containing(this.getX(), this.getEyeY(), this.getZ());
        BlockState eyeState = this.level().getBlockState(eyePos);
        return !eyeState.isSuffocating(this.level(), eyePos);
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (source.is(DamageTypeTags.IS_FIRE)) {
            return true;
        }
        return super.isInvulnerableTo(source);
    }

    @Override
    public int getMaxHeadYRot() {
        return 60;
    }

    @Override
    public int getMaxHeadXRot() {
        return 60;
    }

    @Override
    public int getHeadRotSpeed() {
        return 28;
    }

    @Override
    public void registerGoals() {
        super.registerGoals();

        // Strip ranged attacks and vanilla HohlChargeGoal; replace with CinderChargeGoal
        List<Goal> toRemove = new ArrayList<>();
        for (WrappedGoal wrapped : this.goalSelector.getAvailableGoals()) {
            Goal goal = wrapped.getGoal();
            if (goal instanceof RangedAttackGoal
                    || goal.getClass().getSimpleName().contains("Ranged")
                    || goal.getClass().getSimpleName().contains("HohlChargeGoal")) {
                toRemove.add(goal);
            }
        }
        for (Goal goal : toRemove) {
            this.goalSelector.removeGoal(goal);
        }

        this.goalSelector.addGoal(3, new CinderChargeGoal(this));
    }

    /**
     * Ranged attacks are intentionally disabled for Cinderfresser.
     */
    @Override
    public void performRangedAttack(LivingEntity target, float velocity) {
        // Pure burrowing melee predator — no bile/tumor spit.
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide) {
            if (!this.getAdaptation()) {
                this.setAdapted(true);
            }
            if (this.dashHitCooldown > 0) {
                this.dashHitCooldown--;
            }
            if (this.isOnFire()) {
                this.clearFire();
            }
        }

        super.tick();

        if (!this.level().isClientSide) {
            // Keep all segments adapted & fire-cleared
            HohlMultipart[] segs = this.getHolfParts();
            if (segs != null) {
                for (HohlMultipart seg : segs) {
                    if (seg != null && !seg.isRemoved()) {
                        if (!seg.isAdapted()) {
                            seg.setAdapted(true);
                        }
                        if (seg.isOnFire()) {
                            seg.clearFire();
                        }
                    }
                }
            }

            // Agile turning toward active combat target
            LivingEntity target = this.getTarget();
            if (target != null && target.isAlive()) {
                double dx = target.getX() - this.getX();
                double dy = (target.getY() + target.getBbHeight() * 0.5D) - this.getEyeY();
                double dz = target.getZ() - this.getZ();
                double horiz = Math.sqrt(dx * dx + dz * dz);
                if (horiz > 0.05D) {
                    float desiredYaw = (float) (Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
                    float desiredPitch = (float) (-(Mth.atan2(dy, horiz) * (180.0D / Math.PI)));
                    float maxTurn = this.isCharging() ? 28.0F : 18.0F;
                    float nextYaw = Mth.approachDegrees(this.getYRot(), desiredYaw, maxTurn);
                    this.setYRot(nextYaw);
                    this.yBodyRot = Mth.approachDegrees(this.yBodyRot, nextYaw, maxTurn);
                    this.yHeadRot = nextYaw;
                    this.setXRot(Mth.clamp(Mth.approachDegrees(this.getXRot(), desiredPitch, 14.0F), -60.0F, 60.0F));
                }
            }
        } else {
            // Subtle ambient volcanic ash & ember trail on client
            if ((this.tickCount & 3) == 0 && (this.isCharging() || this.isDashing() || this.isMoving())) {
                double spread = this.getBbWidth() * 0.45D;
                this.level().addParticle(
                        this.isCharging() || this.isDashing() ? ParticleTypes.LAVA : ParticleTypes.FLAME,
                        this.getX() + (this.random.nextDouble() - 0.5D) * spread,
                        this.getY() + this.random.nextDouble() * this.getBbHeight() * 0.7D,
                        this.getZ() + (this.random.nextDouble() - 0.5D) * spread,
                        0.0D, 0.04D, 0.0D
                );
            }
        }
    }

    /**
     * Instantly shatters low-hardness blocks ({@code 0 < hardness <= 1.5F}) in front of the
     * charging Cinderfresser with zero item drops to prevent TPS/entity lag. Harder blocks are
     * left intact for standard Hohlfresser breaking or steering.
     *
     * @return {@code true} if an unbreakable or hard barrier was directly impacted.
     */
    boolean shatterSoftBlocksDuringDash(Vec3 dashDir) {
        if (this.level().isClientSide || !ForgeEventFactory.getMobGriefingEvent(this.level(), this)) {
            return false;
        }
        Level level = this.level();
        AABB scanBox = this.getBoundingBox()
                .move(dashDir.x * 1.15D, dashDir.y * 0.85D, dashDir.z * 1.15D)
                .inflate(0.95D, 0.65D, 0.95D);

        int minX = Mth.floor(scanBox.minX);
        int minY = Math.max(level.getMinBuildHeight() + 1, Mth.floor(scanBox.minY));
        int minZ = Mth.floor(scanBox.minZ);
        int maxX = Mth.floor(scanBox.maxX);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, Mth.floor(scanBox.maxY));
        int maxZ = Mth.floor(scanBox.maxZ);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int broken = 0;
        int hardHits = 0;

        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (state.isAir() || !state.getFluidState().isEmpty()) {
                        continue;
                    }
                    float hardness = state.getDestroySpeed(level, cursor);
                    if (hardness < 0.0F) {
                        hardHits += 4;
                        continue;
                    }
                    if (hardness <= SOFT_BLOCK_MAX_HARDNESS) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        broken++;
                        if (level instanceof ServerLevel serverLevel && (broken & 7) == 0) {
                            serverLevel.sendParticles(
                                    ParticleTypes.LAVA,
                                    x + 0.5D, y + 0.5D, z + 0.5D,
                                    1, 0.25D, 0.25D, 0.25D, 0.02D
                            );
                        }
                    } else {
                        hardHits++;
                    }
                }
            }
        }

        if (broken > 0 && (this.tickCount & 3) == 0) {
            level.playSound(
                    null,
                    this.blockPosition(),
                    SoundEvents.NETHERRACK_BREAK,
                    SoundSource.HOSTILE,
                    1.6F,
                    0.55F + this.random.nextFloat() * 0.2F
            );
        }

        return hardHits >= 10;
    }

    void dealDashImpactDamage(Vec3 dashDir) {
        if (this.level().isClientSide || this.dashHitCooldown > 0) {
            return;
        }
        AABB hitBox = this.getBoundingBox().inflate(1.25D);
        List<LivingEntity> victims = this.level().getEntitiesOfClass(
                LivingEntity.class,
                hitBox,
                e -> e != this && e.isAlive() && !(e instanceof HohlMultipart) && this.TARGET_SELECTOR.test(e)
        );
        if (victims.isEmpty()) {
            return;
        }
        float baseDmg = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float dashDmg = baseDmg * 1.45F;
        for (LivingEntity victim : victims) {
            if (victim.hurt(this.damageSources().mobAttack(this), dashDmg)) {
                victim.setSecondsOnFire(5);
                victim.push(dashDir.x * 1.35D, 0.45D, dashDir.z * 1.35D);
            }
        }
        this.level().playSound(null, this.blockPosition(), Ssounds.SIEGER_BITE.get(), SoundSource.HOSTILE, 1.8F, 0.65F);
        this.dashHitCooldown = 8;
    }

    /**
     * Two-stage charge-up dash:
     * 1) 24-tick telegraph (slow down, roar, lock onto target, lava/ash spray).
     * 2) 32-tick high-speed lunge with agile steering and instant soft-block shattering.
     */
    private static final class CinderChargeGoal extends Goal {
        private static final int CHARGE_TICKS = 24;
        private static final int DASH_TICKS = 32;
        private static final int COOLDOWN_TICKS = 110;
        private static final double MIN_RANGE_SQ = 6.0D * 6.0D;
        private static final double MAX_RANGE_SQ = 56.0D * 56.0D;
        private static final double DASH_SPEED = 1.28D;

        private final CinderfresserEntity worm;
        private int cooldown = 40;
        private int phaseTicks = 0;
        private boolean dashing = false;
        private Vec3 dashDir = Vec3.ZERO;

        CinderChargeGoal(CinderfresserEntity worm) {
            this.worm = worm;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (this.cooldown > 0) {
                this.cooldown--;
                return false;
            }
            LivingEntity target = this.worm.getTarget();
            if (target == null || !target.isAlive()) {
                return false;
            }
            double distSq = this.worm.distanceToSqr(target);
            return distSq >= MIN_RANGE_SQ && distSq <= MAX_RANGE_SQ;
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity target = this.worm.getTarget();
            if (target == null || !target.isAlive()) {
                return false;
            }
            if (!this.dashing) {
                return this.phaseTicks < CHARGE_TICKS;
            }
            return this.phaseTicks < DASH_TICKS;
        }

        @Override
        public void start() {
            this.dashing = false;
            this.phaseTicks = 0;
            this.worm.setCharging(true);
            this.worm.setDashing(false);
            this.worm.getNavigation().stop();
            this.worm.level().playSound(
                    null,
                    this.worm.blockPosition(),
                    SoundEvents.RAVAGER_ROAR,
                    SoundSource.HOSTILE,
                    2.4F,
                    0.55F
            );
        }

        @Override
        public void tick() {
            LivingEntity target = this.worm.getTarget();
            if (target == null) {
                return;
            }
            this.phaseTicks++;

            Vec3 toTarget = new Vec3(
                    target.getX() - this.worm.getX(),
                    (target.getY() + target.getBbHeight() * 0.4D) - (this.worm.getY() + this.worm.getBbHeight() * 0.35D),
                    target.getZ() - this.worm.getZ()
            );
            Vec3 desiredDir = toTarget.lengthSqr() > 1.0E-6D ? toTarget.normalize() : this.worm.getLookAngle();

            if (!this.dashing) {
                // Telegraph: brace, track target tightly, emit volcanic sparks
                this.worm.setDeltaMovement(this.worm.getDeltaMovement().scale(0.65D));
                this.dashDir = desiredDir;
                if (this.worm.level() instanceof ServerLevel serverLevel && (this.phaseTicks & 1) == 0) {
                    serverLevel.sendParticles(
                            ParticleTypes.LAVA,
                            this.worm.getX(), this.worm.getEyeY(), this.worm.getZ(),
                            4, 1.2D, 0.8D, 1.2D, 0.08D
                    );
                    serverLevel.sendParticles(
                            ParticleTypes.CAMPFIRE_COSY_SMOKE,
                            this.worm.getX(), this.worm.getY() + 1.0D, this.worm.getZ(),
                            3, 1.4D, 0.6D, 1.4D, 0.04D
                    );
                }

                if (this.phaseTicks >= CHARGE_TICKS) {
                    this.dashing = true;
                    this.phaseTicks = 0;
                    this.worm.setCharging(false);
                    this.worm.setDashing(true);
                    this.worm.level().playSound(
                            null,
                            this.worm.blockPosition(),
                            SoundEvents.GENERIC_EXPLODE,
                            SoundSource.HOSTILE,
                            1.5F,
                            0.65F
                    );
                }
            } else {
                // Agile steering during dash so Cinderfresser can curve after moving targets
                Vec3 blended = this.dashDir.scale(0.84D).add(desiredDir.scale(0.16D));
                if (blended.lengthSqr() > 1.0E-6D) {
                    this.dashDir = blended.normalize();
                }

                boolean hitHardWall = this.worm.shatterSoftBlocksDuringDash(this.dashDir);
                double speed = hitHardWall ? DASH_SPEED * 0.45D : DASH_SPEED;
                this.worm.setDeltaMovement(
                        this.dashDir.x * speed,
                        Mth.clamp(this.dashDir.y * speed, -0.75D, 0.75D),
                        this.dashDir.z * speed
                );
                this.worm.hasImpulse = true;
                this.worm.dealDashImpactDamage(this.dashDir);

                if (hitHardWall && this.phaseTicks > 8) {
                    // Fall back cleanly to normal Hohlfresser breaking/navigation on hard barriers
                    this.phaseTicks = DASH_TICKS;
                }
            }
        }

        @Override
        public void stop() {
            this.worm.setCharging(false);
            this.worm.setDashing(false);
            this.dashing = false;
            this.phaseTicks = 0;
            this.cooldown = COOLDOWN_TICKS;
        }
    }
}
