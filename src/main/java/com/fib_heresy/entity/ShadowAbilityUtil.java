package com.fib_heresy.entity;

import com.Harbinger.Spore.Core.Seffects;
import com.Harbinger.Spore.Core.Sparticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public final class ShadowAbilityUtil {

    private ShadowAbilityUtil() {}

    /**
     * Spawns a lingering Spore toxic gas cloud at the given position when a shadow creature
     * teleports away from water damage.
     */
    public static void spawnSporeToxicCloud(Level level, double x, double y, double z, LivingEntity owner, float radius, int durationTicks) {
        if (level.isClientSide) {
            return;
        }
        AreaEffectCloud cloud = new AreaEffectCloud(level, x, y + 0.25D, z);
        cloud.setOwner(owner);
        cloud.setRadius(radius);
        cloud.setRadiusOnUse(-0.2F);
        cloud.setWaitTime(5);
        cloud.setDuration(durationTicks);
        cloud.setRadiusPerTick(-cloud.getRadius() / (float) cloud.getDuration());
        cloud.setFixedColor(0x5E8C31);
        cloud.setParticle(Sparticles.SPORE_PARTICLE.get());

        cloud.addEffect(new MobEffectInstance(Seffects.CORROSION.get(), 140, 0));
        cloud.addEffect(new MobEffectInstance(Seffects.MYCELIUM.get(), 200, 0));

        level.addFreshEntity(cloud);

        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(Sparticles.SPORE_PARTICLE.get(), x, y + 0.8D, z, 28, radius * 0.45D, 0.5D, radius * 0.45D, 0.04D);
            serverLevel.sendParticles(ParticleTypes.PORTAL, x, y + 1.0D, z, 18, 0.45D, 0.9D, 0.45D, 0.15D);
        }
    }

    /**
     * Attempts an Enderman-style random teleport up to a given horizontal radius.
     */
    public static boolean tryRandomTeleport(LivingEntity entity, double maxHorizontalRadius) {
        if (entity.level().isClientSide || !entity.isAlive()) {
            return false;
        }
        RandomSource random = entity.getRandom();
        for (int attempt = 0; attempt < 16; attempt++) {
            double tx = entity.getX() + (random.nextDouble() - 0.5D) * (maxHorizontalRadius * 2.0D);
            double ty = entity.getY() + (random.nextInt(17) - 8);
            double tz = entity.getZ() + (random.nextDouble() - 0.5D) * (maxHorizontalRadius * 2.0D);
            if (teleportTo(entity, tx, ty, tz)) {
                return true;
            }
        }
        return false;
    }

    private static boolean teleportTo(LivingEntity entity, double x, double y, double z) {
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos(x, y, z);
        Level level = entity.level();

        while (mutable.getY() > level.getMinBuildHeight() && !level.getBlockState(mutable).blocksMotion()) {
            mutable.move(Direction.DOWN);
        }

        BlockState state = level.getBlockState(mutable);
        boolean solid = state.blocksMotion();
        boolean isWater = state.getFluidState().is(FluidTags.WATER);
        if (!solid || isWater) {
            return false;
        }

        double oldX = entity.getX();
        double oldY = entity.getY();
        double oldZ = entity.getZ();

        boolean moved = entity.randomTeleport(x, mutable.getY() + 1.0D, z, true);
        if (moved) {
            level.playSound(null, oldX, oldY, oldZ, SoundEvents.ENDERMAN_TELEPORT, entity.getSoundSource(), 1.0F, 0.85F);
            entity.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.0F, 0.85F);
            if (level instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.PORTAL, oldX, oldY + 1.2D, oldZ, 20, 0.35D, 0.9D, 0.35D, 0.2D);
            }
        }
        return moved;
    }
}
