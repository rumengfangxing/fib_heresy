package com.fib_heresy.client.renderer;

import com.Harbinger.Spore.Client.Renderers.HohlRenderer;
import com.fib_heresy.FibHeresy;
import com.fib_heresy.entity.CinderfresserEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Renderer for {@link CinderfresserEntity} (烬噬魔): reuses Spore's Adapted Hohlfresser head model
 * with charred basalt-ash albedo texture, {@link #eyeLayerTexture()} molten-ember emissive pass,
 * true yaw+pitch head orientation (since Spore's adapted head model ignores {@code netHeadYaw}
 * and {@code headPitch}), and a micro-offset additive surge layer during charge-up and dash.
 */
public class CinderfresserRenderer extends HohlRenderer<CinderfresserEntity> {

    private static final ResourceLocation HEAD_TEXTURE =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/cinderfresser/cinderfresser_head.png");
    private static final ResourceLocation HEAD_EMISSIVE =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/cinderfresser/cinderfresser_head_emissive.png");

    public CinderfresserRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.addLayer(new CinderChargeSurgeLayer(this));
    }

    @Override
    public ResourceLocation getTextureLocation(CinderfresserEntity entity) {
        return HEAD_TEXTURE;
    }

    @Override
    public ResourceLocation eyeLayerTexture() {
        return HEAD_EMISSIVE;
    }

    @Override
    protected void setupRotations(
            CinderfresserEntity entity,
            PoseStack poseStack,
            float ageInTicks,
            float rotationYaw,
            float partialTicks
    ) {
        // Use synced yHeadRot instead of client-lagging yBodyRot so the jaws always face the dash/target
        float headYaw = Mth.rotLerp(partialTicks, entity.yHeadRotO, entity.yHeadRot);
        super.setupRotations(entity, poseStack, ageInTicks, headYaw, partialTicks);

        // Apply vertical pitch around head center so diving, climbing, and breaching leaps look natural
        float pitch = Mth.clamp(Mth.lerp(partialTicks, entity.xRotO, entity.getXRot()), -65.0F, 65.0F);
        if (Math.abs(pitch) > 0.5F) {
            float pivotY = entity.getBbHeight() * 0.5F;
            poseStack.translate(0.0F, pivotY, 0.0F);
            poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
            poseStack.translate(0.0F, -pivotY, 0.0F);
        }
    }

    private static final class CinderChargeSurgeLayer
            extends RenderLayer<CinderfresserEntity, EntityModel<CinderfresserEntity>> {

        CinderChargeSurgeLayer(RenderLayerParent<CinderfresserEntity, EntityModel<CinderfresserEntity>> parent) {
            super(parent);
        }

        @Override
        public void render(
                PoseStack poseStack,
                MultiBufferSource buffer,
                int packedLight,
                CinderfresserEntity entity,
                float limbSwing,
                float limbSwingAmount,
                float partialTicks,
                float ageInTicks,
                float netHeadYaw,
                float headPitch
        ) {
            if (entity.isInvisible() || (!entity.isCharging() && !entity.isDashing())) {
                return;
            }
            float pulse = 0.55F + 0.35F * Mth.sin(ageInTicks * 0.75F);
            poseStack.pushPose();
            // Micro-scale prevents coplanar Z-fighting with base mesh and EyeLayer
            poseStack.scale(1.008F, 1.008F, 1.008F);
            VertexConsumer consumer = buffer.getBuffer(RenderType.eyes(HEAD_EMISSIVE));
            this.getParentModel().renderToBuffer(
                    poseStack,
                    consumer,
                    0xF000F0,
                    OverlayTexture.NO_OVERLAY,
                    pulse,
                    pulse * 0.80F,
                    pulse * 0.45F,
                    1.0F
            );
            poseStack.popPose();
        }
    }
}
