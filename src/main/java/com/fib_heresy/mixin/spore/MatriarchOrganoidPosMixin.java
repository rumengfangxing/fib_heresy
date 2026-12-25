package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import com.Harbinger.Spore.Sentities.Matriarch.SummonPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Spore 2.2.1 / 2.2.1a hotfix:
 * {@link Matriarch#summonOrganoid} computes a safe {@code spawnPos} via
 * {@link SummonPlacement#findSafeSpawn} but forgets to call {@code entity.setPos(...)},
 * spawning every Matriarch organoid at world origin {@code (0, 0, 0)}.
 *
 * <p>Forward-safe: if a future Spore update already sets a non-zero position on the entity
 * before {@code addFreshEntity}, this redirect leaves it untouched.
 */
@Mixin(value = Matriarch.class, remap = false)
public abstract class MatriarchOrganoidPosMixin {

    @Unique
    private static final ThreadLocal<BlockPos> FIB_HERESY$PENDING_SPAWN_POS = new ThreadLocal<>();

    @Redirect(
            method = "summonOrganoid",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Harbinger/Spore/Sentities/Matriarch/SummonPlacement;findSafeSpawn(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;IIDDLnet/minecraft/util/RandomSource;)Lnet/minecraft/core/BlockPos;"
            ),
            require = 0
    )
    private BlockPos fibHeresy$captureOrganoidSpawnPos(
            ServerLevel level,
            BlockPos basePos,
            int index,
            int hordeSize,
            double minRadius,
            double maxRadius,
            RandomSource random
    ) {
        BlockPos pos = SummonPlacement.findSafeSpawn(level, basePos, index, hordeSize, minRadius, maxRadius, random);
        if (pos != null) {
            FIB_HERESY$PENDING_SPAWN_POS.set(pos);
        } else {
            FIB_HERESY$PENDING_SPAWN_POS.remove();
        }
        return pos;
    }

    @Redirect(
            method = "summonOrganoid",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z",
                    remap = true
            ),
            require = 0
    )
    private boolean fibHeresy$applyOrganoidSpawnPos(ServerLevel serverLevel, Entity entity) {
        BlockPos pos = FIB_HERESY$PENDING_SPAWN_POS.get();
        FIB_HERESY$PENDING_SPAWN_POS.remove();
        if (pos != null && entity.position().lengthSqr() < 1.0E-4) {
            entity.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        }
        return serverLevel.addFreshEntity(entity);
    }
}
