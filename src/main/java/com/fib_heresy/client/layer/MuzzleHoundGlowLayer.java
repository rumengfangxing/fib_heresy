package com.fib_heresy.client.layer;

import com.fib_heresy.FibHeresy;
import com.fib_heresy.entity.MuzzleHoundEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

public class MuzzleHoundGlowLayer extends GeoRenderLayer<MuzzleHoundEntity> {
    private static final ResourceLocation GLOW =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/muzzle_hound_glow.png");

    public MuzzleHoundGlowLayer(GeoRenderer<MuzzleHoundEntity> entityRenderer) {
        super(entityRenderer);
    }

    @Override
    public void render(PoseStack poseStack, MuzzleHoundEntity animatable, BakedGeoModel bakedModel,
                       RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
                       float partialTick, int packedLight, int packedOverlay) {
        float pulse = 0.72F + 0.28F * Mth.sin((animatable.tickCount + partialTick)
                * (animatable.isFrenzied() || animatable.isWindingUp() ? 0.45F : 0.14F));
        float red = animatable.isWindingUp() ? 1.0F : (animatable.isFrenzied() ? 1.0F : pulse);
        float green = animatable.isWindingUp() ? 0.85F : pulse;
        float blue = animatable.isFrenzied() ? 0.55F : pulse;

        RenderType glowType = RenderType.eyes(GLOW);
        getRenderer().reRender(
                bakedModel, poseStack, bufferSource, animatable, glowType,
                bufferSource.getBuffer(glowType), partialTick,
                0xF000F0, OverlayTexture.NO_OVERLAY,
                red, green, blue, 1.0F
        );
    }
}
