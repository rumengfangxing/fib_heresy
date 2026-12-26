package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Client.Models.MatriarchBits.Others.CradleTendrilEndModel;
import com.Harbinger.Spore.Client.Models.MatriarchBits.Others.CradleTendrilModel;
import com.Harbinger.Spore.Client.Renderers.CradleRenderer;
import com.Harbinger.Spore.Sentities.Matriarch.CradleGrabTentacle;
import com.Harbinger.Spore.Sentities.Matriarch.Others.Cradle;
import com.fib_heresy.client.StaticModelFlattener;
import com.fib_heresy.config.FibHeresyConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Optimizes {@link CradleRenderer#renderTentacle} by:
 * <ul>
 *   <li>Culling tentacle rendering beyond 64 blocks from the camera.</li>
 *   <li>Looking up {@code VertexConsumer} once per texture instead of per segment.</li>
 *   <li>Eliminating per-segment {@code Vec3} allocations.</li>
 *   <li>Using stride 2 in Potato Mode.</li>
 * </ul>
 */
@Mixin(value = CradleRenderer.class, remap = false)
public abstract class CradleRendererPerfMixin<Type extends Cradle> {

    @Unique
    private static final Logger FIB_HERESY$LOGGER = LoggerFactory.getLogger("fib_heresy/CradlePerf");
    @Unique
    private static final double FIB_HERESY$TENTACLE_MAX_DIST_SQ = 64.0D * 64.0D;
    @Unique
    private static final String[] FIB_HERESY$CRADLE_ANIMATED = new String[]{
            "middlebody", "maw", "petal", "petal2", "petal3", "petal4",
            "biomassgrowth", "biomassgrowth3", "mawbiomass",
            "Brain3", "Brain4", "Brain5", "Brain6", "Brain8",
            "mawbrain", "mawbrain2"
    };

    @Shadow
    @Final
    protected CradleTendrilModel<Type> tendrilModel;

    @Shadow
    @Final
    protected CradleTendrilEndModel<Type> tendrilEndModel;

    @Shadow
    @Final
    private static ResourceLocation TENTACLE;

    @Shadow
    @Final
    private static ResourceLocation TENTACLE_TIP;

    @Inject(method = "<init>", at = @At("TAIL"), require = 0)
    private void fibHeresy$flattenCradleModel(EntityRendererProvider.Context context, CallbackInfo ci) {
        Object cradleModel = ((LivingEntityRenderer<?, ?>) (Object) this).getModel();
        int[] res = StaticModelFlattener.flatten(
                StaticModelFlattener.getModelPartField(cradleModel, "cradle"),
                StaticModelFlattener.collectFieldsByName(cradleModel, FIB_HERESY$CRADLE_ANIMATED)
        );
        FIB_HERESY$LOGGER.info("Flattened CradleModel (100% lossless, AcceleratedRendering-native): {}->{}", res[0], res[1]);
    }

    @Inject(
            method = "renderTentacle(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/Harbinger/Spore/Sentities/Matriarch/Others/Cradle;ILnet/minecraft/client/renderer/MultiBufferSource;Lcom/Harbinger/Spore/Sentities/Matriarch/CradleGrabTentacle;F)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fibHeresy$batchedCradleTentacle(
            PoseStack stack,
            Type type,
            int light,
            MultiBufferSource buffer,
            CradleGrabTentacle body,
            float partial,
            CallbackInfo ci
    ) {
        ci.cancel();

        if (type == null || body == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null) {
            Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
            if (type.distanceToSqr(camPos.x, camPos.y, camPos.z) > FIB_HERESY$TENTACLE_MAX_DIST_SQ) {
                return;
            }
        }

        List<Vec3> segments = body.getEntities();
        if (segments == null || segments.size() < 2) {
            return;
        }

        float hurtTime = (float) type.hurtTime - partial;
        float flash = hurtTime > 0.0F ? Math.min(hurtTime / 10.0F, 1.0F) * 0.5F : 0.0F;
        float gb = Mth.lerp(flash, 1.0F, 0.2F);

        boolean potato = FibHeresyConfig.SPEC.isLoaded() && FibHeresyConfig.MATRIARCH_POTATO_MODE.get();
        int step = potato ? 2 : 1;

        // Pass 1: Tip segment (index 0 -> 1)
        Vec3 p0 = segments.get(0);
        Vec3 p1 = segments.get(1);
        if (p0 != null && p1 != null) {
            VertexConsumer tipConsumer = buffer.getBuffer(RenderType.entityCutoutNoCull(TENTACLE_TIP));
            this.fibHeresy$drawSegment(stack, tipConsumer, this.tendrilEndModel, p0, p1, light, gb);
        }

        // Pass 2: All remaining body segments batched into a single VertexConsumer lookup
        int count = segments.size();
        if (count <= 2) {
            return;
        }
        VertexConsumer bodyConsumer = buffer.getBuffer(RenderType.entityCutoutNoCull(TENTACLE));
        int prevIdx = 1;
        while (prevIdx < count - 1) {
            int nextIdx = Math.min(prevIdx + step, count - 1);
            Vec3 from = segments.get(prevIdx);
            Vec3 to = segments.get(nextIdx);
            if (from != null && to != null) {
                this.fibHeresy$drawSegment(stack, bodyConsumer, this.tendrilModel, from, to, light, gb);
            }
            prevIdx = nextIdx;
        }
    }

    @Unique
    private void fibHeresy$drawSegment(
            PoseStack stack,
            VertexConsumer consumer,
            EntityModel<Type> model,
            Vec3 from,
            Vec3 to,
            int light,
            float gb
    ) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double lenSq = dx * dx + dy * dy + dz * dz;
        if (lenSq <= 1.0E-8D) {
            return;
        }
        float length = (float) Math.sqrt(lenSq);
        float invLen = 1.0F / length;
        float yaw = (float) Math.atan2(dx * invLen, dz * invLen);
        float pitch = (float) (-Math.asin(Mth.clamp((float) (dy * invLen), -1.0F, 1.0F)));

        stack.pushPose();
        stack.translate(from.x, from.y, from.z);
        stack.mulPose(Axis.YP.rotation(yaw));
        stack.mulPose(Axis.XP.rotation(pitch));
        stack.mulPose(Axis.XP.rotationDegrees(90.0F));
        stack.translate(0.0F, -length * 0.5F, 0.0F);
        model.renderToBuffer(stack, consumer, light, OverlayTexture.NO_OVERLAY, 1.0F, gb, gb, 1.0F);
        stack.popPose();
    }
}
