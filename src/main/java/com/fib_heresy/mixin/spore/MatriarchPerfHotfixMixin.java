package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Core.Sblocks;
import com.Harbinger.Spore.ExtremelySusThings.Utilities;
import com.Harbinger.Spore.Sentities.AmbientSparks;
import com.Harbinger.Spore.Sentities.CasingGenerator;
import com.Harbinger.Spore.Sentities.Fungoid.Worker;
import com.Harbinger.Spore.Sentities.Matriarch.IkMatriarchBody;
import com.Harbinger.Spore.Sentities.Matriarch.IkMatriarchCoolingTendrils;
import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import com.Harbinger.Spore.Sentities.Matriarch.MatriarchOffensiveTentacles;
import com.fib_heresy.config.FibHeresyConfig;
import com.fib_heresy.util.MatriarchPerfStats;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Spore 2.2.1 / 2.2.1a performance hotfix for {@link Matriarch}:
 * <ol>
 *   <li><b>Analytical spherical-shell scan + chunk guard</b> in {@code calculateCasingPos} and
 *       {@code cleanAndRecalculateFloorPositions}: replaces the 16.97M-iteration cubic {@code sqrt}
 *       loop with an exact vertical shell band {@code [minDy, maxDy]}, caches loaded-chunk checks per
 *       chunk column, and uses a single reusable {@link BlockPos.MutableBlockPos}.</li>
 *   <li><b>O(1) swap-and-pop + per-burst block budget</b> in {@code buildFloor},
 *       {@code buildHardBiomass}, {@code buildCasing}, and {@code buildMyceliumCasing}:
 *       eliminates the {@code O(N^2)} {@code ArrayList.remove(Object)} freeze and caps each 5-second
 *       placement burst while keeping identical dome, floor, downward-spiral, and fungal-stalk output
 *       using {@link Block#UPDATE_CLIENTS} (flag 2).</li>
 *   <li><b>Scream particle throttling</b> in {@code sendParticleLine} (75% reduction) and
 *       <b>clientSparks cap (max 12)</b> in {@code addSpark} to prevent 8GB RAM GC storms.</li>
 *   <li><b>Worker journey chunk-load cap</b> in {@code sendFungoidsAround}: filters targets via
 *       {@code TARGET_SELECTOR} and caps simultaneous 2,000-block chunk-loading Worker expeditions to
 *       2 per Matriarch (preventing 250+ force-loaded chunks OOM on 8GB RAM).</li>
 * </ol>
 */
@Mixin(value = Matriarch.class, remap = false)
public abstract class MatriarchPerfHotfixMixin {

    @Unique
    private static final int FIB_HERESY$FLOOR_BUDGET = 64;
    @Unique
    private static final int FIB_HERESY$CASING_BUDGET = 96;
    @Unique
    private static final int FIB_HERESY$MAX_QUEUE_ENTRIES = 24000;
    @Unique
    private static final int FIB_HERESY$MAX_CLIENT_SPARKS = 12;
    @Unique
    private static final int FIB_HERESY$MAX_JOURNEY_WORKERS = 2;

    @Shadow
    @Final
    private static EntityDataAccessor<BlockPos> DOME_SPOT;

    @Shadow
    @Final
    private List<BlockPos> floorPositions;

    @Shadow
    @Final
    private List<BlockPos> casingPositionsHB;

    @Shadow
    @Final
    private List<BlockPos> casingPositionsPlating;

    @Shadow
    @Final
    private List<BlockPos> casingPositionsMycelium;

    @Shadow
    @Final
    private List<Block> floorBlocks;

    @Shadow
    protected List<AmbientSparks> clientSparks;

    @Shadow
    public abstract boolean isScreaming();

    @Unique
    private static BlockPos fibHeresy$popRandom(List<BlockPos> list, RandomSource random) {
        int size = list.size();
        int idx = random.nextInt(size);
        int last = size - 1;
        BlockPos chosen = list.get(idx);
        if (idx != last) {
            list.set(idx, list.get(last));
        }
        list.remove(last);
        return chosen;
    }

    /**
     * Overrides {@link CasingGenerator#cleanArea(Level, BlockPos)} on {@link Matriarch} directly
     * (Mixin 0.8.5 forbids {@code @Inject} inside interface mixins). Replaces the 807,651-iteration
     * hemisphere triple loop with a bounded 512-probe random hemisphere sampler (max 64 breaks/call)
     * using squared-distance rejection and loaded-chunk guards.
     */
    public void cleanArea(Level level, BlockPos pos) {
        if (level == null || level.isClientSide() || pos == null) {
            return;
        }
        final int cleanRadius = 58;
        final int cleanRadiusSq = cleanRadius * cleanRadius;
        final int probesPerCall = 512;
        final int maxBreaksPerCall = 64;

        RandomSource random = CasingGenerator.randomSource;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int ox = pos.getX();
        int oy = pos.getY();
        int oz = pos.getZ();
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int broken = 0;

        for (int probe = 0; probe < probesPerCall && broken < maxBreaksPerCall; probe++) {
            int dx = random.nextInt(cleanRadius * 2 + 1) - cleanRadius;
            int dy = random.nextInt(cleanRadius + 1);
            int dz = random.nextInt(cleanRadius * 2 + 1) - cleanRadius;
            if (dx * dx + dy * dy + dz * dz > cleanRadiusSq) {
                continue;
            }
            int by = oy + dy;
            if (by < minY || by > maxY) {
                continue;
            }
            int bx = ox + dx;
            int bz = oz + dz;
            if (!level.hasChunk(bx >> 4, bz >> 4)) {
                continue;
            }
            cursor.set(bx, by, bz);
            BlockState state = level.getBlockState(cursor);
            if (state.isAir()) {
                continue;
            }
            float hardness = state.getDestroySpeed(level, cursor);
            if (hardness > -1.0F && hardness < 10.0F) {
                level.destroyBlock(cursor, false);
                broken++;
            }
        }
    }

    @Inject(method = "addSpark", at = @At("HEAD"), require = 0)
    private void fibHeresy$capClientSparks(Vec3 start, Vec3 end, CallbackInfo ci) {
        while (this.clientSparks.size() >= FIB_HERESY$MAX_CLIENT_SPARKS) {
            this.clientSparks.remove(0);
        }
    }

    @Inject(method = "sendFungoidsAround", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$capWorkerJourneys(List<LivingEntity> targets, CallbackInfo ci) {
        ci.cancel();
        Matriarch self = (Matriarch) (Object) this;
        Level level = self.level();
        AABB aabb = self.getBoundingBox().inflate(64.0);
        List<Worker> workers = level.getEntitiesOfClass(Worker.class, aabb);
        if (workers.isEmpty()) {
            return;
        }

        List<LivingEntity> validTargets = new ArrayList<>();
        if (targets != null && !targets.isEmpty()) {
            for (LivingEntity entity : targets) {
                if (entity != null && Utilities.TARGET_SELECTOR.Test(entity)) {
                    validTargets.add(entity);
                }
            }
        }

        List<Worker> assigned = new ArrayList<>(workers.size());
        int activeJourneys = 0;
        if (!validTargets.isEmpty()) {
            RandomSource rng = self.getRandom();
            for (Worker worker : workers) {
                if (worker.getJourney()) {
                    activeJourneys++;
                    continue;
                }
                LivingEntity chosen = validTargets.get(rng.nextInt(validTargets.size()));
                worker.setCheckPosition(chosen.getOnPos());
                assigned.add(worker);
            }
        }

        if (assigned.size() > 10 && activeJourneys < FIB_HERESY$MAX_JOURNEY_WORKERS) {
            int toDispatch = FIB_HERESY$MAX_JOURNEY_WORKERS - activeJourneys;
            for (Worker worker : assigned) {
                if (toDispatch <= 0) {
                    break;
                }
                Vec3 dest = Utilities.generatePositionAwayCY(self.position(), 2000.0);
                worker.setJourney(true);
                worker.setCheckPosition(new BlockPos((int) dest.x, (int) dest.y, (int) dest.z));
                toDispatch--;
            }
        }
    }

    @Inject(method = "calculateCasingPos", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$fastCalculateCasingPos(BlockPos pos, int radius, int thickness, boolean inner, CallbackInfo ci) {
        ci.cancel();
        Matriarch self = (Matriarch) (Object) this;
        Level level = self.level();
        if (level.isClientSide() || pos == null) {
            return;
        }

        double shellOuter = radius + thickness * 0.5;
        double shellInner = Math.max(0.0, radius - thickness * 0.5);
        double bandSize = (shellOuter - shellInner) / 3.0;
        double coreOuter = shellOuter - bandSize;
        double coreInner = shellInner + bandSize;

        double shellOuterSq = shellOuter * shellOuter;
        double shellInnerSq = shellInner * shellInner;
        double coreOuterSq = coreOuter * coreOuter;
        double coreInnerSq = coreInner * coreInner;

        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int ox = pos.getX();
        int oy = pos.getY();
        int oz = pos.getZ();

        List<BlockPos> outerList = inner ? this.casingPositionsMycelium : this.casingPositionsPlating;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        int lastChunkX = Integer.MIN_VALUE;
        int lastChunkZ = Integer.MIN_VALUE;
        boolean lastChunkLoaded = false;

        for (int dx = -radius; dx <= radius; dx++) {
            int dxSq = dx * dx;
            if (dxSq > shellOuterSq) {
                continue;
            }
            int maxDz = (int) Math.floor(Math.sqrt(shellOuterSq - dxSq));
            if (maxDz > radius) {
                maxDz = radius;
            }
            int bx = ox + dx;
            int cx = bx >> 4;

            for (int dz = -maxDz; dz <= maxDz; dz++) {
                int bz = oz + dz;
                int cz = bz >> 4;
                if (cx != lastChunkX || cz != lastChunkZ) {
                    lastChunkX = cx;
                    lastChunkZ = cz;
                    lastChunkLoaded = level.hasChunk(cx, cz);
                }
                if (!lastChunkLoaded) {
                    continue;
                }

                int horizSq = dxSq + dz * dz;
                if (horizSq > shellOuterSq) {
                    continue;
                }

                int maxDy = (int) Math.floor(Math.sqrt(shellOuterSq - horizSq));
                if (maxDy > radius) {
                    maxDy = radius;
                }
                int minDy = horizSq < shellInnerSq
                        ? (int) Math.ceil(Math.sqrt(shellInnerSq - horizSq))
                        : 0;

                fibHeresy$scanVerticalBand(
                        self, level, cursor, bx, oy, bz,
                        Math.max(minY - oy, minDy), Math.min(maxY - oy, maxDy),
                        horizSq, shellInnerSq, shellOuterSq, coreInnerSq, coreOuterSq,
                        outerList
                );

                int negMax = -Math.max(1, minDy);
                int negMin = -maxDy;
                if (negMin <= negMax) {
                    fibHeresy$scanVerticalBand(
                            self, level, cursor, bx, oy, bz,
                            Math.max(minY - oy, negMin), Math.min(maxY - oy, negMax),
                            horizSq, shellInnerSq, shellOuterSq, coreInnerSq, coreOuterSq,
                            outerList
                    );
                }

                if (outerList.size() >= FIB_HERESY$MAX_QUEUE_ENTRIES
                        && this.casingPositionsHB.size() >= FIB_HERESY$MAX_QUEUE_ENTRIES) {
                    return;
                }
            }
        }
    }

    @Unique
    private void fibHeresy$scanVerticalBand(
            Matriarch self,
            Level level,
            BlockPos.MutableBlockPos cursor,
            int bx,
            int oy,
            int bz,
            int dyStart,
            int dyEnd,
            int horizSq,
            double shellInnerSq,
            double shellOuterSq,
            double coreInnerSq,
            double coreOuterSq,
            List<BlockPos> outerList
    ) {
        if (dyStart > dyEnd) {
            return;
        }
        for (int dy = dyStart; dy <= dyEnd; dy++) {
            double distSq = horizSq + (double) dy * dy;
            boolean inside = distSq > coreInnerSq && distSq <= coreOuterSq;
            boolean outer = !inside && distSq > shellInnerSq && distSq <= shellOuterSq;
            if (!outer && !inside) {
                continue;
            }
            if (outer && outerList.size() >= FIB_HERESY$MAX_QUEUE_ENTRIES) {
                continue;
            }
            if (inside && this.casingPositionsHB.size() >= FIB_HERESY$MAX_QUEUE_ENTRIES) {
                continue;
            }
            cursor.set(bx, oy + dy, bz);
            BlockState state = level.getBlockState(cursor);
            if (state.isSolidRender(level, cursor) || state.is(Blocks.BEDROCK) || !self.compare(level, cursor)) {
                continue;
            }
            BlockPos immutable = cursor.immutable();
            if (outer) {
                outerList.add(immutable);
            } else {
                this.casingPositionsHB.add(immutable);
            }
        }
    }

    @Inject(method = "cleanAndRecalculateFloorPositions", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$fastRecalculateFloor(BlockPos pos, CallbackInfo ci) {
        ci.cancel();
        Matriarch self = (Matriarch) (Object) this;
        Level level = self.level();
        if (level.isClientSide() || pos == null) {
            return;
        }
        this.floorPositions.clear();

        int radius = 128;
        int radiusSq = radius * radius;
        int ox = pos.getX();
        int oy = pos.getY();
        int oz = pos.getZ();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        int lastChunkX = Integer.MIN_VALUE;
        int lastChunkZ = Integer.MIN_VALUE;
        boolean lastChunkLoaded = false;

        for (int dx = -radius; dx <= radius; dx++) {
            int dxSq = dx * dx;
            int maxDz = (int) Math.floor(Math.sqrt(radiusSq - dxSq));
            int bx = ox + dx;
            int cx = bx >> 4;

            for (int dz = -maxDz; dz <= maxDz; dz++) {
                int bz = oz + dz;
                int cz = bz >> 4;
                if (cx != lastChunkX || cz != lastChunkZ) {
                    lastChunkX = cx;
                    lastChunkZ = cz;
                    lastChunkLoaded = level.hasChunk(cx, cz);
                }
                if (!lastChunkLoaded) {
                    continue;
                }
                for (int y = 0; y < 3; y++) {
                    cursor.set(bx, oy - y, bz);
                    BlockState state = level.getBlockState(cursor);
                    if (this.floorBlocks.contains(state.getBlock()) || state.is(Blocks.BEDROCK)) {
                        continue;
                    }
                    if (!state.isAir()) {
                        float hardness = state.getDestroySpeed(level, cursor);
                        if (!(hardness > -1.0F && hardness < 10.0F)) {
                            continue;
                        }
                    }
                    this.floorPositions.add(cursor.immutable());
                    if (this.floorPositions.size() >= FIB_HERESY$MAX_QUEUE_ENTRIES) {
                        return;
                    }
                }
            }
        }
    }

    @Inject(method = "buildFloor", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$budgetedBuildFloor(CallbackInfo ci) {
        ci.cancel();
        if (this.floorPositions.isEmpty() || this.floorBlocks.isEmpty()) {
            return;
        }
        Matriarch self = (Matriarch) (Object) this;
        Level level = self.level();
        RandomSource random = CasingGenerator.randomSource;
        int budget = Math.min(FIB_HERESY$FLOOR_BUDGET, this.floorPositions.size());
        for (int i = 0; i < budget && !this.floorPositions.isEmpty(); i++) {
            BlockPos blockPos = fibHeresy$popRandom(this.floorPositions, random);
            if (!level.isLoaded(blockPos)) {
                continue;
            }
            BlockState state = this.floorBlocks.get(random.nextInt(this.floorBlocks.size())).defaultBlockState();
            level.setBlock(blockPos, state, Block.UPDATE_CLIENTS);
        }
    }

    @Inject(method = "buildHardBiomass", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$budgetedBuildHardBiomass(CallbackInfo ci) {
        ci.cancel();
        if (this.casingPositionsHB.isEmpty()) {
            return;
        }
        Matriarch self = (Matriarch) (Object) this;
        Level level = self.level();
        RandomSource random = CasingGenerator.randomSource;
        BlockState state = Sblocks.CALCIFIED_BIOMASS_BLOCK.get().defaultBlockState();
        int budget = Math.min(FIB_HERESY$CASING_BUDGET, this.casingPositionsHB.size());
        for (int i = 0; i < budget && !this.casingPositionsHB.isEmpty(); i++) {
            BlockPos blockPos = fibHeresy$popRandom(this.casingPositionsHB, random);
            if (!level.isLoaded(blockPos)) {
                continue;
            }
            level.setBlock(blockPos, state, Block.UPDATE_CLIENTS);
        }
    }

    @Inject(method = "buildCasing", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$budgetedBuildCasing(CallbackInfo ci) {
        ci.cancel();
        if (this.casingPositionsPlating.isEmpty()) {
            return;
        }
        Matriarch self = (Matriarch) (Object) this;
        Level level = self.level();
        RandomSource random = CasingGenerator.randomSource;
        BlockState shellState = Sblocks.FUNGAL_SHELL.get().defaultBlockState();
        BlockPos sit = self.getEntityData().get(DOME_SPOT);
        int budget = Math.min(FIB_HERESY$CASING_BUDGET, this.casingPositionsPlating.size());
        for (int i = 0; i < budget && !this.casingPositionsPlating.isEmpty(); i++) {
            BlockPos blockPos = fibHeresy$popRandom(this.casingPositionsPlating, random);
            if (!level.isLoaded(blockPos)) {
                continue;
            }
            level.setBlock(blockPos, shellState, Block.UPDATE_CLIENTS);
            if (random.nextFloat() < 0.005F) {
                int val = Math.abs(blockPos.getY() - sit.getY());
                if (val > 75 && val < 85) {
                    self.generateDownwardSpiral(
                            blockPos,
                            self,
                            random.nextIntBetweenInclusive(8, 32),
                            random.nextIntBetweenInclusive(4, 9),
                            random.nextIntBetweenInclusive(4, 7),
                            random.nextIntBetweenInclusive(6, 13),
                            2,
                            Sblocks.MYCELIUM_BLOCK.get()
                    );
                }
                self.createFungalStalks(blockPos, level);
            }
        }
    }

    @Inject(method = "buildMyceliumCasing", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$budgetedBuildMyceliumCasing(CallbackInfo ci) {
        ci.cancel();
        if (this.casingPositionsMycelium.isEmpty()) {
            return;
        }
        Matriarch self = (Matriarch) (Object) this;
        Level level = self.level();
        RandomSource random = CasingGenerator.randomSource;
        BlockState myceliumState = Sblocks.MYCELIUM_BLOCK.get().defaultBlockState();
        int budget = Math.min(FIB_HERESY$CASING_BUDGET, this.casingPositionsMycelium.size());
        for (int i = 0; i < budget && !this.casingPositionsMycelium.isEmpty(); i++) {
            BlockPos blockPos = fibHeresy$popRandom(this.casingPositionsMycelium, random);
            if (!level.isLoaded(blockPos)) {
                continue;
            }
            level.setBlock(blockPos, myceliumState, Block.UPDATE_CLIENTS);
            if (random.nextFloat() < 0.005F) {
                self.createFungalStalks(blockPos, level);
            }
        }
    }

    @Inject(method = "sendParticleLine", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$throttleScreamParticles(
            Level level,
            Vec3 from,
            Vec3 to,
            ParticleOptions particle,
            double spacing,
            double jitter,
            double speed,
            CallbackInfo ci
    ) {
        Matriarch self = (Matriarch) (Object) this;
        if (this.isScreaming() && (self.tickCount & 3) != 0) {
            ci.cancel();
        }
    }

    @Unique
    private double fibHeresy$nearestPlayerDistSq = 0.0D;

    @Unique
    private int fibHeresy$lastPlayerDistCheckTick = -100;

    @Unique
    private int fibHeresy$getIkDivisor(Matriarch self) {
        if (!FibHeresyConfig.isRemoteIkThrottleEnabled()) {
            return 1;
        }
        if (MatriarchPerfStats.isMatriarchActive(self)) {
            return 1;
        }
        int tick = self.tickCount;
        if (tick - this.fibHeresy$lastPlayerDistCheckTick >= 10 || tick < this.fibHeresy$lastPlayerDistCheckTick) {
            this.fibHeresy$lastPlayerDistCheckTick = tick;
            this.fibHeresy$nearestPlayerDistSq = MatriarchPerfStats.computeNearestPlayerDistSq(self);
        }
        return MatriarchPerfStats.computeIkDivisor(this.fibHeresy$nearestPlayerDistSq, false);
    }

    @Redirect(
            method = {"tick", "m_8119_"},
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Harbinger/Spore/Sentities/Matriarch/IkMatriarchBody;applyIK()V"
            ),
            require = 0
    )
    private void fibHeresy$throttleBodyIk(IkMatriarchBody body) {
        Matriarch self = (Matriarch) (Object) this;
        int divisor = this.fibHeresy$getIkDivisor(self);
        if (divisor > 1 && ((self.tickCount + self.getId()) % divisor) != 0) {
            MatriarchPerfStats.recordIkSkipped(self.level().isClientSide);
            return;
        }
        MatriarchPerfStats.recordIkExecuted(self.level().isClientSide);
        body.applyIK();
    }

    @Redirect(
            method = {"tick", "m_8119_"},
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Harbinger/Spore/Sentities/Matriarch/IkMatriarchCoolingTendrils;applyIK()V"
            ),
            require = 0
    )
    private void fibHeresy$throttleCoolingIk(IkMatriarchCoolingTendrils tendrils) {
        Matriarch self = (Matriarch) (Object) this;
        int divisor = this.fibHeresy$getIkDivisor(self);
        if (divisor > 1 && ((self.tickCount + self.getId()) % divisor) != 0) {
            MatriarchPerfStats.recordIkSkipped(self.level().isClientSide);
            return;
        }
        MatriarchPerfStats.recordIkExecuted(self.level().isClientSide);
        tendrils.applyIK();
    }

    @Redirect(
            method = {"tick", "m_8119_"},
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Harbinger/Spore/Sentities/Matriarch/MatriarchOffensiveTentacles;applyIK()V"
            ),
            require = 0
    )
    private void fibHeresy$throttleOffensiveIk(MatriarchOffensiveTentacles tentacles) {
        Matriarch self = (Matriarch) (Object) this;
        int divisor = this.fibHeresy$getIkDivisor(self);
        // Only throttle offensive tentacles when completely idle and >96 blocks away
        if (divisor >= 4 && ((self.tickCount + self.getId()) % divisor) != 0) {
            MatriarchPerfStats.recordIkSkipped(self.level().isClientSide);
            return;
        }
        MatriarchPerfStats.recordIkExecuted(self.level().isClientSide);
        tentacles.applyIK();
    }
}
