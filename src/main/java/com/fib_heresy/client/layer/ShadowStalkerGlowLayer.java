package com.fib_heresy.client.layer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.fib_heresy.FibHeresy;
import com.fib_heresy.entity.ShadowStalkerEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

public class ShadowStalkerGlowLayer extends GeoRenderLayer<ShadowStalkerEntity> {
    private static final ResourceLocation GLOW =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/shadow_stalker_glow.png");

    public ShadowStalkerGlowLayer(GeoRenderer<ShadowStalkerEntity> entityRenderer) {
        super(entityRenderer);
    }

    @Override
    public void render(PoseStack poseStack, ShadowStalkerEntity animatable, BakedGeoModel bakedModel,
                       RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
                       float partialTick, int packedLight, int packedOverlay) {
        RenderType glowType = RenderType.eyes(GLOW);
        getRenderer().reRender(
                bakedModel, poseStack, bufferSource, animatable, glowType,
                bufferSource.getBuffer(glowType), partialTick,
                0xF000F0, OverlayTexture.NO_OVERLAY,
                1.0F, 1.0F, 1.0F, 1.0F
        );
    }
}
