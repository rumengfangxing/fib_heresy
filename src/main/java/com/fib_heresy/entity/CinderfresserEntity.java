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
 *   <li>Intelligent 3D burrowing pursuit ({@link CinderBurrowChaseGoal}) that continuously carves
 *       through soft/medium Nether terrain ({@code 0 <= hardness <= 2.5}, covering Netherrack,
 *       Nylium, Basalt, Blackstone, Warped/Crimson Stems, and Cobblestone) with zero item drops,
 *       diving straight into player-dug holes or surging up from underground.</li>
 *   <li>Predictive two-stage charge-up dash ({@link CinderChargeGoal}) with target velocity lead
 *       prediction, rapid steering, and impact knockback/ignite.</li>
 *   <li>Follow-the-leader 3D segment chain solver so all 10 segments uncoil cleanly behind the head
 *       instead of collapsing into a ball when Spore's {@code distanceToParent > 5.0} teleport fires.</li>
 *   <li>Ranged bile/tumor attacks removed — pure aggressive burrowing melee predator.</li>
 * </ul>
 */
public class CinderfresserEntity extends Hohlfresser {

    public static final float SOFT_BLOCK_MAX_HARDNESS = 2.5F;

    private static final EntityDataAccessor<Boolean> DATA_CHARGING =
            SynchedEntityData.defineId(CinderfresserEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_DASHING =
            SynchedEntityData.defineId(CinderfresserEntity.class, EntityDataSerializers.BOOLEAN);

    private int dashHitCooldown = 0;
    private int meleeBiteCooldown = 0;

    public CinderfresserEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.setAdapted(true);
        this.setHealth(this.getMaxHealth());
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Hohlfresser.createAttributes()
                .add(Attributes.MOVEMENT_SPEED, 0.34D)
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

    /**
     * Suppresses Spore's rigid 20-tick dig-in check (which falsely fails on Nether stems/roots
     * and locks the worm out of burrowing for 10s via VULNERABLE=200). Burrowing state is managed
     * directly by {@link CinderBurrowChaseGoal} and {@link CinderChargeGoal}.
     */
    @Override
    public void handleDigIn() {
        // Managed proactively by CinderBurrowChaseGoal / CinderChargeGoal
    }

    @Override
    public void handleUnearthing() {
        if (this.isDashing()) {
            return;
        }
        LivingEntity target = this.getTarget();
        if (target != null && target.isAlive()) {
            double distSq = this.distanceToSqr(target);
            boolean targetAboveOrClose = distSq < 25.0D || (target.getY() > this.getY() + 2.0D && this.hasLineOfSight(target));
            if (targetAboveOrClose && !this.isInWall(this)) {
                this.setUnderground(false);
                this.entityData.set(VULNERABLE, 0);
            }
            return;
        }
        if (!this.isInWall(this)) {
            this.setUnderground(false);
            this.entityData.set(VULNERABLE, 0);
        }
    }

    @Override
    public void registerGoals() {
        super.registerGoals();

        // Strip ranged attacks and vanilla HohlChargeGoal / clunky HohlfresserMeleeAttack
        List<Goal> toRemove = new ArrayList<>();
        for (WrappedGoal wrapped : this.goalSelector.getAvailableGoals()) {
            Goal goal = wrapped.getGoal();
            String name = goal.getClass().getSimpleName();
            if (goal instanceof RangedAttackGoal
                    || name.contains("Ranged")
                    || name.contains("HohlChargeGoal")
                    || name.contains("HohlfresserMeleeAttack")) {
                toRemove.add(goal);
            }
        }
        for (Goal goal : toRemove) {
            this.goalSelector.removeGoal(goal);
        }

        this.goalSelector.addGoal(3, new CinderChargeGoal(this));
        this.goalSelector.addGoal(4, new CinderBurrowChaseGoal(this));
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
            if (this.meleeBiteCooldown > 0) {
                this.meleeBiteCooldown--;
            }
            if (this.isOnFire()) {
                this.clearFire();
            }
            // Keep VULNERABLE cleared so Cinderfresser is never locked out of burrowing
            if (this.entityData.get(VULNERABLE) > 0) {
                this.entityData.set(VULNERABLE, 0);
            }
        }

        super.tick();

        if (!this.level().isClientSide) {
            this.updateCinderOrientation();
            this.solveSegmentChain();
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
     * Aligns head yaw/pitch cleanly with either active movement direction (smooth swimming/burrowing)
     * or the combat target (during telegraph or close melee), avoiding conflicts with MoveControl.
     */
    private void updateCinderOrientation() {
        Vec3 vel = this.getDeltaMovement();
        LivingEntity target = this.getTarget();

        Vec3 lookVec = null;
        if (this.isCharging() && target != null && target.isAlive()) {
            lookVec = new Vec3(
                    target.getX() - this.getX(),
                    (target.getY() + target.getBbHeight() * 0.5D) - this.getEyeY(),
                    target.getZ() - this.getZ()
            );
        } else if (vel.horizontalDistanceSqr() > 0.006D) {
            lookVec = vel;
        } else if (target != null && target.isAlive()) {
            lookVec = new Vec3(
                    target.getX() - this.getX(),
                    (target.getY() + target.getBbHeight() * 0.5D) - this.getEyeY(),
                    target.getZ() - this.getZ()
            );
        }

        if (lookVec != null) {
            double horiz = Math.sqrt(lookVec.x * lookVec.x + lookVec.z * lookVec.z);
            if (horiz > 0.03D) {
                float desiredYaw = (float) (Mth.atan2(lookVec.z, lookVec.x) * (180.0D / Math.PI)) - 90.0F;
                float desiredPitch = (float) (-(Mth.atan2(lookVec.y, horiz) * (180.0D / Math.PI)));
                float maxTurn = this.isCharging() || this.isDashing() ? 24.0F : 16.0F;
                float nextYaw = Mth.approachDegrees(this.getYRot(), desiredYaw, maxTurn);
                this.setYRot(nextYaw);
                this.yBodyRot = Mth.approachDegrees(this.yBodyRot, nextYaw, maxTurn);
                this.yHeadRot = nextYaw;
                this.setXRot(Mth.clamp(Mth.approachDegrees(this.getXRot(), desiredPitch, 12.0F), -55.0F, 55.0F));
            }
        }
    }

    /**
     * Follow-the-leader 3D segment chain solver.
     * Prevents Spore's {@code HohlMultipart#tickMultipartPosition} from teleporting adapted segments
     * back onto the head when {@code distanceToParent > 5.0}, keeping all 10 segments uncoiled in
     * a smooth articulated serpentine trail.
     */
    private void solveSegmentChain() {
        HohlMultipart[] segs = this.getHolfParts();
        if (segs == null || segs.length == 0) {
            return;
        }

        Vec3 anchor = this.position();
        float anchorYaw = this.getYRot();
        float anchorPitch = this.getXRot();
        boolean burrowing = this.noPhysics || this.isUnderground() || this.isDashing();

        for (HohlMultipart seg : segs) {
            if (seg == null || seg.isRemoved()) {
                continue;
            }
            if (!seg.isAdapted()) {
                seg.setAdapted(true);
            }
            if (seg.isOnFire()) {
                seg.clearFire();
            }

            // Keep spacing tightly linked and well under HohlMultipart's 5.0 teleport threshold
            double spacing = Mth.clamp(seg.getBbWidth() * 0.90D, 1.55D, 3.05D);
            Vec3 fromAnchor = seg.position().subtract(anchor);
            double distSq = fromAnchor.lengthSqr();
            Vec3 dirFromAnchor;
            if (distSq < 0.04D) {
                // Newly spawned or collapsed onto anchor: uncoil straight behind anchor
                Vec3 back = Vec3.directionFromRotation(anchorPitch * 0.5F, anchorYaw).scale(-1.0D);
                dirFromAnchor = back.lengthSqr() > 1.0E-5D ? back.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            } else {
                dirFromAnchor = fromAnchor.scale(1.0D / Math.sqrt(distSq));
            }

            Vec3 desiredPos = anchor.add(dirFromAnchor.scale(spacing));
            Vec3 newPos = distSq > (spacing * spacing * 3.0D)
                    ? desiredPos
                    : seg.position().lerp(desiredPos, 0.65D);

            // Prevent segments from sinking below world floor
            double minY = this.level().getMinBuildHeight() + 2.0D;
            if (newPos.y < minY) {
                newPos = new Vec3(newPos.x, minY, newPos.z);
            }

            Vec3 toAnchor = anchor.subtract(newPos);
            double horiz = Math.sqrt(toAnchor.x * toAnchor.x + toAnchor.z * toAnchor.z);
            float segYaw = horiz > 0.02D
                    ? (float) (Mth.atan2(toAnchor.z, toAnchor.x) * (180.0D / Math.PI)) - 90.0F
                    : anchorYaw;
            float segPitch = horiz > 0.02D
                    ? Mth.clamp((float) (-(Mth.atan2(toAnchor.y, horiz) * (180.0D / Math.PI))), -60.0F, 60.0F)
                    : anchorPitch;

            seg.noPhysics = burrowing;
            seg.setNoGravity(burrowing || this.isNoGravity());
            seg.setDeltaMovement(Vec3.ZERO);
            seg.moveTo(newPos.x, newPos.y, newPos.z, segYaw, segPitch);
            seg.setYRot(segYaw);
            seg.yBodyRot = segYaw;
            seg.yHeadRot = segYaw;
            seg.setXRot(segPitch);

            anchor = newPos;
            anchorYaw = segYaw;
            anchorPitch = segPitch;
        }
    }

    /**
     * Carves soft/medium blocks ({@code 0 <= hardness <= 2.5F}) in front of the worm with zero drops.
     *
     * @param moveDir normalized movement vector
     * @param forwardOffset lookahead distance along {@code moveDir}
     * @param inflateXZ horizontal box inflation
     * @param inflateY vertical box inflation
     * @return {@code true} if an unbreakable or very hard barrier ({@code > 2.5F}) dominates the path.
     */
    boolean carveBlocksAhead(Vec3 moveDir, double forwardOffset, double inflateXZ, double inflateY) {
        if (this.level().isClientSide || !ForgeEventFactory.getMobGriefingEvent(this.level(), this)) {
            return false;
        }
        Level level = this.level();
        AABB scanBox = this.getBoundingBox()
                .move(moveDir.x * forwardOffset, moveDir.y * forwardOffset, moveDir.z * forwardOffset)
                .inflate(inflateXZ, inflateY, inflateXZ);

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
                    1.5F,
                    0.55F + this.random.nextFloat() * 0.2F
            );
        }

        return hardHits >= 12;
    }

    void dealImpactDamage(Vec3 moveDir, float multiplier, int cooldownTicks) {
        if (this.level().isClientSide || this.dashHitCooldown > 0) {
            return;
        }
        AABB hitBox = this.getBoundingBox().inflate(1.35D);
        List<LivingEntity> victims = this.level().getEntitiesOfClass(
                LivingEntity.class,
                hitBox,
                e -> e != this && e.isAlive() && !(e instanceof HohlMultipart) && this.TARGET_SELECTOR.test(e)
        );
        if (victims.isEmpty()) {
            return;
        }
        float baseDmg = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float dmg = baseDmg * multiplier;
        for (LivingEntity victim : victims) {
            if (victim.hurt(this.damageSources().mobAttack(this), dmg)) {
                victim.setSecondsOnFire(5);
                victim.push(moveDir.x * 1.15D, 0.40D, moveDir.z * 1.15D);
            }
        }
        this.level().playSound(null, this.blockPosition(), Ssounds.SIEGER_BITE.get(), SoundSource.HOSTILE, 1.8F, 0.65F);
        this.dashHitCooldown = cooldownTicks;
    }

    boolean tryCloseMeleeBite(LivingEntity target) {
        if (this.level().isClientSide || this.meleeBiteCooldown > 0) {
            return false;
        }
        double reach = this.getBbWidth() * 0.95D + target.getBbWidth() + 2.2D;
        if (this.distanceToSqr(target) > reach * reach) {
            return false;
        }
        float dmg = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (target.hurt(this.damageSources().mobAttack(this), dmg)) {
            target.setSecondsOnFire(4);
            Vec3 knock = target.position().subtract(this.position());
            Vec3 dir = knock.lengthSqr() > 1.0E-4D ? knock.normalize() : this.getLookAngle();
            target.push(dir.x * 0.85D, 0.35D, dir.z * 0.85D);
            this.level().playSound(null, this.blockPosition(), Ssounds.SIEGER_BITE.get(), SoundSource.HOSTILE, 1.6F, 0.72F);
            this.meleeBiteCooldown = 16;
            return true;
        }
        return false;
    }

    /**
     * Intelligent 3D burrowing pursuit & close-range melee goal.
     * Steers smoothly toward the target across all three axes, actively carves soft/medium blocks
     * when obstructed or diving into player-dug holes, and bites aggressively on contact.
     */
    private static final class CinderBurrowChaseGoal extends Goal {
        private static final double CHASE_SPEED = 0.56D;
        private static final double BURROW_SPEED = 0.48D;

        private final CinderfresserEntity worm;
        private int carveTicker = 0;

        CinderBurrowChaseGoal(CinderfresserEntity worm) {
            this.worm = worm;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = this.worm.getTarget();
            return target != null && target.isAlive() && !this.worm.isCharging() && !this.worm.isDashing();
        }

        @Override
        public boolean canContinueToUse() {
            return this.canUse();
        }

        @Override
        public void start() {
            this.worm.getNavigation().stop();
        }

        @Override
        public void tick() {
            LivingEntity target = this.worm.getTarget();
            if (target == null || !target.isAlive()) {
                return;
            }

            Vec3 toTarget = new Vec3(
                    target.getX() - this.worm.getX(),
                    (target.getY() + target.getBbHeight() * 0.45D) - (this.worm.getY() + this.worm.getBbHeight() * 0.35D),
                    target.getZ() - this.worm.getZ()
            );
            double distSq = toTarget.lengthSqr();
            Vec3 dir = distSq > 1.0E-5D ? toTarget.normalize() : this.worm.getLookAngle();

            boolean blockedOrVertical = !this.worm.hasLineOfSight(target)
                    || Math.abs(toTarget.y) > 1.6D
                    || this.worm.horizontalCollision
                    || this.worm.isInWall(this.worm);

            // Proactively burrow when target hides underground, behind walls, or inside a hole
            if (blockedOrVertical && !this.worm.isUnderground()) {
                this.worm.setUnderground(true);
            } else if (!blockedOrVertical && distSq < 25.0D && this.worm.isUnderground()) {
                this.worm.setUnderground(false);
            }

            boolean underground = this.worm.isUnderground();
            this.worm.setNoGravity(underground || blockedOrVertical);

            // Continuously chew through soft/medium obstacles (netherrack, basalt, stems, etc.)
            this.carveTicker++;
            boolean hitHardWall = false;
            if (blockedOrVertical || (this.carveTicker & 1) == 0) {
                hitHardWall = this.worm.carveBlocksAhead(dir, 0.95D, 0.65D, 0.55D);
            }

            double targetSpeed = underground ? BURROW_SPEED : CHASE_SPEED;
            if (hitHardWall) {
                // Slide upward/sideways around unbreakable or obsidian walls
                Vec3 evade = new Vec3(dir.x, Math.max(dir.y, 0.45D), dir.z).normalize();
                dir = evade;
                targetSpeed *= 0.65D;
            }

            // Smooth velocity steering so the worm glides like a relentless predator
            Vec3 desiredVel = new Vec3(
                    dir.x * targetSpeed,
                    (underground || blockedOrVertical)
                            ? Mth.clamp(dir.y * targetSpeed, -0.45D, 0.48D)
                            : Math.max(this.worm.getDeltaMovement().y - 0.04D, -0.35D),
                    dir.z * targetSpeed
            );
            Vec3 currentVel = this.worm.getDeltaMovement();
            this.worm.setDeltaMovement(currentVel.lerp(desiredVel, 0.32D));
            this.worm.hasImpulse = true;

            this.worm.tryCloseMeleeBite(target);
        }

        @Override
        public void stop() {
            this.worm.setNoGravity(false);
            if (!this.worm.isDashing()) {
                this.worm.setUnderground(false);
            }
        }
    }

    /**
     * Two-stage predictive charge-up dash:
     * 1) 18-tick telegraph (slow down, roar, lock onto predicted target position, lava/ash spray).
     * 2) 30-tick high-speed 3D lunge with agile steering and instant soft/medium block shattering.
     */
    private static final class CinderChargeGoal extends Goal {
        private static final int CHARGE_TICKS = 18;
        private static final int DASH_TICKS = 30;
        private static final int COOLDOWN_TICKS = 80;
        private static final double MIN_RANGE_SQ = 5.0D * 5.0D;
        private static final double MAX_RANGE_SQ = 60.0D * 60.0D;
        private static final double DASH_SPEED = 1.24D;

        private final CinderfresserEntity worm;
        private int cooldown = 30;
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

            // Lead prediction: aim ~0.45s ahead of target velocity
            Vec3 targetVel = target.getDeltaMovement();
            Vec3 predictedPos = new Vec3(
                    target.getX() + targetVel.x * 9.0D,
                    target.getY() + target.getBbHeight() * 0.45D + Mth.clamp(targetVel.y * 4.0D, -1.5D, 1.5D),
                    target.getZ() + targetVel.z * 9.0D
            );
            Vec3 toTarget = predictedPos.subtract(this.worm.getX(), this.worm.getY() + this.worm.getBbHeight() * 0.35D, this.worm.getZ());
            Vec3 desiredDir = toTarget.lengthSqr() > 1.0E-6D ? toTarget.normalize() : this.worm.getLookAngle();

            if (!this.dashing) {
                // Telegraph: brace, lock onto target, emit volcanic sparks
                this.worm.setDeltaMovement(this.worm.getDeltaMovement().scale(0.60D));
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
                    this.worm.setNoGravity(true);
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
                // Agile steering during dash so Cinderfresser curves cleanly after dodging targets
                Vec3 blended = this.dashDir.scale(0.80D).add(desiredDir.scale(0.20D));
                if (blended.lengthSqr() > 1.0E-6D) {
                    this.dashDir = blended.normalize();
                }

                boolean hitHardWall = this.worm.carveBlocksAhead(this.dashDir, 1.20D, 0.95D, 0.70D);
                double speed = hitHardWall ? DASH_SPEED * 0.45D : DASH_SPEED;
                this.worm.setDeltaMovement(
                        this.dashDir.x * speed,
                        Mth.clamp(this.dashDir.y * speed, -0.78D, 0.78D),
                        this.dashDir.z * speed
                );
                this.worm.hasImpulse = true;
                this.worm.dealImpactDamage(this.dashDir, 1.45F, 8);

                // Stop dash cleanly once we blast past the target at point-blank range
                if (hitHardWall && this.phaseTicks > 8) {
                    this.phaseTicks = DASH_TICKS;
                }
            }
        }

        @Override
        public void stop() {
            this.worm.setCharging(false);
            this.worm.setDashing(false);
            this.worm.setNoGravity(false);
            this.dashing = false;
            this.phaseTicks = 0;
            this.cooldown = COOLDOWN_TICKS;
        }
    }
}
