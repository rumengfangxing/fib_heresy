package com.fib_heresy.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Common configuration for FIB: Heresy ({@code config/fib_heresy-common.toml}).
 */
public final class FibHeresyConfig {

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue MATRIARCH_DYNAMIC_DAMAGE_CAP_ENABLED;
    public static final ForgeConfigSpec.DoubleValue MATRIARCH_DAMAGE_CAP_PERCENT;
    public static final ForgeConfigSpec.IntValue MATRIARCH_COOLING_TENDRIL_STRIDE;
    public static final ForgeConfigSpec.BooleanValue MATRIARCH_DISABLE_SHADOW;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.push("matriarch");

        MATRIARCH_DYNAMIC_DAMAGE_CAP_ENABLED = builder
                .comment("If true, overrides Spore's static matriarch_damage_cap with a percentage of Matriarch's current max health.")
                .define("dynamicDamageCapEnabled", true);

        MATRIARCH_DAMAGE_CAP_PERCENT = builder
                .comment("Maximum percentage of Matriarch's current max health that a single hit can deal (default: 5.0 = 5%).")
                .defineInRange("damageCapPercent", 5.0D, 0.5D, 100.0D);

        MATRIARCH_COOLING_TENDRIL_STRIDE = builder
                .comment("Client render segment merge stride for Matriarch's 12 cooling tendrils (1 = vanilla 349 segments, 2 = 2x merged ~175 segments, 3 = 3x merged for max FPS).")
                .defineInRange("coolingTendrilRenderStride", 2, 1, 4);

        MATRIARCH_DISABLE_SHADOW = builder
                .comment("Disables Matriarch's 12-block radius entity shadow to avoid ~1,250 block-shape lookups per frame.")
                .define("disableMatriarchShadow", true);

        builder.pop();

        SPEC = builder.build();
    }

    private FibHeresyConfig() {
    }
}
