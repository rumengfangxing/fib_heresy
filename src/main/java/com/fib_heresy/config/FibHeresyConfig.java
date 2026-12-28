package com.fib_heresy.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Common configuration for FIB: Heresy ({@code config/fib_heresy-common.toml}).
 */
public final class FibHeresyConfig {

    public enum MatriarchPerfProfile {
        NATIVE,
        BALANCED,
        POTATO
    }

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue MATRIARCH_DYNAMIC_DAMAGE_CAP_ENABLED;
    public static final ForgeConfigSpec.DoubleValue MATRIARCH_DAMAGE_CAP_PERCENT;
    public static final ForgeConfigSpec.EnumValue<MatriarchPerfProfile> MATRIARCH_PERF_PROFILE;
    public static final ForgeConfigSpec.BooleanValue MATRIARCH_REMOTE_IK_THROTTLE_ENABLED;
    public static final ForgeConfigSpec.BooleanValue MATRIARCH_POTATO_MODE;
    public static final ForgeConfigSpec.BooleanValue MATRIARCH_VBO_CACHE_ENABLED;
    public static final ForgeConfigSpec.IntValue MATRIARCH_VBO_REBUILD_INTERVAL;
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

        MATRIARCH_PERF_PROFILE = builder
                .comment("Matriarch optimization preset: NATIVE (full vanilla visual fidelity, disables remote IK throttling and distance cooling-tendril LOD), BALANCED (default: full 20 Hz combat IK & close-up fidelity with remote IK throttling and distance LOD), or POTATO (ultra-low-end simplified proxy rendering).")
                .defineEnum("performanceProfile", MatriarchPerfProfile.BALANCED);

        MATRIARCH_REMOTE_IK_THROTTLE_ENABLED = builder
                .comment("Throttles idle Matriarch IK solver updates when no player is nearby (10 Hz at 64-96 blocks, 5 Hz beyond 96 blocks; always full 20 Hz within 64 blocks or during combat/spawning). Ignored when performanceProfile is NATIVE.")
                .define("enableRemoteIkThrottling", true);

        MATRIARCH_POTATO_MODE = builder
                .comment("Legacy toggle for Ultra-low-end / integrated-GPU 'Potato Mode' (also enabled when performanceProfile = POTATO): replaces Matriarch's 8,200+ decorative cubes with ~225 simplified flesh-textured proxy segments in a single draw call (97% polygon reduction) while keeping all body weakpoints, cooling tendrils, and offensive tentacles clearly visible.")
                .define("potatoMode", false);

        MATRIARCH_VBO_CACHE_ENABLED = builder
                .comment("Legacy CPU-to-VBO cache for vanilla-only low-end setups without entity batching mods. Default false because it bypasses GPU entity accelerators (AcceleratedRendering / ImmediatelyFast) and causes glBufferData stalls; automatically bypassed whenever AcceleratedRendering, ImmediatelyFast, or Oculus shaders are present.")
                .define("enableMatriarchVboCache", false);

        MATRIARCH_VBO_REBUILD_INTERVAL = builder
                .comment("How many game ticks between GPU VBO animation updates for Matriarch (1 = 20 Hz full native IK smoothness, 2 = 10 Hz for extra FPS on low-end CPUs).")
                .defineInRange("vboRebuildIntervalTicks", 1, 1, 4);

        MATRIARCH_COOLING_TENDRIL_STRIDE = builder
                .comment("Segment merge stride for Matriarch's 12 cooling tendrils (1 = full smooth vanilla 349 segments, 2 = 2x merged for ultra-low-end GPUs).")
                .defineInRange("coolingTendrilRenderStride", 1, 1, 4);

        MATRIARCH_DISABLE_SHADOW = builder
                .comment("Disables Matriarch's 12-block radius entity shadow to avoid ~1,250 block-shape lookups per frame.")
                .define("disableMatriarchShadow", true);

        builder.pop();

        SPEC = builder.build();
    }

    public static boolean isPotatoMode() {
        if (!SPEC.isLoaded()) {
            return false;
        }
        return MATRIARCH_POTATO_MODE.get()
                || MATRIARCH_PERF_PROFILE.get() == MatriarchPerfProfile.POTATO;
    }

    public static boolean isNativeProfile() {
        if (!SPEC.isLoaded()) {
            return false;
        }
        return !MATRIARCH_POTATO_MODE.get()
                && MATRIARCH_PERF_PROFILE.get() == MatriarchPerfProfile.NATIVE;
    }

    public static boolean isRemoteIkThrottleEnabled() {
        if (!SPEC.isLoaded()) {
            return true;
        }
        return MATRIARCH_REMOTE_IK_THROTTLE_ENABLED.get() && !isNativeProfile();
    }

    public static MatriarchPerfProfile getEffectivePerfProfile() {
        if (!SPEC.isLoaded()) {
            return MatriarchPerfProfile.BALANCED;
        }
        if (MATRIARCH_POTATO_MODE.get()) {
            return MatriarchPerfProfile.POTATO;
        }
        return MATRIARCH_PERF_PROFILE.get();
    }

    private FibHeresyConfig() {
    }
}
