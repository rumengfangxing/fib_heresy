package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.ExtremelySusThings.MatriarchDataStorage;
import com.Harbinger.Spore.Sentities.Matriarch.MatriarchNeocortex.MatriarchExperimentingEnvironment;
import com.Harbinger.Spore.Sentities.Matriarch.MatriarchNeocortex.PlayerTracker;
import com.Harbinger.Spore.sEvents.MatriarchEventsReader;
import com.fib_heresy.registry.HeresyTags;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.level.LevelEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

/**
 * Spore 2.2.1 / 2.2.1a hotfixes for {@link MatriarchEventsReader}:
 * <ol>
 *   <li>Prevents {@code eraseData(LevelEvent.Unload)} from wiping all static Neocortex maps
 *       whenever a non-primary dimension unloads while the server is still running.</li>
 *   <li>Prevents beneficial potions/beacons on {@link ServerPlayer} from rewarding {@code toxicMobs}.</li>
 *   <li>Fixes dead-code {@code ProjectileReader} so projectile {@code getOwner()} properly trains
 *       ranged mobs and {@code spore:ballistic} for bows, guns (e.g. TACZ), and infected shooters.</li>
 *   <li>Fixes {@code isExperimentingArea(BlockPos)} using {@code Math.abs(x1) - Math.abs(x2)},
 *       which mirrored negative coordinates onto positive ones.</li>
 * </ol>
 */
@Mixin(value = MatriarchEventsReader.class, remap = false)
public abstract class MatriarchEventsHotfixMixin {

    @Inject(method = "eraseData", at = @At("HEAD"), cancellable = true, require = 0)
    private static void fibHeresy$guardDimensionUnloadWipe(LevelEvent.Unload event, CallbackInfo ci) {
        LevelAccessor levelAccessor = event.getLevel();
        if (levelAccessor instanceof ServerLevel serverLevel && serverLevel.getServer().isRunning()) {
            // Only allow full static cache wipe during server shutdown / world exit.
            ci.cancel();
        }
    }

    @Inject(method = "EffectReader", at = @At("HEAD"), cancellable = true, require = 0)
    private static void fibHeresy$ignoreBeneficialPlayerEffects(MobEffectEvent.Applicable event, CallbackInfo ci) {
        if (event.getEntity() instanceof ServerPlayer) {
            MobEffectInstance instance = event.getEffectInstance();
            if (instance != null && instance.getEffect().isBeneficial()) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "ProjectileReader", at = @At("HEAD"), cancellable = true, require = 0)
    private static void fibHeresy$fixProjectileOwnerTracking(ProjectileImpactEvent event, CallbackInfo ci) {
        ci.cancel();
        if (MatriarchDataStorage.MATRIARCH_LIST.isEmpty()) {
            return;
        }
        Projectile projectile = event.getProjectile();
        if (projectile == null) {
            return;
        }
        Entity owner = projectile.getOwner();
        if (owner == null) {
            return;
        }
        MatriarchExperimentingEnvironment environment = MatriarchEventsReader.isExperimentingArea(projectile.blockPosition());
        if (environment != null && owner.getType().is(HeresyTags.SPORE_FUNGUS_ENTITIES)) {
            environment.rewardRangedMobs();
            if (Math.random() < 0.5) {
                environment.setEffectIds("spore:ballistic");
            }
        }
        if (owner instanceof ServerPlayer player) {
            PlayerTracker tracker = MatriarchEventsReader.tracker(player);
            if (tracker != null) {
                tracker.rewardRangedMobs();
                tracker.addAttribute("spore:ballistic");
            }
        }
    }

    @Inject(method = "isExperimentingArea", at = @At("HEAD"), cancellable = true, require = 0)
    private static void fibHeresy$fixMirroredExperimentingArea(BlockPos pos, CallbackInfoReturnable<MatriarchExperimentingEnvironment> cir) {
        if (pos == null) {
            cir.setReturnValue(null);
            return;
        }
        Collection<MatriarchExperimentingEnvironment> environments = MatriarchDataStorage.getExperimentingEnvironmentMap();
        if (environments.isEmpty()) {
            cir.setReturnValue(null);
            return;
        }
        for (MatriarchExperimentingEnvironment environment : environments) {
            BlockPos envPos = environment.getBlockPos();
            if (envPos == null) {
                continue;
            }
            if (Math.abs(pos.getX() - envPos.getX()) <= 48 && Math.abs(pos.getZ() - envPos.getZ()) <= 48) {
                cir.setReturnValue(environment);
                return;
            }
        }
        cir.setReturnValue(null);
    }
}
