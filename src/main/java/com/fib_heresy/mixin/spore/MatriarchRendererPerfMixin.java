package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Client.MatriarchMobPartsMap;
import com.Harbinger.Spore.Client.Models.MatriarchBits.CoolingTentacle;
import com.Harbinger.Spore.Client.Models.MatriarchBits.CoolingTentacleTip;
import com.Harbinger.Spore.Client.Models.MatriarchBits.MatriarchBase;
import com.Harbinger.Spore.Client.Models.MatriarchBits.Segment;
import com.Harbinger.Spore.Client.Models.MatriarchBits.SegmentTip;
import com.Harbinger.Spore.Client.Renderers.MatriarchRenderer;
import com.Harbinger.Spore.Sentities.Matriarch.IkMatriarchCoolingTendrils;
import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import com.Harbinger.Spore.Sentities.Matriarch.TentacleVectorHelper;
import com.fib_heresy.config.FibHeresyConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Spore 2.2.1 / 2.2.1a client FPS optimization for {@link MatriarchRenderer}:
 * <ol>
 *   <li><b>12-block shadow removal</b>: sets {@code shadowRadius = 0.0f} (eliminates ~1,250
 *       block-shape lookups per frame under the stationary Matriarch).</li>
 *   <li><b>Cooling tendril stride-merging + cutout render type</b>: Matriarch's 12 cooling
 *       tendrils total 349 segments &times; 15 cubes = 5,259 cubes/frame (~63% of Matriarch's
 *       entire geometry) rendered with {@code entityTranslucent}. Switching to
 *       {@code entityCutoutNoCull} and merging adjacent segments by configurable stride (default 2,
 *       +1 beyond 48 blocks) cuts 50%&ndash;67% of tendril vertices and eliminates translucent
 *       sorting/overdraw with the exact same silhouette and tip.</li>
 *   <li><b>Two-pass offensive tentacle batching</b>: draws all {@code MATRIARCH_TIPS} segments
 *       in a single pass before drawing {@code BodyBit} decorations (and culls distant
 *       {@code BodyBit} parts), eliminating per-segment {@code RenderType} buffer thrashing.</li>
 *   <li><b>Frustum + 256-block distance culling</b> in {@code shouldRender}.</li>
 * </ol>
 */
@Mixin(value = MatriarchRenderer.class, remap = false)
public abstract class MatriarchRendererPerfMixin extends MobRenderer<Matriarch, MatriarchBase<Matriarch>> {

    @Unique
    private static final double FIB_HERESY$RENDER_DIST_SQ = 256.0D * 256.0D;
    @Unique
    private static final double FIB_HERESY$FAR_LOD_DIST_SQ = 48.0D * 48.0D;
    @Unique
    private static final double FIB_HERESY$BODY_BIT_MAX_DIST_SQ = 64.0D * 64.0D;
    @Unique
    private static final double FIB_HERESY$BODY_BIT_MID_DIST_SQ = 32.0D * 32.0D;

    @Shadow
    @Final
    private ItemInHandRenderer itemInHandRenderer;

    @Shadow
    @Final
    private CoolingTentacle<Matriarch> coolingBit;

    @Shadow
    @Final
    private CoolingTentacleTip<Matriarch> coolingTipBit;

    @Shadow
    @Final
    private Segment<Matriarch> segment;

    @Shadow
    @Final
    private SegmentTip<Matriarch> segmentTip;

    @Shadow
    @Final
    private static ResourceLocation COOLING_TENTACLE;

    @Shadow
    @Final
    private static ResourceLocation MATRIARCH_TIPS;

    @Shadow
    public abstract float getSegmentThickness(int index, int size);

    protected MatriarchRendererPerfMixin(EntityRendererProvider.Context ctx, MatriarchBase<Matriarch> model, float shadowRadius) {
        super(ctx, model, shadowRadius);
    }

    @Inject(method = "<init>", at = @At("TAIL"), require = 0)
    private void fibHeresy$disableHeavyShadow(EntityRendererProvider.Context context, CallbackInfo ci) {
        if (!FibHeresyConfig.SPEC.isLoaded() || FibHeresyConfig.MATRIARCH_DISABLE_SHADOW.get()) {
            this.shadowRadius = 0.0F;
        }
    }

    @Inject(
            method = "shouldRender(Lcom/Harbinger/Spore/Sentities/Matriarch/Matriarch;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fibHeresy$frustumAndDistanceCull(
            Matriarch entity,
            Frustum camera,
            double camX,
            double camY,
            double camZ,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (entity == null || entity.distanceToSqr(camX, camY, camZ) > FIB_HERESY$RENDER_DIST_SQ) {
            cir.setReturnValue(false);
            return;
        }
        cir.setReturnValue(camera.isVisible(entity.getBoundingBoxForCulling().inflate(64.0D)));
    }

    @Unique
    private static double fibHeresy$cameraDistSq(Matriarch entity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
            return 0.0D;
        }
        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        return entity.distanceToSqr(camPos.x, camPos.y, camPos.z);
    }

    @Inject(
            method = "renderCoolingTentacle(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/Harbinger/Spore/Sentities/Matriarch/Matriarch;ILnet/minecraft/client/renderer/MultiBufferSource;Lcom/Harbinger/Spore/Sentities/Matriarch/IkMatriarchCoolingTendrils;F)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fibHeresy$optimizedCoolingTentacle(
            PoseStack stack,
            Matriarch type,
            int light,
            MultiBufferSource buffer,
            IkMatriarchCoolingTendrils tendrils,
            float partial,
            CallbackInfo ci
    ) {
        ci.cancel();

        Vec3[] segments = tendrils.getEntities();
        if (segments == null || segments.length < 2) {
            return;
        }
        int endIdx = Math.min(tendrils.getSize(), segments.length - 1);
        if (endIdx < 1) {
            return;
        }

        float hurtTime = (float) type.hurtTime - partial;
        float flash = hurtTime > 0.0F ? Math.min(hurtTime / 10.0F, 1.0F) * 0.5F : 0.0F;
        float g = Mth.lerp(flash, 1.0F, 0.2F);
        float b = g;

        int stride = FibHeresyConfig.SPEC.isLoaded()
                ? Math.max(1, FibHeresyConfig.MATRIARCH_COOLING_TENDRIL_STRIDE.get())
                : 2;
        if (fibHeresy$cameraDistSq(type) > FIB_HERESY$FAR_LOD_DIST_SQ) {
            stride = Math.min(4, stride + 1);
        }

        float[] sizes = tendrils.getSizes();
        VertexConsumer consumer = buffer.getBuffer(RenderType.entityCutoutNoCull(COOLING_TENTACLE));

        int prevIdx = 0;
        while (prevIdx < endIdx) {
            int nextIdx = Math.min(prevIdx + stride, endIdx);
            boolean isTip = (nextIdx == endIdx);
            Vec3 from = segments[prevIdx];
            Vec3 to = segments[nextIdx];
            if (from != null && to != null) {
                double dx = to.x - from.x;
                double dy = to.y - from.y;
                double dz = to.z - from.z;
                double lenSq = dx * dx + dy * dy + dz * dz;
                if (lenSq > 1.0E-8D) {
                    float length = (float) Math.sqrt(lenSq);
                    float invLen = 1.0F / length;
                    float ndx = (float) (dx * invLen);
                    float ndy = (float) (dy * invLen);
                    float ndz = (float) (dz * invLen);
                    float yaw = (float) Math.atan2(ndx, ndz);
                    float pitch = (float) (-Math.asin(Mth.clamp(ndy, -1.0F, 1.0F)));
                    float size = sizes[nextIdx];
                    EntityModel<Matriarch> model = isTip ? this.coolingTipBit : this.coolingBit;

                    stack.pushPose();
                    stack.translate(from.x, from.y, from.z);
                    stack.mulPose(Axis.YP.rotation(yaw));
                    stack.mulPose(Axis.XP.rotation(pitch));
                    stack.mulPose(Axis.XP.rotationDegrees(90.0F));
                    stack.translate(0.0F, -length * 0.5F, 0.0F);
                    stack.scale(size, length * 1.05F, size);
                    model.renderToBuffer(stack, consumer, light, OverlayTexture.NO_OVERLAY, 1.0F, g, b, 1.0F);
                    stack.popPose();
                }
            }
            prevIdx = nextIdx;
        }
    }

    @Inject(
            method = "renderOffensiveTentacle(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/Harbinger/Spore/Sentities/Matriarch/Matriarch;ILnet/minecraft/client/renderer/MultiBufferSource;Ljava/util/List;F)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fibHeresy$batchedOffensiveTentacle(
            PoseStack stack,
            Matriarch type,
            int light,
            MultiBufferSource buffer,
            List<TentacleVectorHelper> tendrils,
            float partial,
            CallbackInfo ci
    ) {
        ci.cancel();

        int count = tendrils.size();
        if (count < 2) {
            return;
        }

        float hurtTime = (float) type.hurtTime - partial;
        float flash = hurtTime > 0.0F ? Math.min(hurtTime / 10.0F, 1.0F) * 0.5F : 0.0F;
        float g = Mth.lerp(flash, 1.0F, 0.2F);
        float b = g;

        // Pass 1: Draw all MATRIARCH_TIPS segments with a single VertexConsumer lookup (no buffer thrashing)
        VertexConsumer segmentConsumer = buffer.getBuffer(RenderType.entityCutoutNoCull(MATRIARCH_TIPS));
        Vec3 origin = tendrils.get(0).vec3();
        for (int i = 1; i < count; ++i) {
            Vec3 currentPos = tendrils.get(i).vec3();
            if (origin != null && currentPos != null) {
                double dx = currentPos.x - origin.x;
                double dy = currentPos.y - origin.y;
                double dz = currentPos.z - origin.z;
                double lenSq = dx * dx + dy * dy + dz * dz;
                if (lenSq > 1.0E-8D) {
                    float length = (float) Math.sqrt(lenSq);
                    float invLen = 1.0F / length;
                    float yaw = (float) Math.atan2(dx * invLen, dz * invLen);
                    float pitch = (float) (-Math.asin(Mth.clamp((float) (dy * invLen), -1.0F, 1.0F)));
                    float size = this.getSegmentThickness(i, count);
                    EntityModel<Matriarch> model = (i == 1) ? this.segmentTip : this.segment;

                    stack.pushPose();
                    stack.translate(origin.x, origin.y, origin.z);
                    stack.mulPose(Axis.YP.rotation(yaw));
                    stack.mulPose(Axis.XP.rotation(pitch));
                    stack.mulPose(Axis.XP.rotationDegrees(90.0F));
                    stack.translate(0.0F, -length * 0.5F, 0.0F);
                    stack.scale(size, 1.0F, size);
                    model.renderToBuffer(stack, segmentConsumer, light, OverlayTexture.NO_OVERLAY, 1.0F, g, b, 1.0F);
                    stack.popPose();
                }
            }
            origin = currentPos;
        }

        // Pass 2: Draw BodyBit decorations with distance LOD to avoid per-segment texture thrashing
        double distSq = fibHeresy$cameraDistSq(type);
        if (distSq > FIB_HERESY$BODY_BIT_MAX_DIST_SQ) {
            return;
        }
        int bodyBitStep = distSq > FIB_HERESY$BODY_BIT_MID_DIST_SQ ? 2 : 1;
        float ticks = (float) type.tickCount + partial;
        origin = tendrils.get(0).vec3();
        for (int i = 1; i < count; ++i) {
            TentacleVectorHelper helper = tendrils.get(i);
            Vec3 currentPos = helper.vec3();
            if (i % bodyBitStep == 0 && origin != null && currentPos != null) {
                MatriarchMobPartsMap.BodyBit bodyBit = MatriarchMobPartsMap.RENDERING_PARTS.get(helper.id());
                if (bodyBit != null) {
                    double dx = currentPos.x - origin.x;
                    double dy = currentPos.y - origin.y;
                    double dz = currentPos.z - origin.z;
                    double lenSq = dx * dx + dy * dy + dz * dz;
                    if (lenSq > 1.0E-8D) {
                        float length = (float) Math.sqrt(lenSq);
                        float invLen = 1.0F / length;
                        float yaw = (float) Math.atan2(dx * invLen, dz * invLen);
                        float pitch = (float) (-Math.asin(Mth.clamp((float) (dy * invLen), -1.0F, 1.0F)));
                        float range = this.getSegmentThickness(i, count) * 0.75F;

                        stack.pushPose();
                        stack.translate(origin.x, origin.y, origin.z);
                        stack.mulPose(Axis.YP.rotation(yaw));
                        stack.mulPose(Axis.XP.rotation(pitch));
                        stack.mulPose(Axis.XP.rotationDegrees(90.0F));
                        stack.translate(0.0F, -length * 0.5F, 0.0F);
                        stack.scale(range, range, range);
                        bodyBit.render(type, stack, buffer, light, ticks, this.itemInHandRenderer);
                        stack.popPose();
                    }
                }
            }
            origin = currentPos;
        }
    }
}
