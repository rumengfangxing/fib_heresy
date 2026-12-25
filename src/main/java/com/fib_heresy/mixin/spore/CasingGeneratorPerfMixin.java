package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Sentities.CasingGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Spore 2.2.1 / 2.2.1a performance hotfix for {@link CasingGenerator#cleanArea}:
 * replaces the 807,651-iteration synchronous hemisphere triple loop (called every 5s by Matriarch)
 * with a bounded 512-probe random hemisphere sampler using a single {@link BlockPos.MutableBlockPos},
 * squared-distance rejection, and loaded-chunk guards.
 */
@Mixin(value = CasingGenerator.class, remap = false)
public interface CasingGeneratorPerfMixin {

    @Inject(method = "cleanArea", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$budgetedCleanArea(Level level, BlockPos pos, CallbackInfo ci) {
        ci.cancel();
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
}
