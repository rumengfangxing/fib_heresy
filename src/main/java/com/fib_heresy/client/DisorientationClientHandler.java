package com.fib_heresy.client;

import com.fib_heresy.FibHeresy;
import com.fib_heresy.registry.HeresyTags;
import com.fib_heresy.registry.ModEffects;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-side handler for {@code [迷乱]} (Disorientation).
 * <ul>
 *   <li>Detaches camera and continuously hops across nearby infected or disoriented entities
 *       without intercepting any player movement or key inputs.</li>
 *   <li>Applies Embeddium-safe pale-pink/lavender screen haze, vignette, roll sway, and FOV warp.</li>
 *   <li>Always restores camera entity cleanly on expiry, death, disconnect, or level unload.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FibHeresy.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class DisorientationClientHandler {
    private static final double CANDIDATE_SEARCH_RADIUS = 28.0D;
    private static final double MAX_ATTACH_DISTANCE_SQR = 36.0D * 36.0D;
    private static final int MIN_SWITCH_TICKS = 30;
    private static final int MAX_SWITCH_TICKS = 46;

    private static int attachedEntityId = -1;
    private static int switchCooldownTicks = 0;
    private static boolean managingCamera = false;

    private DisorientationClientHandler() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            resetCameraState(mc, null);
            return;
        }

        boolean active = player.isAlive() && player.hasEffect(ModEffects.DISORIENTATION.get());
        if (!active) {
            if (managingCamera) {
                resetCameraState(mc, player);
            }
            return;
        }

        managingCamera = true;
        if (switchCooldownTicks > 0) {
            switchCooldownTicks--;
        }

        Entity current = attachedEntityId >= 0 ? mc.level.getEntity(attachedEntityId) : null;
        boolean currentValid = current instanceof LivingEntity living
                && living != player
                && living.isAlive()
                && !living.isRemoved()
                && living.distanceToSqr(player) <= MAX_ATTACH_DISTANCE_SQR
                && isPerspectiveCandidate(living);

        if (!currentValid || switchCooldownTicks <= 0) {
            LivingEntity next = pickNextCandidate(player, currentValid ? current.getId() : -1);
            if (next != null) {
                attachedEntityId = next.getId();
                if (mc.getCameraEntity() != next) {
                    mc.setCameraEntity(next);
                }
                switchCooldownTicks = MIN_SWITCH_TICKS
                        + player.getRandom().nextInt(MAX_SWITCH_TICKS - MIN_SWITCH_TICKS + 1);
            } else {
                // Fallback when no valid nearby host exists: keep player camera with distortion active
                attachedEntityId = -1;
                if (mc.getCameraEntity() != player) {
                    mc.setCameraEntity(player);
                }
                switchCooldownTicks = 12;
            }
        } else if (mc.getCameraEntity() != current) {
            mc.setCameraEntity(current);
        }
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.hasEffect(ModEffects.DISORIENTATION.get())) {
            return;
        }

        float time = (player.tickCount + (float) event.getPartialTick());
        float rollWave = Mth.sin(time * 0.13F) * 6.5F + Mth.cos(time * 0.29F) * 2.2F;
        float pitchWave = Mth.sin(time * 0.17F) * 2.0F;
        float yawWave = Mth.cos(time * 0.11F) * 2.4F;

        event.setRoll(event.getRoll() + rollWave);
        event.setPitch(Mth.clamp(event.getPitch() + pitchWave, -89.0F, 89.0F));
        event.setYaw(event.getYaw() + yawWave);
    }

    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.hasEffect(ModEffects.DISORIENTATION.get())) {
            return;
        }

        float time = (player.tickCount + (float) event.getPartialTick());
        double warp = Math.sin(time * 0.16D) * 7.5D + Math.cos(time * 0.07D) * 3.0D;
        event.setFOV(Mth.clamp(event.getFOV() + warp, 35.0D, 130.0D));
    }

    @SubscribeEvent
    public static void onRenderOverlay(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.VIGNETTE.type()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.hasEffect(ModEffects.DISORIENTATION.get())) {
            return;
        }

        int width = event.getWindow().getGuiScaledWidth();
        int height = event.getWindow().getGuiScaledHeight();
        float time = player.tickCount + event.getPartialTick();
        float pulse = 0.5F + 0.5F * Mth.sin(time * 0.15F);

        GuiGraphics gui = event.getGuiGraphics();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // Pale eerie rose-pink translucent veil
        int veilAlpha = (int) ((0.16F + 0.09F * pulse) * 255.0F);
        int veilColor = (veilAlpha << 24) | 0xF2A6C8;
        gui.fill(0, 0, width, height, veilColor);

        // Soft eerie lavender-plum edge bands (top/bottom/left/right vignette feel)
        int edgeAlpha = (int) ((0.28F + 0.12F * (1.0F - pulse)) * 255.0F);
        int edgeColor = (edgeAlpha << 24) | 0x9E5882;
        int edgeY = Math.max(16, height / 6);
        int edgeX = Math.max(18, width / 8);
        gui.fillGradient(0, 0, width, edgeY, edgeColor, 0x009E5882);
        gui.fillGradient(0, height - edgeY, width, height, 0x009E5882, edgeColor);
        gui.fill(0, 0, edgeX / 2, height, ((edgeAlpha / 2) << 24) | 0x8F4D76);
        gui.fill(width - edgeX / 2, 0, width, height, ((edgeAlpha / 2) << 24) | 0x8F4D76);

        // Subtle drifting pale-pink hallucination scan bar
        int bandY = (int) (((time * 3.2F) % (height + 40)) - 20);
        gui.fill(0, bandY, width, bandY + 14, 0x1AFAD4E6);

        RenderSystem.disableBlend();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        resetCameraState(Minecraft.getInstance(), null);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            resetCameraState(Minecraft.getInstance(), null);
        }
    }

    private static boolean isPerspectiveCandidate(LivingEntity entity) {
        return HeresyTags.isInfectedFaction(entity)
                || entity.hasEffect(ModEffects.DISORIENTATION.get());
    }

    private static LivingEntity pickNextCandidate(LocalPlayer player, int avoidEntityId) {
        AABB box = player.getBoundingBox().inflate(CANDIDATE_SEARCH_RADIUS);
        List<LivingEntity> found = player.level().getEntitiesOfClass(
                LivingEntity.class,
                box,
                e -> e != player && e.isAlive() && !e.isRemoved() && !e.isSpectator() && isPerspectiveCandidate(e)
        );
        if (found.isEmpty()) {
            return null;
        }
        if (found.size() == 1) {
            return found.get(0);
        }

        List<LivingEntity> preferred = new ArrayList<>(found.size());
        for (LivingEntity e : found) {
            if (e.getId() != avoidEntityId) {
                preferred.add(e);
            }
        }
        List<LivingEntity> pool = preferred.isEmpty() ? found : preferred;
        return pool.get(player.getRandom().nextInt(pool.size()));
    }

    private static void resetCameraState(Minecraft mc, LocalPlayer player) {
        attachedEntityId = -1;
        switchCooldownTicks = 0;
        managingCamera = false;
        if (player != null && mc.getCameraEntity() != player) {
            mc.setCameraEntity(player);
        }
    }
}
