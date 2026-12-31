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
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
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
 *   <li><b>Aligned Predictive Dash ({@link CinderChargeGoal})</b>: rotates head/jaws squarely onto the
 *       target during telegraph (requiring yaw error &lt; 14 deg before launch), then lunges directly
 *       along the head's facing vector with smooth steering — never strafing sideways.</li>
 *   <li><b>High Vertical Mobility</b>:
 *       <ol>
 *         <li>{@link CinderBreachLeapGoal}: when trapped in a crater/pit with the target elevated above,
 *             coils and launches a true ballistic parabolic breach leap straight onto the upper ledge,
 *             slamming down with a magma shockwave.</li>
 *         <li>Wall-Cling &amp; Ramp-Safe Carving ({@link CinderBurrowChaseGoal}): when ascending,
 *             carves only above foot-level ({@code minY >= floor(getY())}) so it builds a climbable
 *             ramp instead of deleting the floor underneath itself, and climbs rapidly along adjacent
 *             cliff walls or tunnels upward beneath elevated targets.</li>
 *       </ol>
 *   </li>
 *   <li><b>3D Follow-the-Leader Segment Chain</b>: keeps all 10 adapted segments uncoiled behind the
 *       head instead of collapsing into a ball.</li>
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
    private int leapCooldown = 0;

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
        return 65;
    }

    @Override
    public int getHeadRotSpeed() {
        return 32;
    }

    @Override
    public void handleDigIn() {
        // Managed proactively by CinderBurrowChaseGoal / CinderBreachLeapGoal / CinderChargeGoal
    }

    @Override
    public void handleUnearthing() {
        if (this.isDashing()) {
            return;
        }
        LivingEntity target = this.getTarget();
        if (target != null && target.isAlive()) {
            double distSq = this.distanceToSqr(target);
            // Stay underground while tunneling vertically toward an elevated or occluded target;
            // only surface once we're close and clear of walls.
            boolean readyToSurface = distSq < 20.0D && !this.isInWall(this);
            if (readyToSurface) {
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

        List<Goal> toRemove = new ArrayList<>();
        for (WrappedGoal wrapped : this.goalSelector.getAvailableGoals()) {
            Goal goal = wrapped.getGoal();
            String name = goal.getClass().getSimpleName();
            if (goal instanceof RangedAttackGoal
                    || goal instanceof RandomStrollGoal
                    || name.contains("Ranged")
                    || name.contains("RandomStroll")
                    || name.contains("HohlChargeGoal")
                    || name.contains("HohlfresserMeleeAttack")) {
                toRemove.add(goal);
            }
        }
        for (Goal goal : toRemove) {
            this.goalSelector.removeGoal(goal);
        }

        // Priority 2: Grounded ballistic breach leap out of pits/craters onto nearby ledges
        this.goalSelector.addGoal(2, new CinderBreachLeapGoal(this));
        // Priority 3: Aim-aligned grounded/burrowing charge dash (deliberate heavy cooldown)
        this.goalSelector.addGoal(3, new CinderChargeGoal(this));
        // Priority 4: 3D wall-cling / burrowing pursuit & close melee
        this.goalSelector.addGoal(4, new CinderBurrowChaseGoal(this));
        // Priority 7: Calm, non-destructive territorial patrol when idle
        this.goalSelector.addGoal(7, new CinderPatrolGoal(this));
    }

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
            if (this.leapCooldown > 0) {
                this.leapCooldown--;
            }
            if (this.isOnFire()) {
                this.clearFire();
            }
            if (this.entityData.get(VULNERABLE) > 0) {
                this.entityData.set(VULNERABLE, 0);
            }
        }

        super.tick();

        if (!this.level().isClientSide) {
            this.updateCinderOrientation();
            this.solveSegmentChain();
        } else {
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
     * Smoothly steers head yaw/bodyYaw/headYaw and pitch toward {@code direction}.
     *
     * @return remaining absolute yaw error in degrees after this step.
     */
    float steerHeadToward(Vec3 direction, float maxYawStep, float maxPitchStep) {
        double horiz = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float desiredYaw = horiz > 0.02D
                ? (float) (Mth.atan2(direction.z, direction.x) * (180.0D / Math.PI)) - 90.0F
                : this.getYRot();
        float desiredPitch = horiz > 0.02D
                ? Mth.clamp((float) (-(Mth.atan2(direction.y, horiz) * (180.0D / Math.PI))), -65.0F, 65.0F)
                : (direction.y > 0.0D ? -65.0F : 65.0F);

        float nextYaw = Mth.approachDegrees(this.getYRot(), desiredYaw, maxYawStep);
        float nextPitch = Mth.clamp(Mth.approachDegrees(this.getXRot(), desiredPitch, maxPitchStep), -65.0F, 65.0F);

        this.setYRot(nextYaw);
        this.yBodyRot = nextYaw;
        this.yHeadRot = nextYaw;
        this.setXRot(nextPitch);

        return Math.abs(Mth.degreesDifference(nextYaw, desiredYaw));
    }

    /**
     * Keeps head yaw/pitch aligned with active movement or combat target when goals are not
     * explicitly locking orientation during charge/dash.
     */
    private void updateCinderOrientation() {
        if (this.isCharging()) {
            // CinderChargeGoal / CinderBreachLeapGoal explicitly drives aim during telegraph
            return;
        }
        Vec3 vel = this.getDeltaMovement();
        LivingEntity target = this.getTarget();

        if (this.isDashing() && vel.lengthSqr() > 0.02D) {
            this.steerHeadToward(vel, 36.0F, 24.0F);
            return;
        }

        if (vel.lengthSqr() > 0.012D) {
            this.steerHeadToward(vel, 20.0F, 14.0F);
        } else if (target != null && target.isAlive()) {
            Vec3 toTarget = new Vec3(
                    target.getX() - this.getX(),
                    (target.getY() + target.getBbHeight() * 0.5D) - this.getEyeY(),
                    target.getZ() - this.getZ()
            );
            this.steerHeadToward(toTarget, 22.0F, 14.0F);
        }
    }

    /**
     * Checks whether solid terrain exists adjacent to or directly below the worm's head,
     * allowing realistic wall-cling climbing without mid-air hovering.
     */
    boolean hasNearbySolidTerrain() {
        AABB probe = this.getBoundingBox().inflate(2.2D, 1.5D, 2.2D);
        int minX = Mth.floor(probe.minX);
        int minY = Math.max(this.level().getMinBuildHeight(), Mth.floor(probe.minY));
        int minZ = Mth.floor(probe.minZ);
        int maxX = Mth.floor(probe.maxX);
        int maxY = Math.min(this.level().getMaxBuildHeight() - 1, Mth.floor(probe.maxY));
        int maxZ = Mth.floor(probe.maxZ);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = minY; y <= maxY; y += 2) {
            for (int x = minX; x <= maxX; x += 2) {
                for (int z = minZ; z <= maxZ; z += 2) {
                    cursor.set(x, y, z);
                    BlockState state = this.level().getBlockState(cursor);
                    if (!state.isAir() && state.getFluidState().isEmpty() && state.blocksMotion()) {
                        return true;
                    }
                }
            }
        }
        return false;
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
        boolean burrowing = this.noPhysics || this.isUnderground() || this.isDashing() || this.isNoGravity();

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

            double spacing = Mth.clamp(seg.getBbWidth() * 0.90D, 1.55D, 3.05D);
            Vec3 fromAnchor = seg.position().subtract(anchor);
            double distSq = fromAnchor.lengthSqr();
            Vec3 dirFromAnchor;
            if (distSq < 0.04D) {
                Vec3 back = Vec3.directionFromRotation(anchorPitch * 0.5F, anchorYaw).scale(-1.0D);
                dirFromAnchor = back.lengthSqr() > 1.0E-5D ? back.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            } else {
                dirFromAnchor = fromAnchor.scale(1.0D / Math.sqrt(distSq));
            }

            Vec3 desiredPos = anchor.add(dirFromAnchor.scale(spacing));
            Vec3 newPos = distSq > (spacing * spacing * 3.0D)
                    ? desiredPos
                    : seg.position().lerp(desiredPos, 0.65D);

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
                    ? Mth.clamp((float) (-(Mth.atan2(toAnchor.y, horiz) * (180.0D / Math.PI))), -65.0F, 65.0F)
                    : anchorPitch;

            seg.noPhysics = burrowing;
            seg.setNoGravity(burrowing);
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
     * When {@code preserveFloor} is true (ascending or level pursuit), blocks below foot-level
     * ({@code y < floor(getY())}) are left intact so the worm carves a climbable ramp instead of
     * digging itself into an inescapable pit.
     *
     * @return {@code true} if an unbreakable or very hard barrier ({@code > 2.5F}) dominates the path.
     */
    boolean carveBlocksAhead(
            Vec3 moveDir,
            double forwardOffset,
            double inflateXZ,
            double inflateY,
            boolean preserveFloor
    ) {
        if (this.level().isClientSide || !ForgeEventFactory.getMobGriefingEvent(this.level(), this)) {
            return false;
        }
        Level level = this.level();
        AABB scanBox = this.getBoundingBox()
                .move(moveDir.x * forwardOffset, moveDir.y * forwardOffset, moveDir.z * forwardOffset)
                .inflate(inflateXZ, inflateY, inflateXZ);

        int floorGuardY = Mth.floor(this.getY());
        int minX = Mth.floor(scanBox.minX);
        int minY = Math.max(level.getMinBuildHeight() + 1, Mth.floor(scanBox.minY));
        if (preserveFloor) {
            minY = Math.max(minY, floorGuardY);
        }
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
        AABB hitBox = this.getBoundingBox().inflate(1.45D);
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
                victim.push(moveDir.x * 1.15D, 0.45D, moveDir.z * 1.15D);
            }
        }
        this.level().playSound(null, this.blockPosition(), Ssounds.SIEGER_BITE.get(), SoundSource.HOSTILE, 1.8F, 0.65F);
        this.dashHitCooldown = cooldownTicks;
    }

    void triggerBreachSlamShockwave() {
        if (this.level().isClientSide) {
            return;
        }
        AABB slamBox = this.getBoundingBox().inflate(4.5D, 2.5D, 4.5D);
        List<LivingEntity> victims = this.level().getEntitiesOfClass(
                LivingEntity.class,
                slamBox,
                e -> e != this && e.isAlive() && !(e instanceof HohlMultipart) && this.TARGET_SELECTOR.test(e)
        );
        float baseDmg = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
        for (LivingEntity victim : victims) {
            if (victim.hurt(this.damageSources().mobAttack(this), baseDmg * 1.25F)) {
                victim.setSecondsOnFire(5);
                Vec3 away = victim.position().subtract(this.position());
                Vec3 pushDir = away.horizontalDistanceSqr() > 1.0E-4D
                        ? new Vec3(away.x, 0.0D, away.z).normalize()
                        : this.getLookAngle();
                victim.push(pushDir.x * 1.1D, 0.55D, pushDir.z * 1.1D);
            }
        }
        this.level().playSound(null, this.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.8F, 0.55F);
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    ParticleTypes.LAVA,
                    this.getX(), this.getY() + 0.6D, this.getZ(),
                    18, 2.4D, 0.8D, 2.4D, 0.12D
            );
            serverLevel.sendParticles(
                    ParticleTypes.FLAME,
                    this.getX(), this.getY() + 0.8D, this.getZ(),
                    24, 2.6D, 0.6D, 2.6D, 0.08D
            );
        }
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
     * High-arc ballistic breach leap for escaping deep craters/pits or surging onto cliffs/ledges:
     * 1. Coils for 10-20 ticks while aiming jaws squarely toward the elevated target.
     * 2. Launches with a computed ballistic parabola (gravity-driven arc, no awkward mid-air hovering),
     *    shattering lip/overhang soft blocks on ascent and triggering a fiery shockwave upon landing.
     */
    private static final class CinderBreachLeapGoal extends Goal {
        private static final int MIN_COIL_TICKS = 10;
        private static final int MAX_COIL_TICKS = 22;
        private static final int MAX_AIR_TICKS = 45;
        private static final int COOLDOWN_TICKS = 120;

        private final CinderfresserEntity worm;
        private int phaseTicks = 0;
        private boolean airborne = false;
        private boolean slammed = false;

        CinderBreachLeapGoal(CinderfresserEntity worm) {
            this.worm = worm;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (this.worm.leapCooldown > 0 || this.worm.isCharging() || this.worm.isDashing()) {
                return false;
            }
            LivingEntity target = this.worm.getTarget();
            if (target == null || !target.isAlive()) {
                return false;
            }
            if (!this.worm.onGround() && !this.worm.hasNearbySolidTerrain()) {
                return false;
            }
            double dy = target.getY() - this.worm.getY();
            double horizSq = this.worm.distanceToSqr(target.getX(), this.worm.getY(), target.getZ());
            // Trigger only when grounded in a pit/below a nearby ledge (no cross-map sky launches)
            return dy >= 3.0D && dy <= 15.0D && horizSq <= 16.0D * 16.0D;
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity target = this.worm.getTarget();
            if (target == null || !target.isAlive()) {
                return false;
            }
            if (!this.airborne) {
                return this.phaseTicks < MAX_COIL_TICKS;
            }
            return !this.slammed && this.phaseTicks < MAX_AIR_TICKS;
        }

        @Override
        public void start() {
            this.phaseTicks = 0;
            this.airborne = false;
            this.slammed = false;
            this.worm.setCharging(true);
            this.worm.setDashing(false);
            this.worm.setUnderground(false);
            this.worm.setNoGravity(false);
            this.worm.getNavigation().stop();
            this.worm.level().playSound(
                    null,
                    this.worm.blockPosition(),
                    SoundEvents.RAVAGER_ROAR,
                    SoundSource.HOSTILE,
                    2.2F,
                    0.72F
            );
        }

        @Override
        public void tick() {
            LivingEntity target = this.worm.getTarget();
            if (target == null) {
                return;
            }
            this.phaseTicks++;

            if (!this.airborne) {
                // Coil & aim head directly at the elevated target before launching
                this.worm.setDeltaMovement(this.worm.getDeltaMovement().scale(0.55D));
                Vec3 aim = new Vec3(
                        target.getX() - this.worm.getX(),
                        Math.max(target.getY() - this.worm.getY(), 3.0D) + 2.0D,
                        target.getZ() - this.worm.getZ()
                );
                float yawErr = this.worm.steerHeadToward(aim, 34.0F, 24.0F);

                if (this.worm.level() instanceof ServerLevel serverLevel && (this.phaseTicks & 1) == 0) {
                    serverLevel.sendParticles(
                            ParticleTypes.LAVA,
                            this.worm.getX(), this.worm.getY() + 0.5D, this.worm.getZ(),
                            5, 1.4D, 0.4D, 1.4D, 0.10D
                    );
                }

                if (this.phaseTicks >= MIN_COIL_TICKS && (yawErr < 14.0F || this.phaseTicks >= MAX_COIL_TICKS)) {
                    // Launch ballistic breach leap
                    double dx = target.getX() - this.worm.getX();
                    double dz = target.getZ() - this.worm.getZ();
                    double dy = Math.max(target.getY() - this.worm.getY(), 2.5D);
                    double horiz = Math.sqrt(dx * dx + dz * dz);

                    // Compute vy to cleanly clear dy + 4.5 blocks of apex margin under MC gravity (~0.08/tick^2)
                    double apexHeight = Math.min(dy + 3.0D, 13.0D);
                    double vy = Mth.clamp(Math.sqrt(2.0D * 0.08D * apexHeight), 0.72D, 1.18D);
                    double flightTicks = Math.max(12.0D, (vy / 0.08D) * 1.40D);
                    double horizSpeed = Mth.clamp(horiz / flightTicks, 0.22D, 0.78D);
                    double hx = horiz > 0.05D ? (dx / horiz) * horizSpeed : 0.0D;
                    double hz = horiz > 0.05D ? (dz / horiz) * horizSpeed : 0.0D;

                    this.airborne = true;
                    this.phaseTicks = 0;
                    this.worm.setCharging(false);
                    this.worm.setDashing(true);
                    this.worm.setNoGravity(false);
                    this.worm.setDeltaMovement(hx, vy, hz);
                    this.worm.hasImpulse = true;
                    this.worm.steerHeadToward(new Vec3(hx, vy, hz), 60.0F, 60.0F);
                    this.worm.level().playSound(
                            null,
                            this.worm.blockPosition(),
                            SoundEvents.GENERIC_EXPLODE,
                            SoundSource.HOSTILE,
                            1.8F,
                            0.75F
                    );
                }
            } else {
                Vec3 vel = this.worm.getDeltaMovement();
                // Slight mid-air homing toward target ledge so it lands cleanly on top
                Vec3 toTargetHoriz = new Vec3(target.getX() - this.worm.getX(), 0.0D, target.getZ() - this.worm.getZ());
                if (toTargetHoriz.lengthSqr() > 1.0D && this.phaseTicks < 28) {
                    Vec3 nudge = toTargetHoriz.normalize().scale(0.06D);
                    vel = vel.add(nudge.x, 0.0D, nudge.z);
                    this.worm.setDeltaMovement(vel);
                }

                // Carve overhanging lip/ceiling blocks during ascent without touching floor
                if (vel.lengthSqr() > 0.02D) {
                    this.worm.carveBlocksAhead(vel.normalize(), 1.05D, 0.85D, 0.75D, true);
                    this.worm.dealImpactDamage(vel.normalize(), 1.35F, 8);
                }

                // Detect landing on upper ledge or reaching target height while descending
                if (this.phaseTicks > 8 && (this.worm.onGround() || (vel.y < -0.15D && this.worm.getY() <= target.getY() + 1.0D))) {
                    this.worm.triggerBreachSlamShockwave();
                    this.slammed = true;
                }
            }
        }

        @Override
        public void stop() {
            this.worm.setCharging(false);
            this.worm.setDashing(false);
            this.worm.setNoGravity(false);
            this.airborne = false;
            this.slammed = false;
            this.phaseTicks = 0;
            this.worm.leapCooldown = COOLDOWN_TICKS;
        }
    }

    /**
     * Intelligent 3D burrowing & wall-cling pursuit goal.
     * Preserves floor blocks when climbing upward so it builds an ascending ramp instead of
     * digging itself into an inescapable pit, and dives aggressively when the target hides below.
     */
    private static final class CinderBurrowChaseGoal extends Goal {
        private static final double CHASE_SPEED = 0.56D;
        private static final double CLIMB_SPEED = 0.58D;
        private static final double BURROW_SPEED = 0.50D;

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

            boolean nearTerrain = this.worm.hasNearbySolidTerrain();
            boolean occluded = !this.worm.hasLineOfSight(target);
            boolean divingDown = toTarget.y < -1.5D;
            boolean climbingUp = toTarget.y > 1.4D && nearTerrain;
            boolean burrowing = occluded || divingDown || this.worm.horizontalCollision || this.worm.isInWall(this.worm);

            if (burrowing && !this.worm.isUnderground()) {
                this.worm.setUnderground(true);
            } else if (!burrowing && !climbingUp && distSq < 25.0D && this.worm.isUnderground()) {
                this.worm.setUnderground(false);
            }

            // Allow vertical propulsion when burrowing OR clinging to cliff walls (never hover in open sky)
            boolean canSteerVertical = this.worm.isUnderground() || climbingUp || (divingDown && nearTerrain);
            this.worm.setNoGravity(canSteerVertical);

            // Preserve floor when ascending or level so we carve a climbable ramp; only carve floor when diving down
            boolean preserveFloor = !divingDown;
            this.carveTicker++;
            boolean hitHardWall = false;
            // Only carve when actually obstructed or climbing/diving, avoiding needless terrain destruction
            if ((burrowing || climbingUp) && (this.carveTicker & 3) == 0) {
                hitHardWall = this.worm.carveBlocksAhead(dir, 0.90D, 0.55D, 0.45D, preserveFloor);
            }

            double targetSpeed = climbingUp ? CLIMB_SPEED : (this.worm.isUnderground() ? BURROW_SPEED : CHASE_SPEED);
            if (hitHardWall) {
                dir = new Vec3(dir.x, Math.max(dir.y, 0.50D), dir.z).normalize();
                targetSpeed *= 0.68D;
            }

            double vy;
            if (canSteerVertical) {
                vy = Mth.clamp(dir.y * targetSpeed * 1.15D, -0.48D, 0.62D);
            } else {
                vy = Math.max(this.worm.getDeltaMovement().y - 0.05D, -0.45D);
            }

            Vec3 desiredVel = new Vec3(dir.x * targetSpeed, vy, dir.z * targetSpeed);
            this.worm.setDeltaMovement(this.worm.getDeltaMovement().lerp(desiredVel, 0.34D));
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
     * Two-stage aim-aligned predictive charge dash:
     * 1. Rotates head/jaws squarely toward the predicted target (14-30 ticks, waiting until yaw error
     *    is under 14 degrees so the worm NEVER strafes sideways).
     * 2. Lunges directly along the head's facing vector with agile curving, floor-safe ramp carving
     *    when level/ascending, and heavy impact damage.
     */
    private static final class CinderChargeGoal extends Goal {
        private static final int MIN_CHARGE_TICKS = 14;
        private static final int MAX_CHARGE_TICKS = 30;
        private static final int DASH_TICKS = 22;
        private static final int COOLDOWN_TICKS = 180;
        private static final double MIN_RANGE_SQ = 5.5D * 5.5D;
        private static final double MAX_RANGE_SQ = 32.0D * 32.0D;
        private static final double DASH_SPEED = 1.12D;

        private final CinderfresserEntity worm;
        private int cooldown = 70;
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
            if (!this.worm.onGround() && !this.worm.hasNearbySolidTerrain()) {
                return false;
            }
            double distSq = this.worm.distanceToSqr(target);
            double dy = target.getY() - this.worm.getY();
            // Do not launch a ground/burrow charge at targets high in the sky
            return distSq >= MIN_RANGE_SQ && distSq <= MAX_RANGE_SQ && dy <= 6.0D;
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity target = this.worm.getTarget();
            if (target == null || !target.isAlive()) {
                return false;
            }
            if (!this.dashing) {
                return this.phaseTicks < MAX_CHARGE_TICKS;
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

            // Lead prediction: aim ~0.4s ahead of target movement
            Vec3 targetVel = target.getDeltaMovement();
            Vec3 predictedPos = new Vec3(
                    target.getX() + targetVel.x * 8.0D,
                    target.getY() + target.getBbHeight() * 0.45D + Mth.clamp(targetVel.y * 4.0D, -1.5D, 1.5D),
                    target.getZ() + targetVel.z * 8.0D
            );
            Vec3 toTarget = predictedPos.subtract(
                    this.worm.getX(),
                    this.worm.getY() + this.worm.getBbHeight() * 0.35D,
                    this.worm.getZ()
            );
            Vec3 desiredDir = toTarget.lengthSqr() > 1.0E-6D ? toTarget.normalize() : this.worm.getLookAngle();

            if (!this.dashing) {
                // Telegraph: brake and turn head squarely onto the target before lunging
                this.worm.setDeltaMovement(this.worm.getDeltaMovement().scale(0.58D));
                float yawErr = this.worm.steerHeadToward(desiredDir, 32.0F, 22.0F);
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

                // Wait until head is aligned (< 14 deg) so dash launches straight out of the jaws
                if (this.phaseTicks >= MIN_CHARGE_TICKS && (yawErr < 14.0F || this.phaseTicks >= MAX_CHARGE_TICKS)) {
                    this.dashing = true;
                    this.phaseTicks = 0;
                    // Launch along the head's exact current aim vector
                    Vec3 headForward = Vec3.directionFromRotation(this.worm.getXRot(), this.worm.getYRot());
                    this.dashDir = headForward.lengthSqr() > 1.0E-5D ? headForward.normalize() : desiredDir;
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
                // Smooth curving toward target while keeping head locked strictly to dashDir
                Vec3 blended = this.dashDir.scale(0.82D).add(desiredDir.scale(0.18D));
                if (blended.lengthSqr() > 1.0E-6D) {
                    this.dashDir = blended.normalize();
                }

                boolean supported = this.worm.onGround() || this.worm.isUnderground() || this.worm.hasNearbySolidTerrain();
                // Restore real gravity immediately if the dash carries the worm off a cliff into open air
                this.worm.setNoGravity(supported);

                boolean preserveFloor = this.dashDir.y >= -0.15D;
                boolean hitHardWall = supported
                        && this.worm.carveBlocksAhead(this.dashDir, 1.10D, 0.85D, 0.60D, preserveFloor);
                double speed = hitHardWall ? DASH_SPEED * 0.45D : DASH_SPEED;
                double vy = supported
                        ? Mth.clamp(this.dashDir.y * speed, -0.65D, 0.50D)
                        : Math.max(this.worm.getDeltaMovement().y - 0.08D, -0.85D);
                Vec3 nextVel = new Vec3(this.dashDir.x * speed, vy, this.dashDir.z * speed);
                this.worm.setDeltaMovement(nextVel);
                this.worm.steerHeadToward(nextVel, 36.0F, 24.0F);
                this.worm.hasImpulse = true;
                this.worm.dealImpactDamage(this.dashDir, 1.45F, 8);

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

    /**
     * Calm territorial patrol when no combat target is present.
     * Moves slowly in gentle serpentine arcs, prefers open paths to avoid unnecessary terrain
     * damage, and only carves a tight escape tunnel if genuinely wedged or boxed into an enclosed
     * space after attempting to steer around.
     */
    private static final class CinderPatrolGoal extends Goal {
        private static final double PATROL_SPEED = 0.18D;

        private final CinderfresserEntity worm;
        private Vec3 waypoint = Vec3.ZERO;
        private Vec3 legStartPos = Vec3.ZERO;
        private Vec3 lastProgressPos = Vec3.ZERO;
        private int patrolTicks = 0;
        private int maxLegTicks = 110;
        private int restCooldown = 30;
        private int stuckTicks = 0;
        private int consecutiveBlockedLegs = 0;
        private boolean turnedAround = false;

        CinderPatrolGoal(CinderfresserEntity worm) {
            this.worm = worm;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (this.worm.getTarget() != null || this.worm.isCharging() || this.worm.isDashing()) {
                return false;
            }
            if (this.restCooldown > 0) {
                this.restCooldown--;
                return false;
            }
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            if (this.worm.getTarget() != null || this.worm.isCharging() || this.worm.isDashing()) {
                return false;
            }
            return this.patrolTicks < this.maxLegTicks
                    && this.worm.position().distanceToSqr(this.waypoint) > 12.0D;
        }

        @Override
        public void start() {
            this.worm.getNavigation().stop();
            this.worm.setUnderground(false);
            this.patrolTicks = 0;
            this.stuckTicks = 0;
            this.maxLegTicks = 90 + this.worm.random.nextInt(55);
            this.legStartPos = this.worm.position();
            this.lastProgressPos = this.legStartPos;
            this.waypoint = this.pickNextWaypoint();
            this.turnedAround = false;
        }

        private Vec3 pickNextWaypoint() {
            Level level = this.worm.level();
            double baseAngleRad = Math.toRadians(this.worm.getYRot() + 90.0F);
            double turnOffset = this.turnedAround
                    ? (this.worm.random.nextBoolean() ? 1.0D : -1.0D) * (1.85D + this.worm.random.nextDouble() * 0.9D)
                    : (this.worm.random.nextDouble() - 0.5D) * 2.1D;

            int minSafeY = level.getMinBuildHeight() + 10;
            int maxSafeY = level.dimension() == Level.NETHER ? 112 : level.getMaxBuildHeight() - 16;

            Vec3 fallbackOpen = null;
            for (int attempt = 0; attempt < 8; attempt++) {
                double angle = baseAngleRad + turnOffset + (attempt * 0.72D);
                double dist = 12.0D + this.worm.random.nextDouble() * 14.0D;
                double tx = this.worm.getX() + Math.cos(angle) * dist;
                double tz = this.worm.getZ() + Math.sin(angle) * dist;

                int startY = Mth.clamp(Mth.floor(this.worm.getY()), minSafeY, maxSafeY);
                int surfaceY = this.findNearbyGroundY(level, Mth.floor(tx), startY, Mth.floor(tz), minSafeY, maxSafeY);
                if (surfaceY != Integer.MIN_VALUE) {
                    Vec3 candidate = new Vec3(tx, Mth.clamp(surfaceY + 0.5D, minSafeY, maxSafeY), tz);
                    // Strongly prefer candidates with clear 3-block headroom so patrol avoids digging
                    if (this.hasOpenHeadroom(level, Mth.floor(tx), surfaceY, Mth.floor(tz))) {
                        return candidate;
                    }
                    if (fallbackOpen == null) {
                        fallbackOpen = candidate;
                    }
                }
            }
            if (fallbackOpen != null) {
                return fallbackOpen;
            }

            double fallbackAngle = baseAngleRad + (this.worm.random.nextDouble() - 0.5D) * 2.0D;
            return new Vec3(
                    this.worm.getX() + Math.cos(fallbackAngle) * 14.0D,
                    Mth.clamp(this.worm.getY(), minSafeY, maxSafeY),
                    this.worm.getZ() + Math.sin(fallbackAngle) * 14.0D
            );
        }

        private boolean hasOpenHeadroom(Level level, int x, int y, int z) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int dy = 0; dy < 3; dy++) {
                pos.set(x, y + dy, z);
                BlockState state = level.getBlockState(pos);
                if (!state.isAir() && state.blocksMotion()) {
                    return false;
                }
            }
            return true;
        }

        private int findNearbyGroundY(Level level, int x, int baseY, int z, int minY, int maxY) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int dy = 0; dy <= 8; dy++) {
                for (int sign : new int[]{1, -1}) {
                    if (dy == 0 && sign == -1) {
                        continue;
                    }
                    int y = baseY + dy * sign;
                    if (y < minY || y > maxY) {
                        continue;
                    }
                    pos.set(x, y, z);
                    BlockState ground = level.getBlockState(pos);
                    if (!ground.isAir() && ground.getFluidState().isEmpty() && ground.blocksMotion()) {
                        BlockState above = level.getBlockState(pos.above());
                        if (above.isAir() || !above.blocksMotion()) {
                            return y + 1;
                        }
                    }
                }
            }
            return Integer.MIN_VALUE;
        }

        @Override
        public void tick() {
            this.patrolTicks++;

            Vec3 toWp = this.waypoint.subtract(this.worm.position());
            Vec3 baseDir = toWp.lengthSqr() > 1.0E-5D ? toWp.normalize() : this.worm.getLookAngle();

            // Gentle serpentine sway while cruising slowly
            Vec3 right = new Vec3(-baseDir.z, 0.0D, baseDir.x);
            double sway = Mth.sin(this.patrolTicks * 0.065F) * 0.18D;
            Vec3 moveDir = baseDir.add(right.scale(sway)).normalize();

            boolean nearTerrain = this.worm.hasNearbySolidTerrain();
            boolean wedgedInWall = this.worm.isInWall(this.worm);
            boolean trappedEscapeMode = wedgedInWall || this.consecutiveBlockedLegs >= 2;

            this.worm.setNoGravity(nearTerrain && (moveDir.y > 0.08D || trappedEscapeMode));

            double vy;
            if (nearTerrain && (moveDir.y > 0.08D || trappedEscapeMode)) {
                vy = Mth.clamp(moveDir.y * PATROL_SPEED * 1.15D, -0.14D, 0.18D);
            } else {
                vy = Math.max(this.worm.getDeltaMovement().y - 0.04D, -0.30D);
            }

            Vec3 desiredVel = new Vec3(moveDir.x * PATROL_SPEED, vy, moveDir.z * PATROL_SPEED);
            this.worm.setDeltaMovement(this.worm.getDeltaMovement().lerp(desiredVel, 0.18D));
            this.worm.hasImpulse = true;

            // Avoid breaking blocks in open terrain; only carve a tight escape tunnel if wedged
            // inside walls or repeatedly boxed in (2+ blocked patrol legs)
            if (trappedEscapeMode && (this.worm.horizontalCollision || wedgedInWall) && (this.patrolTicks & 3) == 0) {
                boolean hitHardWall = this.worm.carveBlocksAhead(moveDir, 0.85D, 0.35D, 0.30D, true);
                if (hitHardWall) {
                    this.turnedAround = true;
                    this.patrolTicks = this.maxLegTicks;
                    return;
                }
            }

            if ((this.patrolTicks % 20) == 0) {
                if (this.worm.horizontalCollision || this.worm.position().distanceToSqr(this.lastProgressPos) < 0.8D) {
                    this.stuckTicks += 20;
                } else {
                    this.stuckTicks = 0;
                    if (this.worm.position().distanceToSqr(this.legStartPos) > 16.0D) {
                        this.consecutiveBlockedLegs = 0;
                    }
                }
                this.lastProgressPos = this.worm.position();
            }
            if (this.stuckTicks >= 40) {
                this.consecutiveBlockedLegs = Math.min(this.consecutiveBlockedLegs + 1, 4);
                this.turnedAround = true;
                this.patrolTicks = this.maxLegTicks;
            }
        }

        @Override
        public void stop() {
            this.worm.setNoGravity(false);
            if (!this.worm.isDashing() && !this.worm.isInWall(this.worm)) {
                this.worm.setUnderground(false);
            }
            // Shorter pause when trying to escape an enclosed space; calm 3.5-6.5s rest when cruising freely
            this.restCooldown = this.consecutiveBlockedLegs >= 2
                    ? 15
                    : 70 + this.worm.random.nextInt(60);
        }
    }
}
