package com.fib_heresy.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Client-only visual, audio, and accessibility settings for FIB: Heresy
 * ({@code config/fib_heresy-client.toml}).
 */
public final class FibHeresyClientConfig {

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.DoubleValue DISORIENTATION_VISUAL_INTENSITY;
    public static final ForgeConfigSpec.BooleanValue DISORIENTATION_HOST_SPLICE;
    public static final ForgeConfigSpec.BooleanValue DISORIENTATION_REDUCE_FLASHING;
    public static final ForgeConfigSpec.DoubleValue DISORIENTATION_REPROJECTION;
    public static final ForgeConfigSpec.DoubleValue DISORIENTATION_SOUND_VOLUME;
    public static final ForgeConfigSpec.DoubleValue CINDERFRESSER_QUAKE_INTENSITY;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.push("disorientation");

        DISORIENTATION_VISUAL_INTENSITY = builder
                .comment("Overall visual strength multiplier for [迷乱] (Disorientation) distortion & haze (0.0 = off, 1.0 = default).")
                .defineInRange("visualIntensity", 1.0D, 0.0D, 1.0D);

        DISORIENTATION_HOST_SPLICE = builder
                .comment("If true, [迷乱] periodically splices your camera into the eyes of nearby infected or disoriented entities.")
                .define("enableHostCameraSplice", true);

        DISORIENTATION_REDUCE_FLASHING = builder
                .comment("Photosensitivity accessibility: suppresses bright overexposure bloom spikes during [迷乱] pulses.")
                .define("reduceFlashing", false);

        DISORIENTATION_REPROJECTION = builder
                .comment("Rotational reprojection ratio for frozen jelly frames (0.0 = screen-locked, 0.70 = world-stabilized with gentle trail to reduce motion sickness).")
                .defineInRange("reprojectionStrength", 0.70D, 0.0D, 1.0D);

        DISORIENTATION_SOUND_VOLUME = builder
                .comment("Relative volume multiplier for [迷乱] view-splice neural freeze audio (played on the Players sound channel).")
                .defineInRange("soundVolume", 0.85D, 0.0D, 1.0D);

        builder.pop();

        builder.push("cinderfresser");

        CINDERFRESSER_QUAKE_INTENSITY = builder
                .comment("Camera earthquake shake multiplier when a Cinderfresser (烬噬魔) approaches underground (0.0 = off, 1.0 = default, 2.0 = intense).")
                .defineInRange("quakeIntensity", 1.0D, 0.0D, 2.0D);

        builder.pop();

        SPEC = builder.build();
    }

    private FibHeresyClientConfig() {}
}
