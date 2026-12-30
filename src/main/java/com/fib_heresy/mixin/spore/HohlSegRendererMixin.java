package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Client.Layers.SporeRenderTypes;
import com.Harbinger.Spore.Client.Renderers.HohlSegRenderer;
import com.Harbinger.Spore.Sentities.BaseEntities.HohlMultipart;
import com.fib_heresy.FibHeresy;
import com.fib_heresy.client.CinderfresserRenderHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Reskins {@link HohlMultipart} body segments and tail belonging to {@code CinderfresserEntity}
 * with charred basalt-ash albedo textures and single-pass glowing molten-ember emissive seams,
 * while suppressing fleshy pink {@code worm_innards.png} connectors between charred segments.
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

    /**
     * Tracks {@code super.render(...)} pass index inside {@link HohlSegRenderer#render}, which
     * invokes {@code super.render} twice per frame (pass 0 unpitched, pass 1 pitched toward parent).
     * Emissive overlay is drawn only on pass 1 to avoid double-alpha overdraw.
     */
    @Unique
    private int fibHeresy$renderPassCount = 0;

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
        this.addLayer(new CinderSegmentEmissiveLayer<>(this, () -> ++this.fibHeresy$renderPassCount));
    }

    @Inject(
            method = "render(Lcom/Harbinger/Spore/Sentities/BaseEntities/HohlMultipart;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            require = 0
    )
    private void fibHeresy$resetRenderPass(
            T type,
            float val1,
            float val2,
            PoseStack stack,
            MultiBufferSource source,
            int light,
            CallbackInfo ci
    ) {
        this.fibHeresy$renderPassCount = 0;
    }

    @Inject(method = "getTextureLocation", at = @At("HEAD"), cancellable = true, require = 0)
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

        private final java.util.function.IntSupplier nextPassSupplier;

        CinderSegmentEmissiveLayer(RenderLayerParent<E, M> parent, java.util.function.IntSupplier nextPassSupplier) {
            super(parent);
            this.nextPassSupplier = nextPassSupplier;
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
            // HohlSegRenderer#render invokes super.render twice per frame; render emissive once on pass 2 (pitched)
            if (this.nextPassSupplier.getAsInt() != 2) {
                return;
            }
            ResourceLocation tex = fibHeresy$getCinderTexture(entity, true);
            float alpha = 0.65F + 0.20F * Mth.sin(ageInTicks * 0.12F + entity.getId() * 0.45F);
            VertexConsumer consumer = buffer.getBuffer(SporeRenderTypes.glowingTranslucent(tex));
            this.getParentModel().renderToBuffer(
                    poseStack,
                    consumer,
                    0xF000F0,
                    OverlayTexture.NO_OVERLAY,
                    1.0F,
                    1.0F,
                    1.0F,
                    alpha
            );
        }
    }
}
