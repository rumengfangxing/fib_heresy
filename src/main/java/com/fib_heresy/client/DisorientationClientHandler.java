package com.fib_heresy.client;

import com.Harbinger.Spore.Sentities.BaseEntities.Organoid;
import com.Harbinger.Spore.Sentities.BaseEntities.UtilityEntity;
import com.fib_heresy.FibHeresy;
import com.fib_heresy.registry.HeresyTags;
import com.fib_heresy.registry.ModEffects;
import com.fib_heresy.registry.ModSounds;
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
 *   <li>Never modifies {@code Minecraft.cameraEntity}: {@link com.fib_heresy.mixin.CameraMixin}
 *       reads {@link #getActiveCameraHost()} to detach ONLY the rendered camera, keeping 100% of
 *       player movement, melee attack raycasting, block placement/breaking, and item usage intact.</li>
 *   <li>Captures the live framebuffer into a reusable texture on each blackout pulse for a crisp
 *       100% solid freeze-frame followed by a snappy release into the next host perspective.</li>
 *   <li>Plays a punchy cortical-freeze pulse + tinnitus cue synchronized with every snap.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FibHeresy.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class DisorientationClientHandler {
    private static final double CANDIDATE_SEARCH_RADIUS = 24.0D;
    private static final double MAX_ATTACH_DISTANCE_SQR = 32.0D * 32.0D;
    private static final int MIN_CLEAR_VIEW_TICKS = 26; // ~1.3s crisp view before next freeze
    private static final int MAX_CLEAR_VIEW_TICKS = 42; // ~2.1s
    private static final int HARD_FREEZE_TICKS = 8;     // ~0.40s 100% solid frozen frame
    private static final int QUICK_RELEASE_TICKS = 4;   // ~0.20s snappy release

    private static int attachedEntityId = -1;
    private static int switchCooldownTicks = 0;
    private static boolean managingCamera = false;

    // Framebuffer freeze-frame state (render thread)
    private static int snapshotTexId = 0;
    private static int snapshotW = 0;
    private static int snapshotH = 0;
    private static boolean hasSnapshot = false;
    private static boolean pendingCapture = false;
    private static int pendingSwitchTargetId = Integer.MIN_VALUE;
    private static int freezeTicksRemaining = 0;
    private static int releaseTicksRemaining = 0;

    private DisorientationClientHandler() {}

    /**
     * Queried by {@link com.fib_heresy.mixin.CameraMixin} and {@link com.fib_heresy.mixin.GameRendererMixin}.
     * Returns the host entity whose eyes we are currently viewing through, or {@code null} when viewing normally.
     */
    @Nullable
    public static LivingEntity getActiveCameraHost() {
        if (!managingCamera || attachedEntityId < 0) {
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
            if (managingCamera || hasSnapshot || pendingCapture) {
                resetAll();
            }
            return;
        }

        if (!managingCamera) {
            managingCamera = true;
            switchCooldownTicks = 0;
        }

        if (freezeTicksRemaining > 0) {
            freezeTicksRemaining--;
        } else if (releaseTicksRemaining > 0) {
            releaseTicksRemaining--;
        }

        if (switchCooldownTicks > 0) {
            switchCooldownTicks--;
        }

        LivingEntity current = getActiveCameraHost();
        boolean currentValid = current != null;
        if (!currentValid) {
            attachedEntityId = -1;
        }

        boolean overlayClear = freezeTicksRemaining <= 0 && releaseTicksRemaining <= 0;
        if (!pendingCapture && overlayClear && (!currentValid || switchCooldownTicks <= 0)) {
            LivingEntity next = pickNextCandidate(player, currentValid ? current.getId() : -1);
            pendingCapture = true;
            pendingSwitchTargetId = next != null ? next.getId() : -1;
            switchCooldownTicks = HARD_FREEZE_TICKS + QUICK_RELEASE_TICKS
                    + MIN_CLEAR_VIEW_TICKS
                    + player.getRandom().nextInt(MAX_CLEAR_VIEW_TICKS - MIN_CLEAR_VIEW_TICKS + 1);
            mc.getSoundManager().play(SimpleSoundInstance.forUI(
                    ModSounds.DISORIENTATION_PULSE.get(),
                    0.92F + player.getRandom().nextFloat() * 0.16F,
                    1.0F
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
            captureCurrentFrame(mc);
            pendingCapture = false;
            freezeTicksRemaining = HARD_FREEZE_TICKS;
            releaseTicksRemaining = QUICK_RELEASE_TICKS;

            if (pendingSwitchTargetId >= 0) {
                Entity next = mc.level.getEntity(pendingSwitchTargetId);
                if (next instanceof LivingEntity living && living.isAlive() && !living.isRemoved() && isValidCameraHost(living)) {
                    attachedEntityId = living.getId();
                } else {
                    attachedEntityId = -1;
                }
            } else {
                attachedEntityId = -1;
            }
            pendingSwitchTargetId = Integer.MIN_VALUE;
        }

        int width = event.getWindow().getGuiScaledWidth();
        int height = event.getWindow().getGuiScaledHeight();
        GuiGraphics gui = event.getGuiGraphics();

        if (hasSnapshot && snapshotTexId != 0 && (freezeTicksRemaining > 0 || releaseTicksRemaining > 0)) {
            float alpha;
            if (freezeTicksRemaining > 0) {
                alpha = 1.0F;
            } else {
                float progress = (releaseTicksRemaining - event.getPartialTick()) / (float) QUICK_RELEASE_TICKS;
                alpha = Math.max(0.0F, Math.min(0.55F, progress * 0.55F));
            }
            if (alpha > 0.01F) {
                drawFrozenSnapshot(width, height, alpha);
            }
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        if (freezeTicksRemaining > 0) {
            gui.fill(0, 0, width, height, 0x22F4A4C8);
        } else {
            gui.fill(0, 0, width, height, 0x0EE8A4C4);
        }

        int edgeY = Math.max(20, height / 5);
        int edgeColor = (freezeTicksRemaining > 0 ? 0x6C : 0x36) << 24 | 0x4E1C36;
        gui.fillGradient(0, 0, width, edgeY, edgeColor, 0x004E1C36);
        gui.fillGradient(0, height - edgeY, width, height, 0x004E1C36, edgeColor);

        RenderSystem.disableBlend();
    }

    private static void captureCurrentFrame(Minecraft mc) {
        try {
            int fbW = mc.getMainRenderTarget().width;
            int fbH = mc.getMainRenderTarget().height;
            if (fbW <= 0 || fbH <= 0) {
                return;
            }
            if (snapshotTexId == 0) {
                snapshotTexId = GL11.glGenTextures();
            }
            RenderSystem.bindTexture(snapshotTexId);
            if (snapshotW != fbW || snapshotH != fbH) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, fbW, fbH, 0,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
                snapshotW = fbW;
                snapshotH = fbH;
            }
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, fbW, fbH);
            hasSnapshot = true;
        } catch (Throwable ignored) {
            hasSnapshot = false;
        }
    }

    private static void drawFrozenSnapshot(int width, int height, float alpha) {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, snapshotTexId);

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        buffer.vertex(0.0D, height, -90.0D).uv(0.0F, 0.0F).color(1.0F, 0.90F, 0.94F, alpha).endVertex();
        buffer.vertex(width, height, -90.0D).uv(1.0F, 0.0F).color(1.0F, 0.90F, 0.94F, alpha).endVertex();
        buffer.vertex(width, 0.0D, -90.0D).uv(1.0F, 1.0F).color(1.0F, 0.90F, 0.94F, alpha).endVertex();
        buffer.vertex(0.0D, 0.0D, -90.0D).uv(0.0F, 1.0F).color(1.0F, 0.90F, 0.94F, alpha).endVertex();
        tesselator.end();

        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        resetAll();
        releaseTexture();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            resetAll();
            releaseTexture();
        }
    }

    private static boolean isValidCameraHost(LivingEntity entity) {
        if (entity instanceof UtilityEntity || entity instanceof Organoid) {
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
            return found.get(0).getId() == avoidEntityId ? null : found.get(0);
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
        attachedEntityId = -1;
        switchCooldownTicks = 0;
        managingCamera = false;
        pendingCapture = false;
        pendingSwitchTargetId = Integer.MIN_VALUE;
        freezeTicksRemaining = 0;
        releaseTicksRemaining = 0;
        hasSnapshot = false;
    }

    private static void releaseTexture() {
        if (snapshotTexId != 0) {
            int tex = snapshotTexId;
            snapshotTexId = 0;
            snapshotW = 0;
            snapshotH = 0;
            RenderSystem.recordRenderCall(() -> GL11.glDeleteTextures(tex));
        }
    }
}
