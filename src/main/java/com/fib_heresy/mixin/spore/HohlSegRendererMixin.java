package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Client.Layers.SporeRenderTypes;
import com.Harbinger.Spore.Client.Renderers.HohlSegRenderer;
import com.Harbinger.Spore.Sentities.BaseEntities.HohlMultipart;
import com.fib_heresy.FibHeresy;
import com.fib_heresy.entity.CinderfresserEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.multiplayer.ClientLevel;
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
 * Reskins {@link HohlMultipart} body segments and tail belonging to {@link CinderfresserEntity}
 * with charred basalt-ash albedo textures and glowing molten-ember emissive seams.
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

    protected HohlSegRendererMixin(EntityRendererProvider.Context ctx, EntityModel<T> model, float shadow) {
        super(ctx, model, shadow);
    }

    @Unique
    private static boolean fibHeresy$isCinderSegment(HohlMultipart seg) {
        if (seg == null) {
            return false;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return false;
        }
        Entity cursor = seg;
        for (int hops = 0; hops < 16 && cursor instanceof HohlMultipart hm; hops++) {
            int parentId = hm.getParentIntId();
            if (parentId == -1) {
                return false;
            }
            Entity parent = level.getEntity(parentId);
            if (parent instanceof CinderfresserEntity) {
                return true;
            }
            cursor = parent;
        }
        return false;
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
            method = {"getTextureLocation", "m_5478_"},
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fibHeresy$cinderSegmentTexture(T entity, CallbackInfoReturnable<ResourceLocation> cir) {
        if (fibHeresy$isCinderSegment(entity)) {
            cir.setReturnValue(fibHeresy$getCinderTexture(entity, false));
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
            if (entity.isInvisible() || !fibHeresy$isCinderSegment(entity)) {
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
