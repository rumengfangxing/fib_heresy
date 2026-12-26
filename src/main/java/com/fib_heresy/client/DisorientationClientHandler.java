package com.fib_heresy.client;

import com.Harbinger.Spore.Sentities.BaseEntities.Infected;
import com.Harbinger.Spore.Sentities.BaseEntities.Organoid;
import com.Harbinger.Spore.Sentities.BaseEntities.UtilityEntity;
import com.fib_heresy.FibHeresy;
import com.fib_heresy.config.FibHeresyClientConfig;
import com.fib_heresy.registry.HeresyTags;
import com.fib_heresy.registry.ModEffects;
import com.fib_heresy.registry.ModSounds;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Client-side handler for {@code [迷乱]} (Disorientation).
 * <ul>
 *   <li><b>Smooth Intensity Envelope</b>: 18-tick onset, 35-tick tail fade, and a 14-tick grace
 *       fade-out when cured early (milk / command), scaled by amplifier & client config.</li>
 *   <li><b>World-Stabilized ~10 Hz Jelly Interpolation</b>: Samples keyframes into a 3-slot GPU
 *       ring buffer with rotational reprojection to dramatically cut turn motion sickness, drawn
 *       on a dedicated overlay immune to Vignette-disabling mods.</li>
 *   <li><b>Fungal-Eye Host-POV Identity</b>: Splices camera onto watcher-biased nearby infected
 *       or synced-disoriented entities with wide FOV (+18°), predatory roll (±3.5°), necrotic
 *       olive-green grading, and dark tunnel framing so the player instantly reads "I'm looking
 *       through THAT creature's eyes".</li>
 *   <li><b>Screen-Blended Overexposure</b>: Uses true Screen blend ({@code 1-dst, 1}) so dark
 *       caves lift cleanly while daylight/snow never white-clips, with a photosensitivity option.</li>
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

    // Envelope timing
    private static final int ONSET_TICKS = 18;
    private static final int TAIL_TICKS = 35;
    private static final int FADE_OUT_TICKS = 14;
    private static final int TOLERANCE_START_TICKS = 600; // 30s continuous -> ease intensity slightly

    // Dirty-frame ("掺水") irregular pulse cadence
    private static final int MIN_PULSE_GAP_TICKS = 32;
    private static final int MAX_PULSE_GAP_TICKS = 50;
    private static final int DIRTY_HOST_HOLD_TICKS = 12; // ~0.60s mob-eye splice
    private static final int ECHO_HOST_HOLD_TICKS = 6;   // brief double-glitch echo
    private static final int SPIKE_DECAY_TICKS = 16;     // ~0.80s jelly melt + bloom tail

    // Server-synced set of non-local living entities currently affected by Disorientation
    private static final IntOpenHashSet DISORIENTED_ENTITY_IDS = new IntOpenHashSet();

    // Reusable UV lattice buffers (zero per-frame heap allocation)
    private static final float[][] U_GRID = new float[GRID_ROWS + 1][GRID_COLS + 1];
    private static final float[][] V_GRID = new float[GRID_ROWS + 1][GRID_COLS + 1];

    private static boolean effectActive = false;
    private static int activeTicks = 0;
    private static int fadeOutTicks = 0;
    private static float fadeOutStartIntensity = 0.0F;
    private static int cachedDuration = 0;
    private static int cachedAmplifier = 0;
    private static boolean cachedInfinite = false;

    private static int attachedEntityId = -1;
    private static int hostHoldTicks = 0;
    private static float hostRollSign = 1.0F;
    private static int nextPulseCooldown = 0;
    private static boolean nextPulseIsEcho = false;
    private static int spikeTicksRemaining = 0;
    private static int sampleTickCounter = 0;
    private static boolean pendingCapture = false;
    private static int lastHostId = -1;

    // Smoothed camera angular velocity + last FOV for optical-flow & rotational reprojection
    private static float lastPlayerYaw = 0.0F;
    private static float lastPlayerPitch = 0.0F;
    private static boolean hasLastRot = false;
    private static float smoothYawVel = 0.0F;
    private static float smoothPitchVel = 0.0F;
    private static float lastVerticalFovDeg = 70.0F;

    // GPU ring buffer state (render thread)
    private static final int[] texIds = new int[RING_SLOTS];
    private static final boolean[] slotValid = new boolean[RING_SLOTS];
    private static final float[] captureYaw = new float[RING_SLOTS];
    private static final float[] capturePitch = new float[RING_SLOTS];
    private static final boolean[] captureWasHost = new boolean[RING_SLOTS];
    private static int ringHead = -1;
    private static int texW = 0;
    private static int texH = 0;
    private static int ticksSinceCapture = 0;

    private DisorientationClientHandler() {}

    public static void setEntityDisoriented(int entityId, boolean disoriented) {
        if (disoriented) {
            DISORIENTED_ENTITY_IDS.add(entityId);
        } else {
            DISORIENTED_ENTITY_IDS.remove(entityId);
        }
    }

    @Nullable
    public static LivingEntity getActiveCameraHost() {
        if (!effectActive || attachedEntityId < 0 || hostHoldTicks <= 0) {
            return null;
        }
        if (!FibHeresyClientConfig.DISORIENTATION_HOST_SPLICE.get()) {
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
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (getActiveCameraHost() != null) {
            double widened = Math.min(130.0D, event.getFOV() + 18.0D);
            event.setFOV(widened);
        }
        lastVerticalFovDeg = (float) Mth.clamp(event.getFOV(), 30.0D, 130.0D);
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (getActiveCameraHost() != null) {
            event.setRoll(event.getRoll() + hostRollSign * 3.5F);
        }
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

        MobEffectInstance inst = player.isAlive() ? player.getEffect(ModEffects.DISORIENTATION.get()) : null;
        if (inst == null) {
            if (!player.isAlive()) {
                if (effectActive || fadeOutTicks > 0 || ringHead >= 0) {
                    resetAll();
                }
                return;
            }
            if (effectActive) {
                // Smoothly fade out visuals when cured early (milk / command) or right on expiry
                fadeOutStartIntensity = computeActiveIntensity(0.0F);
                effectActive = false;
                attachedEntityId = -1;
                hostHoldTicks = 0;
                spikeTicksRemaining = 0;
                pendingCapture = false;
                fadeOutTicks = fadeOutStartIntensity > 0.02F ? FADE_OUT_TICKS : 0;
                if (fadeOutTicks == 0) {
                    resetAll();
                }
                return;
            }
            if (fadeOutTicks > 0) {
                fadeOutTicks--;
                ticksSinceCapture++;
                if (fadeOutTicks == 0) {
                    resetAll();
                }
            }
            return;
        }

        cachedDuration = inst.getDuration();
        cachedAmplifier = inst.getAmplifier();
        cachedInfinite = inst.isInfiniteDuration();
        fadeOutTicks = 0;

        if (!effectActive) {
            effectActive = true;
            activeTicks = 0;
            sampleTickCounter = 0;
            nextPulseCooldown = 4; // First dirty-frame pulse hits almost immediately
            nextPulseIsEcho = false;
            ticksSinceCapture = 0;
            hasLastRot = false;
            pendingCapture = true;
        } else {
            activeTicks++;
        }

        // Track smoothed look velocity to drive subtle directional optical-flow jelly stretch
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

        // Periodic irregular "掺水" dirty-frame injection + sharp Lobotomy freeze-lock SFX
        if (nextPulseCooldown > 0) {
            nextPulseCooldown--;
        } else {
            boolean isEcho = nextPulseIsEcho;
            nextPulseIsEcho = false;

            boolean hazardUnsafe = player.fallDistance > 2.0F || player.isInLava();
            boolean allowHost = FibHeresyClientConfig.DISORIENTATION_HOST_SPLICE.get() && !hazardUnsafe;
            LivingEntity host = allowHost ? pickNextCandidate(player, lastHostId) : null;

            if (host != null) {
                attachedEntityId = host.getId();
                lastHostId = host.getId();
                hostHoldTicks = isEcho ? ECHO_HOST_HOLD_TICKS : DIRTY_HOST_HOLD_TICKS;
                hostRollSign = -hostRollSign;
            } else {
                attachedEntityId = -1;
                hostHoldTicks = 0;
            }

            spikeTicksRemaining = isEcho ? (SPIKE_DECAY_TICKS / 2) : SPIKE_DECAY_TICKS;
            pendingCapture = true;

            // Clustered irregular cadence: 12% double-glitch echo, 15% eerie long lull, else standard
            float roll = player.getRandom().nextFloat();
            float gapScale = 1.0F;
            if (activeTicks > TOLERANCE_START_TICKS) {
                gapScale *= 1.35F;
            }
            if (cachedAmplifier > 0) {
                gapScale *= Math.max(0.70F, 1.0F - 0.12F * cachedAmplifier);
            }

            if (!isEcho && roll < 0.12F) {
                nextPulseIsEcho = true;
                nextPulseCooldown = 12 + player.getRandom().nextInt(4); // quick stutter echo
            } else if (roll < 0.27F) {
                int lull = 62 + player.getRandom().nextInt(21);        // eerie prolonged silence
                nextPulseCooldown = Math.max(20, Math.round(lull * gapScale));
            } else {
                int base = MIN_PULSE_GAP_TICKS
                        + player.getRandom().nextInt(MAX_PULSE_GAP_TICKS - MIN_PULSE_GAP_TICKS + 1);
                nextPulseCooldown = Math.max(18, Math.round(base * gapScale));
            }

            // Play Lobotomy view-splice SFX on Players channel (respecting client volume & intensity)
            float cfgVol = FibHeresyClientConfig.DISORIENTATION_SOUND_VOLUME.get().floatValue();
            float envVol = Math.max(0.35F, computeActiveIntensity(0.0F));
            float finalVol = Mth.clamp(cfgVol * envVol * (isEcho ? 0.58F : 1.0F), 0.0F, 1.0F);
            if (finalVol > 0.01F) {
                float ampPitchDrop = Math.min(0.10F, cachedAmplifier * 0.03F);
                float pitch = (isEcho ? 1.04F : 0.97F) - ampPitchDrop + player.getRandom().nextFloat() * 0.06F;
                mc.getSoundManager().play(new SimpleSoundInstance(
                        ModSounds.DISORIENTATION_PULSE.get().getLocation(),
                        SoundSource.PLAYERS,
                        finalVol,
                        pitch,
                        SoundInstance.createUnseededRandom(),
                        false,
                        0,
                        SoundInstance.Attenuation.NONE,
                        0.0D,
                        0.0D,
                        0.0D,
                        true
                ));
            }
        }
    }

    /**
     * Registered as a dedicated overlay below all vanilla HUD elements ({@link ClientModEvents#registerGuiOverlays}),
     * so disabling Vignette in Rubidium Extra / OptiFine / HUD mods never breaks Disorientation visuals.
     */
    public static void renderOverlay(ForgeGui forgeGui, GuiGraphics gui, float partialTick, int width, int height) {
        if (!effectActive && fadeOutTicks <= 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }

        float intensity = effectActive
                ? computeActiveIntensity(partialTick)
                : fadeOutStartIntensity * smoothstep(Mth.clamp((fadeOutTicks - partialTick) / (float) FADE_OUT_TICKS, 0.0F, 1.0F));
        if (intensity <= 0.004F) {
            return;
        }

        LivingEntity activeHost = getActiveCameraHost();
        boolean onHost = activeHost != null;

        if (effectActive && pendingCapture) {
            captureIntoRing(mc, onHost);
            pendingCapture = false;
            ticksSinceCapture = 0;
        }

        float timeSec = (player.tickCount + partialTick) * 0.05F;
        boolean reduceFlash = FibHeresyClientConfig.DISORIENTATION_REDUCE_FLASHING.get();
        float rawSpike = spikeTicksRemaining > 0
                ? Mth.clamp((spikeTicksRemaining - partialTick) / (float) SPIKE_DECAY_TICKS, 0.0F, 1.0F)
                : 0.0F;
        float flashSpike = reduceFlash ? 0.0F : rawSpike;
        float interpPhase = Mth.clamp((ticksSinceCapture + partialTick) / (float) SAMPLE_INTERVAL_TICKS, 0.0F, 1.0F);

        // Current camera orientation for V3 rotational reprojection
        Camera cam = mc.gameRenderer.getMainCamera();
        float curCamYaw = cam.getYRot();
        float curCamPitch = cam.getXRot();
        float reprojStrength = FibHeresyClientConfig.DISORIENTATION_REPROJECTION.get().floatValue();
        float aspect = width / (float) Math.max(1, height);
        float vFovRad = lastVerticalFovDeg * Mth.DEG_TO_RAD;
        float hFovRad = 2.0F * (float) Math.atan(Math.tan(vFovRad * 0.5F) * aspect);

        // Distinct tint: sickly fungal bile-olive during host-POV vs pale rose on player-POV
        float tintR = onHost ? 0.80F : 1.00F;
        float tintG = onHost ? 0.96F : 0.95F;
        float tintB = onHost ? 0.68F : 0.98F;

        if (ringHead >= 0 && slotValid[ringHead]) {
            int newest = ringHead;
            int prev1 = (ringHead + RING_SLOTS - 1) % RING_SLOTS;
            int prev2 = (ringHead + RING_SLOTS - 2) % RING_SLOTS;

            // 1. Subtle 2-frame world-stabilized afterimage trail
            if (slotValid[prev2]) {
                float[] shift = computeReprojShift(prev2, onHost, curCamYaw, curCamPitch, hFovRad, vFovRad, reprojStrength);
                float trail2Alpha = (0.07F + rawSpike * 0.05F) * intensity;
                drawJellyMesh(texIds[prev2], width, height, timeSec - 0.16F,
                        (0.011F + rawSpike * 0.011F) * intensity,
                        smoothYawVel * 0.0010F + shift[0], smoothPitchVel * 0.0010F + shift[1],
                        tintR, tintG * 0.94F, tintB * 0.96F, trail2Alpha, false);
            }
            if (slotValid[prev1]) {
                float[] shift = computeReprojShift(prev1, onHost, curCamYaw, curCamPitch, hFovRad, vFovRad, reprojStrength);
                float trail1Alpha = (0.15F + rawSpike * 0.10F) * intensity;
                drawJellyMesh(texIds[prev1], width, height, timeSec - 0.08F,
                        (0.009F + rawSpike * 0.013F) * intensity,
                        smoothYawVel * 0.0007F + shift[0], smoothPitchVel * 0.0007F + shift[1],
                        tintR, tintG * 0.97F, tintB * 0.98F, trail1Alpha, false);
            }

            // 2. Primary ~10 Hz jelly-warped interpolated frame (world-reprojected)
            float[] shiftNewest = computeReprojShift(newest, onHost, curCamYaw, curCamPitch, hFovRad, vFovRad, reprojStrength);
            float jellyAmp = ((0.0065F + interpPhase * 0.0080F) + rawSpike * 0.017F) * intensity;
            float primaryAlpha = (Mth.lerp(interpPhase, 0.72F, 0.32F) + rawSpike * 0.15F) * intensity;
            primaryAlpha = Mth.clamp(primaryAlpha, 0.0F, 0.88F);
            drawJellyMesh(texIds[newest], width, height, timeSec,
                    jellyAmp,
                    smoothYawVel * 0.0005F * (0.4F + interpPhase) + shiftNewest[0],
                    smoothPitchVel * 0.0005F * (0.4F + interpPhase) + shiftNewest[1],
                    tintR, tintG, tintB, primaryAlpha, false);

            // 3. True Screen-blended Overexposure Lift (brightens dark caves without white-clipping daylight!)
            float bloomAlpha = (0.16F + 0.05F * Mth.sin(timeSec * 3.8F) + flashSpike * 0.22F) * intensity;
            if (onHost) {
                bloomAlpha *= 0.70F; // Keep host-POV darker & grittier
            }
            drawJellyMesh(texIds[newest], width, height, timeSec + 0.25F,
                    jellyAmp * 1.20F,
                    -smoothYawVel * 0.0004F + shiftNewest[0], -smoothPitchVel * 0.0004F + shiftNewest[1],
                    tintR, tintG * 0.96F, tintB * 0.98F, Mth.clamp(bloomAlpha, 0.0F, 0.40F), true);
        }

        // 4. Screen-blended atmospheric veil + Host-POV necrotic fungal-eye framing
        if (onHost) {
            // Sickly fungal-olive wash + heavy dark peripheral tunnel vignette + dirty-signal scanlines
            int greenWashAlpha = (int) (0x34 * intensity);
            gui.fill(0, 0, width, height, (Mth.clamp(greenWashAlpha, 0, 0x48) << 24) | 0x4E682E);

            int borderY = Math.max(28, height / 4);
            int darkEdge = ((int) (0xB8 * intensity) << 24) | 0x0A1208;
            gui.fillGradient(0, 0, width, borderY, darkEdge, 0x000A1208);
            gui.fillGradient(0, height - borderY, width, height, 0x000A1208, darkEdge);

            // Subtle dirty-signal scanline bands across host vision
            int scanAlpha = Mth.clamp((int) (0x18 * intensity), 0, 0x24);
            int scanColor = (scanAlpha << 24) | 0x081006;
            int offset = (player.tickCount * 3) % 6;
            for (int y = offset; y < height; y += 6) {
                gui.fill(0, y, width, y + 1, scanColor);
            }
        } else {
            // Soft pale-rose overexposure veil using true Screen blend (never clips snow/daylight)
            float veilAlpha = Mth.clamp((0.08F + flashSpike * 0.13F) * intensity, 0.0F, 0.28F);
            drawScreenTintQuad(width, height, 1.0F, 0.92F, 0.96F, veilAlpha);

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            int edgeY = Math.max(18, height / 6);
            int edgeAlpha = Mth.clamp((int) ((0x22 + flashSpike * 0.24F * 255.0F) * intensity), 0, 0x58);
            int edgeColor = (edgeAlpha << 24) | 0xF5B8D8;
            gui.fillGradient(0, 0, width, edgeY, edgeColor, 0x00F5B8D8);
            gui.fillGradient(0, height - edgeY, width, height, 0x00F5B8D8, edgeColor);
            RenderSystem.disableBlend();
        }
    }

    private static float computeActiveIntensity(float partialTick) {
        float cfg = FibHeresyClientConfig.DISORIENTATION_VISUAL_INTENSITY.get().floatValue();
        if (cfg <= 0.001F) {
            return 0.0F;
        }
        float onset = smoothstep(Mth.clamp((activeTicks + partialTick) / (float) ONSET_TICKS, 0.0F, 1.0F));
        float tail = cachedInfinite
                ? 1.0F
                : smoothstep(Mth.clamp((cachedDuration - partialTick) / (float) TAIL_TICKS, 0.0F, 1.0F));
        float ampScale = Math.min(1.45F, 1.0F + 0.22F * Math.min(cachedAmplifier, 3));
        float tolerance = activeTicks > TOLERANCE_START_TICKS ? 0.78F : 1.0F;
        return Mth.clamp(onset * tail * ampScale * tolerance * cfg, 0.0F, 1.35F);
    }

    private static float smoothstep(float x) {
        return x * x * (3.0F - 2.0F * x);
    }

    private static float[] computeReprojShift(
            int slot, boolean curOnHost,
            float curYaw, float curPitch,
            float hFovRad, float vFovRad, float reprojStrength
    ) {
        if (reprojStrength <= 0.001F || captureWasHost[slot] != curOnHost) {
            return new float[]{0.0F, 0.0F};
        }
        float dyawRad = Mth.wrapDegrees(curYaw - captureYaw[slot]) * Mth.DEG_TO_RAD;
        float dpitchRad = (curPitch - capturePitch[slot]) * Mth.DEG_TO_RAD;
        float du = Mth.clamp((dyawRad / Math.max(0.35F, hFovRad)) * reprojStrength, -0.35F, 0.35F);
        float dv = Mth.clamp((-dpitchRad / Math.max(0.35F, vFovRad)) * reprojStrength, -0.35F, 0.35F);
        return new float[]{du, dv};
    }

    private static void captureIntoRing(Minecraft mc, boolean onHost) {
        int prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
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
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mc.getMainRenderTarget().frameBufferId);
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

            Camera cam = mc.gameRenderer.getMainCamera();
            captureYaw[nextSlot] = cam.getYRot();
            capturePitch[nextSlot] = cam.getXRot();
            captureWasHost[nextSlot] = onHost;
            slotValid[nextSlot] = true;
            ringHead = nextSlot;
        } catch (Throwable ignored) {
            // Keep running safely if a shader pack intercepts the render target
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevReadFbo);
        }
    }

    /**
     * Renders a captured framebuffer texture through a reusable 16×10 warped UV mesh.
     * When {@code screenBlend} is true, uses Photoshop-style Screen blending ({@code 1-dst, 1})
     * with premultiplied color so dark areas brighten smoothly without clipping bright scenes.
     */
    private static void drawJellyMesh(
            int texId, int width, int height,
            float time, float amp, float flowU, float flowV,
            float r, float g, float b, float alpha, boolean screenBlend
    ) {
        if (texId == 0 || alpha <= 0.005F) {
            return;
        }
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        float cr = r;
        float cg = g;
        float cb = b;
        float ca = alpha;
        if (screenBlend) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR, GlStateManager.DestFactor.ONE);
            cr = r * alpha;
            cg = g * alpha;
            cb = b * alpha;
            ca = 1.0F;
        } else {
            RenderSystem.defaultBlendFunc();
        }
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, texId);

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);

        for (int row = 0; row <= GRID_ROWS; row++) {
            float ny = row / (float) GRID_ROWS;
            float edgeY = Mth.sin(ny * Mth.PI);
            for (int col = 0; col <= GRID_COLS; col++) {
                float nx = col / (float) GRID_COLS;
                float edgeMask = Mth.sin(nx * Mth.PI) * edgeY;

                float waveU = Mth.sin(ny * 7.2F + time * 4.4F) * 0.65F
                        + Mth.cos(nx * 5.6F - ny * 4.1F + time * 3.1F) * 0.35F;
                float waveV = Mth.cos(nx * 6.8F + time * 3.9F) * 0.65F
                        + Mth.sin(ny * 5.2F + nx * 3.7F - time * 2.8F) * 0.35F;

                float u = nx + (waveU * amp + flowU) * edgeMask;
                float v = (1.0F - ny) + (waveV * amp + flowV) * edgeMask;

                U_GRID[row][col] = Mth.clamp(u, 0.0F, 1.0F);
                V_GRID[row][col] = Mth.clamp(v, 0.0F, 1.0F);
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
                buffer.vertex(x0, y1, -90.0D).uv(U_GRID[row + 1][col], V_GRID[row + 1][col]).color(cr, cg, cb, ca).endVertex();
                buffer.vertex(x1, y1, -90.0D).uv(U_GRID[row + 1][col + 1], V_GRID[row + 1][col + 1]).color(cr, cg, cb, ca).endVertex();
                buffer.vertex(x1, y0, -90.0D).uv(U_GRID[row][col + 1], V_GRID[row][col + 1]).color(cr, cg, cb, ca).endVertex();
                buffer.vertex(x0, y0, -90.0D).uv(U_GRID[row][col], V_GRID[row][col]).color(cr, cg, cb, ca).endVertex();
            }
        }
        tesselator.end();

        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    private static void drawScreenTintQuad(int width, int height, float r, float g, float b, float alpha) {
        if (alpha <= 0.003F) {
            return;
        }
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR, GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        float cr = r * alpha;
        float cg = g * alpha;
        float cb = b * alpha;

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        buffer.vertex(0.0D, height, -90.0D).color(cr, cg, cb, 1.0F).endVertex();
        buffer.vertex(width, height, -90.0D).color(cr, cg, cb, 1.0F).endVertex();
        buffer.vertex(width, 0.0D, -90.0D).color(cr, cg, cb, 1.0F).endVertex();
        buffer.vertex(0.0D, 0.0D, -90.0D).color(cr, cg, cb, 1.0F).endVertex();
        tesselator.end();

        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        DISORIENTED_ENTITY_IDS.clear();
        resetAll();
        releaseTextures();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            DISORIENTED_ENTITY_IDS.clear();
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
        boolean isDisoriented = DISORIENTED_ENTITY_IDS.contains(entity.getId())
                || entity.hasEffect(ModEffects.DISORIENTATION.get());
        return (isInfected || isDisoriented) && (entity instanceof Mob || entity instanceof Player);
    }

    /**
     * Watcher-biased candidate picker: strongly prefers infected/disoriented entities
     * that are actively facing and seeing the player, maximizing horror while reducing
     * unintended wallhack scouting value.
     */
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

        List<LivingEntity> pool = new ArrayList<>(found.size());
        for (LivingEntity e : found) {
            if (e.getId() != avoidEntityId) {
                pool.add(e);
            }
        }
        if (pool.isEmpty()) {
            pool = found;
        }

        Vec3 playerEye = player.getEyePosition();
        int[] weights = new int[pool.size()];
        int totalWeight = 0;
        for (int i = 0; i < pool.size(); i++) {
            LivingEntity e = pool.get(i);
            Vec3 hostEye = e.getEyePosition();
            Vec3 toPlayer = playerEye.subtract(hostEye);
            int w = 1;
            if (toPlayer.lengthSqr() > 0.01D) {
                double facing = e.getViewVector(1.0F).dot(toPlayer.normalize());
                if (facing > 0.55D) {
                    w += 4;
                }
                HitResult hit = player.level().clip(new ClipContext(
                        hostEye, playerEye, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, e
                ));
                if (hit.getType() == HitResult.Type.MISS) {
                    w += 2;
                }
            }
            weights[i] = w;
            totalWeight += w;
        }

        int pick = player.getRandom().nextInt(totalWeight);
        int acc = 0;
        for (int i = 0; i < pool.size(); i++) {
            acc += weights[i];
            if (pick < acc) {
                return pool.get(i);
            }
        }
        return pool.get(pool.size() - 1);
    }

    private static void resetAll() {
        effectActive = false;
        activeTicks = 0;
        fadeOutTicks = 0;
        fadeOutStartIntensity = 0.0F;
        cachedDuration = 0;
        cachedAmplifier = 0;
        cachedInfinite = false;
        attachedEntityId = -1;
        hostHoldTicks = 0;
        nextPulseCooldown = 0;
        nextPulseIsEcho = false;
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
            captureWasHost[i] = false;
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
