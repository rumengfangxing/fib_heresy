package com.fib_heresy.client.layer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.fib_heresy.entity.ShadowHostEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Pure client-side Embeddium-safe dodge distortion effect:
 * During the 10-tick (0.5s) dodge window, renders 3 offset translucent silhouettes
 * with radial jitter and purple-white tinting around the Shadow Host.
 */
public class ShadowHostAfterimageLayer extends GeoRenderLayer<ShadowHostEntity> {
    private static final ThreadLocal<Boolean> RENDERING_CLONE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static final float[][] OFFSETS = {
            {-0.62F, 0.02F,  0.14F},
            { 0.62F, 0.04F, -0.10F},
            { 0.00F, 0.08F, -0.58F}
    };

    public ShadowHostAfterimageLayer(GeoRenderer<ShadowHostEntity> entityRenderer) {
        super(entityRenderer);
    }

    @Override
    public void render(PoseStack poseStack, ShadowHostEntity animatable, BakedGeoModel bakedModel,
                       RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
                       float partialTick, int packedLight, int packedOverlay) {
        if (RENDERING_CLONE.get()) {
            return;
        }
        int remaining = animatable.getDodgeVisualTicks();
        if (remaining <= 0) {
            return;
        }

        float progress = 1.0F - ((remaining - partialTick) / (float) ShadowHostEntity.DODGE_WINDOW_TICKS);
        float clamped = Mth.clamp(progress, 0.0F, 1.0F);
        // Smooth bell curve peaking quickly and fading out cleanly at 0.5s
        float alphaBase = Mth.sin(clamped * (float) Math.PI) * 0.52F;
        if (alphaBase <= 0.02F) {
            return;
        }

        float time = animatable.tickCount + partialTick;
        RenderType ghostType = RenderType.entityTranslucent(getTextureResource(animatable));

        RENDERING_CLONE.set(Boolean.TRUE);
        try {
            for (int i = 0; i < OFFSETS.length; i++) {
                float[] base = OFFSETS[i];
                float spread = 0.65F + clamped * 0.55F;
                float jitterX = Mth.sin(time * 2.4F + i * 2.1F) * 0.08F;
                float jitterZ = Mth.cos(time * 2.7F + i * 1.7F) * 0.08F;

                poseStack.pushPose();
                poseStack.translate(base[0] * spread + jitterX, base[1], base[2] * spread + jitterZ);

                float tintR = i == 2 ? 0.85F : 0.65F;
                float tintG = i == 2 ? 0.72F : 0.48F;
                float tintB = 1.0F;

                getRenderer().reRender(
                        bakedModel, poseStack, bufferSource, animatable, ghostType,
                        bufferSource.getBuffer(ghostType), partialTick,
                        packedLight, OverlayTexture.NO_OVERLAY,
                        tintR, tintG, tintB, alphaBase
                );
                poseStack.popPose();
            }
        } finally {
            RENDERING_CLONE.set(Boolean.FALSE);
        }
    }
}
