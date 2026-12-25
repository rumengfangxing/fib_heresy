package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import net.minecraftforge.common.ForgeConfigSpec;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Replaces {@link Matriarch}'s static {@code matriarch_damage_cap} (default 30.0) with a dynamic
 * 5% of current {@link Matriarch#getMaxHealth()} cap in both {@code hurt} and {@code setHealth},
 * so modpack max-HP scaling and dynamic attribute boosts keep boss pacing consistent.
 */
@Mixin(Matriarch.class)
public abstract class MatriarchDamageCapMixin {

    @Unique
    private static final double FIB_HERESY$MAX_HEALTH_CAP_RATIO = 0.05D;

    @Unique
    private Object fibHeresy$resolveDynamicCap(ForgeConfigSpec.ConfigValue<Double> configValue) {
        Matriarch self = (Matriarch) (Object) this;
        double maxHealth = self.getMaxHealth();
        if (maxHealth <= 0.0D || !Double.isFinite(maxHealth)) {
            return configValue.get();
        }
        return Math.max(1.0D, maxHealth * FIB_HERESY$MAX_HEALTH_CAP_RATIO);
    }

    @Redirect(
            method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$ConfigValue;get()Ljava/lang/Object;",
                    remap = false
            )
    )
    private Object fibHeresy$capHurtToFivePercentMaxHealth(ForgeConfigSpec.ConfigValue<Double> configValue) {
        return this.fibHeresy$resolveDynamicCap(configValue);
    }

    @Redirect(
            method = "setHealth(F)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$ConfigValue;get()Ljava/lang/Object;",
                    remap = false
            )
    )
    private Object fibHeresy$capSetHealthToFivePercentMaxHealth(ForgeConfigSpec.ConfigValue<Double> configValue) {
        return this.fibHeresy$resolveDynamicCap(configValue);
    }
}
