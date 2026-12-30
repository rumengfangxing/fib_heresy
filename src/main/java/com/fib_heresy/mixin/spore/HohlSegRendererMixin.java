package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Client.Renderers.HohlSegRenderer;
import com.Harbinger.Spore.Sentities.BaseEntities.HohlMultipart;
import com.fib_heresy.FibHeresy;
import com.fib_heresy.client.CinderfresserRenderHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Standardizes rendering for {@link HohlMultipart} body segments and tail belonging to
 * {@code CinderfresserEntity}:
 * <ul>
 *   <li>Replaces Spore's buggy double {@code super.render} pass (unpitched + pitched, which caused
 *       severe coplanar Z-fighting and spiky double-model artifacts) with a single pitched pass.</li>
 *   <li>Applies charred basalt-ash albedo textures and suppresses fleshy pink {@code worm_innards.png}
 *       connectors.</li>
 *   <li>Draws clean additive molten-ember seams using {@link RenderType#eyes} with micro-scale offset.</li>
 * </ul>
 */
@Mixin(value = HohlSegRenderer.class, remap = false)
public abstract class HohlSegRendererMixin<T extends HohlMultipart>
        extends LivingEntityRenderer<T, EntityModel<T>> {

    @Unique
    private static final ResourceLocation FIB_HERESY$SEG1 =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/cinderfresser/cinderfresser_seg1.png");
    @Unique
    private static final ResourceLocation FIB_HERESY$SEG2 =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/cinderfresser/cinderfresser_seg2.png");
    @Unique
    private static final ResourceLocation FIB_HERESY$SEG3 =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/cinderfresser/cinderfresser_seg3.png");
    @Unique
    private static final ResourceLocation FIB_HERESY$TAIL =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/cinderfresser/cinderfresser_tail.png");

    @Unique
    private static final ResourceLocation FIB_HERESY$SEG1_EMI =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/cinderfresser/cinderfresser_seg1_emissive.png");
    @Unique
    private static final ResourceLocation FIB_HERESY$SEG2_EMI =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/cinderfresser/cinderfresser_seg2_emissive.png");
    @Unique
    private static final ResourceLocation FIB_HERESY$SEG3_EMI =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/cinderfresser/cinderfresser_seg3_emissive.png");
    @Unique
    private static final ResourceLocation FIB_HERESY$TAIL_EMI =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/cinderfresser/cinderfresser_tail_emissive.png");

    @Shadow
    @Final
    private EntityModel<T> tailModel;

    @Shadow
    @Final
    private EntityModel<T> adatailModel;

    @Shadow
    public abstract EntityModel<T> getSegmentModel(T type);

    protected HohlSegRendererMixin(EntityRendererProvider.Context ctx, EntityModel<T> model, float shadow) {
        super(ctx, model, shadow);
    }

    @Unique
    private static ResourceLocation fibHeresy$getCinderTexture(HohlMultipart seg, boolean emissive) {
        if (seg.isTail()) {
            return emissive ? FIB_HERESY$TAIL_EMI : FIB_HERESY$TAIL;
        }
        return switch (seg.getSegmentVariant()) {
            case MELEE -> emissive ? FIB_HERESY$SEG2_EMI : FIB_HERESY$SEG2;
            case ORGAN -> emissive ? FIB_HERESY$SEG3_EMI : FIB_HERESY$SEG3;
            default -> emissive ? FIB_HERESY$SEG1_EMI : FIB_HERESY$SEG1;
        };
    }

    @Inject(method = "<init>", at = @At("TAIL"), require = 0)
    private void fibHeresy$addCinderEmissiveLayer(EntityRendererProvider.Context context, CallbackInfo ci) {
        this.addLayer(new CinderSegmentEmissiveLayer<>(this));
    }

    @Inject(
            method = "render(Lcom/Harbinger/Spore/Sentities/BaseEntities/HohlMultipart;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fibHeresy$singlePassCinderSegmentRender(
            T type,
            float entityYaw,
            float partialTicks,
            PoseStack stack,
            MultiBufferSource source,
            int light,
            CallbackInfo ci
    ) {
        if (!CinderfresserRenderHelper.isCinderSegment(type)) {
            return;
        }
        ci.cancel();

        this.model = type.isTail()
                ? (type.isAdapted() ? this.adatailModel : this.tailModel)
                : this.getSegmentModel(type);

        float pitch = 0.0F;
        ClientLevel level = Minecraft.getInstance().level;
        int parentId = type.getParentIntId();
        if (level != null && parentId != -1 && !type.isInvisible()) {
            Entity parent = level.getEntity(parentId);
            if (parent != null) {
                Vec3 diff = parent.getPosition(partialTicks).subtract(type.getPosition(partialTicks));
                if (diff.lengthSqr() > 1.0E-5D) {
                    double ny = Mth.clamp(diff.normalize().y, -1.0D, 1.0D);
                    pitch = (float) (-Math.asin(ny));
                }
            }
        }

        stack.pushPose();
        if (pitch != 0.0F) {
            stack.mulPose(Axis.XP.rotation(pitch));
        }
        super.render(type, entityYaw, partialTicks, stack, source, light);
        stack.popPose();
    }

    @Inject(
            method = "getTextureLocation(Lcom/Harbinger/Spore/Sentities/BaseEntities/HohlMultipart;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fibHeresy$cinderSegmentTexture(T entity, CallbackInfoReturnable<ResourceLocation> cir) {
        if (CinderfresserRenderHelper.isCinderSegment(entity)) {
            cir.setReturnValue(fibHeresy$getCinderTexture(entity, false));
        }
    }

    @Inject(method = "renderConnection", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$suppressFleshyInnardsConnection(
            T parent,
            Entity to,
            PoseStack stack,
            MultiBufferSource buffer,
            float partialTick,
            CallbackInfo ci
    ) {
        if (CinderfresserRenderHelper.isCinderSegment(parent)) {
            ci.cancel();
        }
    }

    @Unique
    private static final class CinderSegmentEmissiveLayer<E extends HohlMultipart, M extends EntityModel<E>>
            extends RenderLayer<E, M> {

        CinderSegmentEmissiveLayer(RenderLayerParent<E, M> parent) {
            super(parent);
        }

        @Override
        public void render(
                PoseStack poseStack,
                MultiBufferSource buffer,
                int packedLight,
                E entity,
                float limbSwing,
                float limbSwingAmount,
                float partialTicks,
                float ageInTicks,
                float netHeadYaw,
                float headPitch
        ) {
            if (entity.isInvisible() || !CinderfresserRenderHelper.isCinderSegment(entity)) {
                return;
            }
            ResourceLocation tex = fibHeresy$getCinderTexture(entity, true);
            float intensity = 0.72F + 0.22F * Mth.sin(ageInTicks * 0.12F + entity.getId() * 0.45F);
            poseStack.pushPose();
            poseStack.scale(1.006F, 1.006F, 1.006F);
            VertexConsumer consumer = buffer.getBuffer(RenderType.eyes(tex));
            this.getParentModel().renderToBuffer(
                    poseStack,
                    consumer,
                    0xF000F0,
                    OverlayTexture.NO_OVERLAY,
                    intensity,
                    intensity,
                    intensity,
                    1.0F
            );
            poseStack.popPose();
        }
    }
}
