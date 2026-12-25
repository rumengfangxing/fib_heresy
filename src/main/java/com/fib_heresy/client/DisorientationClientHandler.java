package com.fib_heresy.client;

import com.Harbinger.Spore.Sentities.BaseEntities.Infected;
import com.Harbinger.Spore.Sentities.BaseEntities.Organoid;
import com.Harbinger.Spore.Sentities.BaseEntities.UtilityEntity;
import com.fib_heresy.FibHeresy;
import com.fib_heresy.registry.HeresyTags;
import com.fib_heresy.registry.ModEffects;
import com.fib_heresy.registry.ModSounds;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Client-side handler for {@code [迷乱]} (Disorientation).
 * <ul>
 *   <li><b>Low-FPS Jelly Interpolation (~10 Hz)</b>: Samples keyframes into a 3-slot GPU ring buffer
 *       every 2 ticks and renders a 16×10 dynamically warped UV mesh between keyframes — simulating
 *       hallucinogenic AI frame-interpolation / optical-flow jelly artifacts without dropping real FPS.</li>
 *   <li><b>Dirty-Frame Injection ("掺水")</b>: Periodically injects 1–2 frames from a nearby infected
 *       mob's perspective (via {@link com.fib_heresy.mixin.CameraMixin}, keeping {@code cameraEntity}
 *       on the player for 100% control preservation) and melts them back into the player's view,
 *       synced with the heavy V2A cranial alarm pulse.</li>
 *   <li><b>Overexposure Lift + Subtle Afterimage</b>: Applies an additive dilated-pupil brightness
 *       glow and restrained 2-frame motion persistence without heavy motion-sickness blur.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FibHeresy.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class DisorientationClientHandler {
    private static final double CANDIDATE_SEARCH_RADIUS = 24.0D;
    private static final double MAX_ATTACH_DISTANCE_SQR = 32.0D * 32.0D;

    // 3-slot ring buffer for ~10 Hz keyframe sampling + subtle 2-frame afterimage trail
    private static final int RING_SLOTS = 3;
    private static final int SAMPLE_INTERVAL_TICKS = 2; // 10 Hz keyframe sampling
    private static final int GRID_COLS = 16;
    private static final int GRID_ROWS = 10;

    // Dirty-frame ("掺水") pulse cadence
    private static final int MIN_PULSE_GAP_TICKS = 32;
    private static final int MAX_PULSE_GAP_TICKS = 50;
    private static final int DIRTY_HOST_HOLD_TICKS = 12;  // mob-eye splice (~0.60s, ~6 keyframes)
    private static final int SPIKE_DECAY_TICKS = 16;      // ~0.80s jelly melt + bright bloom tail

    private static boolean effectActive = false;
    private static int attachedEntityId = -1;
    private static int hostHoldTicks = 0;
    private static int nextPulseCooldown = 0;
    private static int spikeTicksRemaining = 0;
    private static int sampleTickCounter = 0;
    private static boolean pendingCapture = false;
    private static int lastHostId = -1;

    // Smoothed camera angular velocity for optical-flow jelly smear
    private static float lastPlayerYaw = 0.0F;
    private static float lastPlayerPitch = 0.0F;
    private static boolean hasLastRot = false;
    private static float smoothYawVel = 0.0F;
    private static float smoothPitchVel = 0.0F;

    // GPU ring buffer state (render thread)
    private static final int[] texIds = new int[RING_SLOTS];
    private static final boolean[] slotValid = new boolean[RING_SLOTS];
    private static int ringHead = -1;
    private static int texW = 0;
    private static int texH = 0;
    private static int ticksSinceCapture = 0;

    private DisorientationClientHandler() {}

    @Nullable
    public static LivingEntity getActiveCameraHost() {
        if (!effectActive || attachedEntityId < 0 || hostHoldTicks <= 0) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !player.isAlive() || !player.hasEffect(ModEffects.DISORIENTATION.get())) {
            return null;
        }
        Entity entity = mc.level.getEntity(attachedEntityId);
        if (entity instanceof LivingEntity living
                && living != player
                && living.isAlive()
                && !living.isRemoved()
                && living.distanceToSqr(player) <= MAX_ATTACH_DISTANCE_SQR
                && isValidCameraHost(living)) {
            return living;
        }
        return null;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            resetAll();
            return;
        }

        boolean active = player.isAlive() && player.hasEffect(ModEffects.DISORIENTATION.get());
        if (!active) {
            if (effectActive || ringHead >= 0 || pendingCapture) {
                resetAll();
            }
            return;
        }

        if (!effectActive) {
            effectActive = true;
            sampleTickCounter = 0;
            nextPulseCooldown = 4; // First dirty-frame pulse hits almost immediately
            ticksSinceCapture = 0;
            hasLastRot = false;
            pendingCapture = true;
        }

        // Track smoothed look velocity to drive directional optical-flow jelly stretch
        float curYaw = player.getYRot();
        float curPitch = player.getXRot();
        if (hasLastRot) {
            float dy = Mth.wrapDegrees(curYaw - lastPlayerYaw);
            float dp = curPitch - lastPlayerPitch;
            smoothYawVel = Mth.lerp(0.35F, smoothYawVel, Mth.clamp(dy, -25.0F, 25.0F));
            smoothPitchVel = Mth.lerp(0.35F, smoothPitchVel, Mth.clamp(dp, -20.0F, 20.0F));
        }
        lastPlayerYaw = curYaw;
        lastPlayerPitch = curPitch;
        hasLastRot = true;

        if (spikeTicksRemaining > 0) {
            spikeTicksRemaining--;
        }

        if (hostHoldTicks > 0) {
            hostHoldTicks--;
            if (hostHoldTicks == 0) {
                // Force a fresh capture right on the last dirty frame before releasing back to player
                pendingCapture = true;
                attachedEntityId = -1;
            }
        } else {
            attachedEntityId = -1;
        }

        // Low-frequency ~10 Hz keyframe sampling
        sampleTickCounter++;
        ticksSinceCapture++;
        if (sampleTickCounter >= SAMPLE_INTERVAL_TICKS) {
            sampleTickCounter = 0;
            pendingCapture = true;
        }

        // Periodic "掺水" dirty-frame injection + heavy cranial alarm
        if (nextPulseCooldown > 0) {
            nextPulseCooldown--;
        } else {
            LivingEntity host = pickNextCandidate(player, lastHostId);
            if (host != null) {
                attachedEntityId = host.getId();
                lastHostId = host.getId();
                hostHoldTicks = DIRTY_HOST_HOLD_TICKS;
            } else {
                attachedEntityId = -1;
                hostHoldTicks = 0;
            }
            spikeTicksRemaining = SPIKE_DECAY_TICKS;
            pendingCapture = true;
            nextPulseCooldown = MIN_PULSE_GAP_TICKS
                    + player.getRandom().nextInt(MAX_PULSE_GAP_TICKS - MIN_PULSE_GAP_TICKS + 1);

            mc.getSoundManager().play(SimpleSoundInstance.forUI(
                    ModSounds.DISORIENTATION_PULSE.get(),
                    0.94F + player.getRandom().nextFloat() * 0.12F,
                    0.95F
            ));
        }
    }

    @SubscribeEvent
    public static void onRenderOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() != VanillaGuiOverlay.VIGNETTE.type()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !player.hasEffect(ModEffects.DISORIENTATION.get())) {
            return;
        }

        if (pendingCapture) {
            captureIntoRing(mc);
            pendingCapture = false;
            ticksSinceCapture = 0;
        }

        int width = event.getWindow().getGuiScaledWidth();
        int height = event.getWindow().getGuiScaledHeight();
        float partialTick = event.getPartialTick();
        float timeSec = (player.tickCount + partialTick) * 0.05F;

        float spikeStrength = spikeTicksRemaining > 0
                ? Mth.clamp((spikeTicksRemaining - partialTick) / (float) SPIKE_DECAY_TICKS, 0.0F, 1.0F)
                : 0.0F;
        // 0.0 right after keyframe capture -> 1.0 right before next capture
        float interpPhase = Mth.clamp((ticksSinceCapture + partialTick) / (float) SAMPLE_INTERVAL_TICKS, 0.0F, 1.0F);

        if (ringHead >= 0 && slotValid[ringHead]) {
            int newest = ringHead;
            int prev1 = (ringHead + RING_SLOTS - 1) % RING_SLOTS;
            int prev2 = (ringHead + RING_SLOTS - 2) % RING_SLOTS;

            // 1. Subtle 2-frame afterimage trail (kept very light so it feels hallucinogenic, not motion-sick)
            if (slotValid[prev2]) {
                float trail2Alpha = 0.07F + spikeStrength * 0.06F;
                drawJellyMesh(texIds[prev2], width, height, timeSec - 0.16F,
                        0.012F + spikeStrength * 0.012F,
                        smoothYawVel * 0.0014F, smoothPitchVel * 0.0014F,
                        1.0F, 0.90F, 0.96F, trail2Alpha, false);
            }
            if (slotValid[prev1]) {
                float trail1Alpha = 0.16F + spikeStrength * 0.12F;
                drawJellyMesh(texIds[prev1], width, height, timeSec - 0.08F,
                        0.010F + spikeStrength * 0.014F,
                        smoothYawVel * 0.0010F, smoothPitchVel * 0.0010F,
                        1.0F, 0.93F, 0.97F, trail1Alpha, false);
            }

            // 2. Primary ~10 Hz jelly-warped interpolated frame (strongest right after capture, melts into next frame)
            float jellyAmp = (0.0065F + interpPhase * 0.0085F) + spikeStrength * 0.018F;
            float primaryAlpha = Mth.lerp(interpPhase, 0.78F, 0.36F) + spikeStrength * 0.16F;
            primaryAlpha = Mth.clamp(primaryAlpha, 0.0F, 0.92F);
            drawJellyMesh(texIds[newest], width, height, timeSec,
                    jellyAmp,
                    smoothYawVel * 0.0007F * (0.4F + interpPhase),
                    smoothPitchVel * 0.0007F * (0.4F + interpPhase),
                    1.0F, 0.96F, 0.99F, primaryAlpha, false);

            // 3. Additive Overexposure Lift (致幻过曝提亮 — dilated-pupil brightness bloom)
            float bloomAlpha = 0.18F + 0.06F * Mth.sin(timeSec * 3.8F) + spikeStrength * 0.22F;
            drawJellyMesh(texIds[newest], width, height, timeSec + 0.25F,
                    jellyAmp * 1.25F,
                    -smoothYawVel * 0.0005F, -smoothPitchVel * 0.0005F,
                    1.0F, 0.93F, 0.97F, Mth.clamp(bloomAlpha, 0.10F, 0.42F), true);
        }

        // 4. Soft bright-rose overexposure veil (additive lift so dark environments still brighten cleanly)
        GuiGraphics gui = event.getGuiGraphics();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        int veilAlpha = (int) ((0x14 + spikeStrength * 0x20));
        gui.fill(0, 0, width, height, (Mth.clamp(veilAlpha, 0, 0x40) << 24) | 0xFFEAF4);

        // Subtle luminous top/bottom halo
        RenderSystem.defaultBlendFunc();
        int edgeY = Math.max(18, height / 6);
        int edgeColor = ((int) (0x24 + spikeStrength * 0x2A) << 24) | 0xF5B8D8;
        gui.fillGradient(0, 0, width, edgeY, edgeColor, 0x00F5B8D8);
        gui.fillGradient(0, height - edgeY, width, height, 0x00F5B8D8, edgeColor);
        RenderSystem.disableBlend();
    }

    private static void captureIntoRing(Minecraft mc) {
        try {
            int fbW = mc.getMainRenderTarget().width;
            int fbH = mc.getMainRenderTarget().height;
            if (fbW <= 0 || fbH <= 0) {
                return;
            }
            boolean resized = (texW != fbW || texH != fbH);
            if (resized) {
                texW = fbW;
                texH = fbH;
                for (int i = 0; i < RING_SLOTS; i++) {
                    slotValid[i] = false;
                }
            }

            int nextSlot = (ringHead + 1) % RING_SLOTS;
            if (texIds[nextSlot] == 0) {
                texIds[nextSlot] = GL11.glGenTextures();
            }
            RenderSystem.bindTexture(texIds[nextSlot]);
            if (resized || !slotValid[nextSlot]) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, fbW, fbH, 0,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            }
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, fbW, fbH);
            slotValid[nextSlot] = true;
            ringHead = nextSlot;
        } catch (Throwable ignored) {
            // Keep running safely if a shader pack intercepts the render target
        }
    }

    /**
     * Renders a captured framebuffer texture through a 16×10 dynamically warped UV mesh
     * to recreate optical-flow / AI frame-interpolation jelly distortion.
     */
    private static void drawJellyMesh(
            int texId, int width, int height,
            float time, float amp, float flowU, float flowV,
            float r, float g, float b, float alpha, boolean additive
    ) {
        if (texId == 0 || alpha <= 0.005F) {
            return;
        }
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        if (additive) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        } else {
            RenderSystem.defaultBlendFunc();
        }
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, texId);

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);

        // Precompute warped UVs for the (GRID_COLS+1) x (GRID_ROWS+1) lattice
        float[][] uGrid = new float[GRID_ROWS + 1][GRID_COLS + 1];
        float[][] vGrid = new float[GRID_ROWS + 1][GRID_COLS + 1];
        for (int row = 0; row <= GRID_ROWS; row++) {
            float ny = row / (float) GRID_ROWS; // 0 = top, 1 = bottom
            float edgeY = Mth.sin(ny * Mth.PI); // 0 at top/bottom edges, 1 at center
            for (int col = 0; col <= GRID_COLS; col++) {
                float nx = col / (float) GRID_COLS; // 0 = left, 1 = right
                float edgeMask = Mth.sin(nx * Mth.PI) * edgeY;

                // Multi-frequency optical-flow jelly wave + directional camera smear
                float waveU = Mth.sin(ny * 7.2F + time * 4.4F) * 0.65F
                        + Mth.cos(nx * 5.6F - ny * 4.1F + time * 3.1F) * 0.35F;
                float waveV = Mth.cos(nx * 6.8F + time * 3.9F) * 0.65F
                        + Mth.sin(ny * 5.2F + nx * 3.7F - time * 2.8F) * 0.35F;

                float u = nx + (waveU * amp + flowU) * edgeMask;
                // OpenGL framebuffer texture V=1 is top of screen, V=0 is bottom
                float v = (1.0F - ny) + (waveV * amp + flowV) * edgeMask;

                uGrid[row][col] = Mth.clamp(u, 0.0F, 1.0F);
                vGrid[row][col] = Mth.clamp(v, 0.0F, 1.0F);
            }
        }

        double cellW = (double) width / GRID_COLS;
        double cellH = (double) height / GRID_ROWS;
        for (int row = 0; row < GRID_ROWS; row++) {
            double y0 = row * cellH;
            double y1 = (row + 1) * cellH;
            for (int col = 0; col < GRID_COLS; col++) {
                double x0 = col * cellW;
                double x1 = (col + 1) * cellW;
                buffer.vertex(x0, y1, -90.0D).uv(uGrid[row + 1][col], vGrid[row + 1][col]).color(r, g, b, alpha).endVertex();
                buffer.vertex(x1, y1, -90.0D).uv(uGrid[row + 1][col + 1], vGrid[row + 1][col + 1]).color(r, g, b, alpha).endVertex();
                buffer.vertex(x1, y0, -90.0D).uv(uGrid[row][col + 1], vGrid[row][col + 1]).color(r, g, b, alpha).endVertex();
                buffer.vertex(x0, y0, -90.0D).uv(uGrid[row][col], vGrid[row][col]).color(r, g, b, alpha).endVertex();
            }
        }
        tesselator.end();

        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        resetAll();
        releaseTextures();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            resetAll();
            releaseTextures();
        }
    }

    private static boolean isValidCameraHost(LivingEntity entity) {
        if ((entity instanceof UtilityEntity && !(entity instanceof Infected)) || entity instanceof Organoid) {
            return false;
        }
        if (entity.getEyeHeight() < 0.7F || entity.getBbWidth() > 2.2F || entity.getBbHeight() > 4.2F) {
            return false;
        }
        if (entity.isInWall()) {
            return false;
        }
        boolean isInfected = HeresyTags.isInfectedFaction(entity);
        boolean isDisoriented = entity.hasEffect(ModEffects.DISORIENTATION.get());
        return (isInfected || isDisoriented) && (entity instanceof Mob || entity instanceof Player);
    }

    private static LivingEntity pickNextCandidate(LocalPlayer player, int avoidEntityId) {
        AABB box = player.getBoundingBox().inflate(CANDIDATE_SEARCH_RADIUS);
        List<LivingEntity> found = player.level().getEntitiesOfClass(
                LivingEntity.class,
                box,
                e -> e != player && e.isAlive() && !e.isRemoved() && !e.isSpectator() && isValidCameraHost(e)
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

    private static void resetAll() {
        effectActive = false;
        attachedEntityId = -1;
        hostHoldTicks = 0;
        nextPulseCooldown = 0;
        spikeTicksRemaining = 0;
        sampleTickCounter = 0;
        pendingCapture = false;
        lastHostId = -1;
        hasLastRot = false;
        smoothYawVel = 0.0F;
        smoothPitchVel = 0.0F;
        ringHead = -1;
        ticksSinceCapture = 0;
        for (int i = 0; i < RING_SLOTS; i++) {
            slotValid[i] = false;
        }
    }

    private static void releaseTextures() {
        int[] toDelete = new int[RING_SLOTS];
        boolean any = false;
        for (int i = 0; i < RING_SLOTS; i++) {
            if (texIds[i] != 0) {
                toDelete[i] = texIds[i];
                texIds[i] = 0;
                any = true;
            }
            slotValid[i] = false;
        }
        texW = 0;
        texH = 0;
        ringHead = -1;
        if (any) {
            RenderSystem.recordRenderCall(() -> {
                for (int id : toDelete) {
                    if (id != 0) {
                        GL11.glDeleteTextures(id);
                    }
                }
            });
        }
    }
}
