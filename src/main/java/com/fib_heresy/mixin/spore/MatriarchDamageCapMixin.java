package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import com.fib_heresy.config.FibHeresyConfig;
import net.minecraftforge.common.ForgeConfigSpec;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Replaces {@link Matriarch}'s static {@code matriarch_damage_cap} (default 30.0) with a
 * configurable percentage of current {@link Matriarch#getMaxHealth()} (default 5%) in both
 * {@code hurt} ({@code m_6469_}) and {@code setHealth} ({@code m_21153_}), so modpack max-HP
 * scaling and dynamic attribute boosts keep boss pacing consistent.
 */
@Mixin(value = Matriarch.class, remap = false)
public abstract class MatriarchDamageCapMixin {

    @Unique
    private Object fibHeresy$resolveDynamicCap(ForgeConfigSpec.ConfigValue<Double> configValue) {
        boolean enabled = !FibHeresyConfig.SPEC.isLoaded()
                || FibHeresyConfig.MATRIARCH_DYNAMIC_DAMAGE_CAP_ENABLED.get();
        if (!enabled) {
            return configValue.get();
        }
        Matriarch self = (Matriarch) (Object) this;
        double maxHealth = self.getMaxHealth();
        if (maxHealth <= 0.0D || !Double.isFinite(maxHealth)) {
            return configValue.get();
        }
        double percent = FibHeresyConfig.SPEC.isLoaded()
                ? FibHeresyConfig.MATRIARCH_DAMAGE_CAP_PERCENT.get()
                : 5.0D;
        return Math.max(1.0D, maxHealth * (percent / 100.0D));
    }

    @Redirect(
            method = {
                    "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
                    "m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z"
            },
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$ConfigValue;get()Ljava/lang/Object;"
            )
    )
    private Object fibHeresy$capHurtToPercentMaxHealth(ForgeConfigSpec.ConfigValue<Double> configValue) {
        return this.fibHeresy$resolveDynamicCap(configValue);
    }

    @Redirect(
            method = {
                    "setHealth(F)V",
                    "m_21153_(F)V"
            },
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/ForgeConfigSpec$ConfigValue;get()Ljava/lang/Object;"
            )
    )
    private Object fibHeresy$capSetHealthToPercentMaxHealth(ForgeConfigSpec.ConfigValue<Double> configValue) {
        return this.fibHeresy$resolveDynamicCap(configValue);
    }
}
