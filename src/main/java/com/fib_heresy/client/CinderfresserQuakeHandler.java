package com.fib_heresy.client;

import com.fib_heresy.FibHeresy;
import com.fib_heresy.config.FibHeresyClientConfig;
import com.fib_heresy.entity.CinderfresserEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * Client-side proximity earthquake camera shake for {@link CinderfresserEntity}:
 * <ul>
 *   <li>Intensity rises sharply as the worm approaches (up to 48 blocks range).</li>
 *   <li>Full violent tremor while burrowing underground (amplified while charging/dashing).</li>
 *   <li>Smoothly attenuates to ~22% once the worm's head surfaces from underground so direct
 *       combat aiming remains comfortable.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FibHeresy.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CinderfresserQuakeHandler {

    private static final double MAX_QUAKE_RADIUS = 48.0D;
    private static final double MAX_QUAKE_RADIUS_SQ = MAX_QUAKE_RADIUS * MAX_QUAKE_RADIUS;
    private static final float SURFACED_ATTENUATION = 0.22F;
    private static final float MAX_COMBINED_INTENSITY = 1.45F;

    private static float targetIntensity = 0.0F;
    private static float smoothedIntensity = 0.0F;
    private static float shakePhase = 0.0F;

    private CinderfresserQuakeHandler() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.isPaused()) {
            targetIntensity = 0.0F;
            smoothedIntensity *= 0.75F;
            return;
        }

        float configMult = FibHeresyClientConfig.SPEC.isLoaded()
                ? FibHeresyClientConfig.CINDERFRESSER_QUAKE_INTENSITY.get().floatValue()
                : 1.0F;
        if (configMult <= 0.001F) {
            targetIntensity = 0.0F;
            smoothedIntensity = 0.0F;
            return;
        }

        AABB search = player.getBoundingBox().inflate(MAX_QUAKE_RADIUS);
        List<CinderfresserEntity> worms = mc.level.getEntitiesOfClass(CinderfresserEntity.class, search);
        float combined = 0.0F;

        for (int i = 0, size = worms.size(); i < size; i++) {
            CinderfresserEntity worm = worms.get(i);
            if (!worm.isAlive() || worm.isRemoved()) {
                continue;
            }
            double distSq = worm.distanceToSqr(player);
            if (distSq >= MAX_QUAKE_RADIUS_SQ) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float proximity = (float) (1.0D - dist / MAX_QUAKE_RADIUS);
            // Quadratic falloff: subtle rumble far away, violent quake up close
            float contribution = proximity * proximity;

            // Boost during charge-up or dash, and attenuate once head surfaces
            if (worm.isHeadSurfaced()) {
                contribution *= SURFACED_ATTENUATION;
            } else if (worm.isCharging() || worm.isDashing()) {
                contribution *= 1.35F;
            }

            combined += contribution;
        }

        targetIntensity = Math.min(MAX_COMBINED_INTENSITY, combined) * configMult;
        // Smooth rise & smooth decay so surfacing feels natural instead of snapping
        float lerpRate = targetIntensity > smoothedIntensity ? 0.28F : 0.16F;
        smoothedIntensity = Mth.lerp(lerpRate, smoothedIntensity, targetIntensity);
        if (smoothedIntensity < 0.002F) {
            smoothedIntensity = 0.0F;
        }
        shakePhase += 0.95F;
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (smoothedIntensity <= 0.002F) {
            return;
        }
        float t = shakePhase + (float) event.getPartialTick() * 0.95F;
        float amp = smoothedIntensity;

        // Multi-frequency seismic tremor (heavy low-frequency roll + sharp high-frequency rumble)
        float yawOffset = (Mth.sin(t * 2.7F) * 0.65F + Mth.sin(t * 6.3F) * 0.35F) * amp * 2.1F;
        float pitchOffset = (Mth.cos(t * 3.1F) * 0.60F + Mth.sin(t * 7.1F) * 0.40F) * amp * 1.85F;
        float rollOffset = (Mth.sin(t * 2.1F + 1.1F) * 0.70F + Mth.cos(t * 5.4F) * 0.30F) * amp * 2.6F;

        event.setYaw(event.getYaw() + yawOffset);
        event.setPitch(event.getPitch() + pitchOffset);
        event.setRoll(event.getRoll() + rollOffset);
    }
}
