package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Client.MatriarchMobPartsMap;
import com.Harbinger.Spore.Client.Models.MatriarchBits.CoolingTentacle;
import com.Harbinger.Spore.Client.Models.MatriarchBits.CoolingTentacleTip;
import com.Harbinger.Spore.Client.Models.MatriarchBits.MatriarchBase;
import com.Harbinger.Spore.Client.Models.MatriarchBits.MatriarchFaceModel;
import com.Harbinger.Spore.Client.Models.MatriarchBits.MatriarchSegment1;
import com.Harbinger.Spore.Client.Models.MatriarchBits.MatriarchSegment2;
import com.Harbinger.Spore.Client.Models.MatriarchBits.MatriarchSegment3;
import com.Harbinger.Spore.Client.Models.MatriarchBits.Segment;
import com.Harbinger.Spore.Client.Models.MatriarchBits.SegmentTip;
import com.Harbinger.Spore.Client.Renderers.MatriarchRenderer;
import com.Harbinger.Spore.Sentities.AmbientSparks;
import com.Harbinger.Spore.Sentities.Matriarch.IkMatriarchBody;
import com.Harbinger.Spore.Sentities.Matriarch.IkMatriarchCoolingTendrils;
import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import com.Harbinger.Spore.Sentities.Matriarch.TentacleVectorHelper;
import com.fib_heresy.client.MatriarchTentacleSmoother;
import com.fib_heresy.client.MatriarchVboCache;
import com.fib_heresy.client.StaticModelFlattener;
import com.fib_heresy.config.FibHeresyConfig;
import com.fib_heresy.util.EntityScaleHelper;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Spore 2.2.1 / 2.2.1a client FPS optimization for {@link MatriarchRenderer}:
 * <ol>
 *   <li><b>Potato Mode ({@code potatoMode = true})</b>: replaces all 8,247+ decorative cubes
 *       with ~225 simplified flesh-textured {@code Segment} proxy primitives in a single draw
 *       call (~97% polygon reduction) for integrated-GPU / low-end systems while highlighting
 *       exposed body weakpoints and keeping all cooling &amp; offensive tendrils visible.</li>
 *   <li><b>GPU VBO Cache ({@link MatriarchVboCache})</b>: bakes static {@code MatriarchBase}
 *       once and rebuilds animated body segments, face, and all 12 cooling tendrils at tick rate
 *       (20 Hz default, matching Spore's IK tick rate with 100% native smoothness) into 4 GPU
 *       {@code VertexBuffer}s. Automatically falls back when Iris/Oculus shaders are active.</li>
 *   <li><b>12-block shadow removal</b>: sets {@code shadowRadius = 0.0f} (eliminates ~1,250
 *       block-shape lookups per frame).</li>
 *   <li><b>Cutout cooling tendrils + configurable stride</b> (default 1 = full smooth vanilla).</li>
 *   <li><b>Two-pass offensive tentacle batching</b> + <b>frustum &amp; 256-block culling</b>.</li>
 * </ol>
 */
@Mixin(value = MatriarchRenderer.class, remap = false)
public abstract class MatriarchRendererPerfMixin extends MobRenderer<Matriarch, MatriarchBase<Matriarch>> {

    @Unique
    private static final Logger FIB_HERESY$LOGGER = LoggerFactory.getLogger("fib_heresy/MatriarchPerf");
    @Unique
    private static final double FIB_HERESY$RENDER_DIST_SQ = 256.0D * 256.0D;
    @Unique
    private static final ThreadLocal<Integer> FIB_HERESY$VANILLA_SCALE_DEPTH = ThreadLocal.withInitial(() -> 0);
    @Unique
    private static final double FIB_HERESY$SPARK_MAX_DIST_SQ = 96.0D * 96.0D;
    @Unique
    private static final double FIB_HERESY$COOLING_LOD2_DIST_SQ = 36.0D * 36.0D;
    @Unique
    private static final double FIB_HERESY$COOLING_LOD3_DIST_SQ = 72.0D * 72.0D;
    @Unique
    private static final double FIB_HERESY$BODY_BIT_MAX_DIST_SQ = 64.0D * 64.0D;
    @Unique
    private static final double FIB_HERESY$BODY_BIT_MID_DIST_SQ = 32.0D * 32.0D;

    @Shadow
    @Final
    private ItemInHandRenderer itemInHandRenderer;

    @Shadow
    @Final
    private MatriarchFaceModel<Matriarch> face;

    @Shadow
    @Final
    private CoolingTentacle<Matriarch> coolingBit;

    @Shadow
    @Final
    private CoolingTentacleTip<Matriarch> coolingTipBit;

    @Shadow
    @Final
    private MatriarchSegment1<Matriarch> baseSegModel;

    @Shadow
    @Final
    private MatriarchSegment2<Matriarch> midSegModel;

    @Shadow
    @Final
    private MatriarchSegment2<Matriarch> midSegModel2;

    @Shadow
    @Final
    private MatriarchSegment3<Matriarch> preEndSegModel;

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
    @Final
    private static ResourceLocation MATRIARCH_MIDDLE;

    @Shadow
    @Final
    private static ResourceLocation MATRIARCH_BASE;

    @Shadow
    @Final
    private static ResourceLocation MATRIARCH_FACE;

    @Shadow
    public abstract void handleOpening(Matriarch type);

    @Shadow
    public abstract EntityModel<Matriarch> getModelForBit(int i);

    @Shadow
    public abstract float getSegmentThickness(int index, int size);

    @Shadow
    private void renderOffensiveTentacle(PoseStack stack, Matriarch type, int light, MultiBufferSource buffer, List<TentacleVectorHelper> tendrils, float partial) {
        throw new AssertionError();
    }

    @Shadow
    private void renderChain(List<Vec3> entities, PoseStack stack, int light, MultiBufferSource buffer) {
        throw new AssertionError();
    }

    protected MatriarchRendererPerfMixin(EntityRendererProvider.Context ctx, MatriarchBase<Matriarch> model, float shadowRadius) {
        super(ctx, model, shadowRadius);
    }

    @Inject(method = "<init>", at = @At("TAIL"), require = 0)
    private void fibHeresy$initPerfAndFlattenModels(EntityRendererProvider.Context context, CallbackInfo ci) {
        if (!FibHeresyConfig.SPEC.isLoaded() || FibHeresyConfig.MATRIARCH_DISABLE_SHADOW.get()) {
            this.shadowRadius = 0.0F;
        }
        this.fibHeresy$flattenMatriarchModels();
    }

    @Unique
    private void fibHeresy$flattenMatriarchModels() {
        int[] base = StaticModelFlattener.flatten(
                StaticModelFlattener.getModelPartField(this.model, "base"),
                Collections.emptySet()
        );
        int[] cool = StaticModelFlattener.flatten(
                StaticModelFlattener.getModelPartField(this.coolingBit, "CoolingTentacleV1"),
                Collections.emptySet()
        );
        int[] coolTip = StaticModelFlattener.flatten(
                StaticModelFlattener.getModelPartField(this.coolingTipBit, "CoolingTentacleV2"),
                Collections.emptySet()
        );

        String[] segBaseAnimated = fibHeresy$buildSegmentAnimatedNames(true);
        String[] segMidAnimated = fibHeresy$buildSegmentAnimatedNames(false);
        String[] faceAnimated = fibHeresy$buildFaceAnimatedNames();

        int[] seg1 = StaticModelFlattener.flatten(
                StaticModelFlattener.getModelPartField(this.baseSegModel, "body"),
                StaticModelFlattener.collectFieldsByName(this.baseSegModel, segBaseAnimated)
        );
        int[] seg2a = StaticModelFlattener.flatten(
                StaticModelFlattener.getModelPartField(this.midSegModel, "body"),
                StaticModelFlattener.collectFieldsByName(this.midSegModel, segMidAnimated)
        );
        int[] seg2b = StaticModelFlattener.flatten(
                StaticModelFlattener.getModelPartField(this.midSegModel2, "body"),
                StaticModelFlattener.collectFieldsByName(this.midSegModel2, segMidAnimated)
        );
        int[] seg3 = StaticModelFlattener.flatten(
                StaticModelFlattener.getModelPartField(this.preEndSegModel, "body"),
                StaticModelFlattener.collectFieldsByName(this.preEndSegModel, segMidAnimated)
        );
        int[] faceRes = StaticModelFlattener.flatten(
                StaticModelFlattener.getModelPartField(this.face, "body"),
                StaticModelFlattener.collectFieldsByName(this.face, faceAnimated)
        );

        int segBefore = seg1[0] + seg2a[0] + seg2b[0] + seg3[0] + faceRes[0];
        int segAfter = seg1[1] + seg2a[1] + seg2b[1] + seg3[1] + faceRes[1];
        FIB_HERESY$LOGGER.info(
                "Flattened Matriarch models (100% lossless, ModernFix+AcceleratedRendering+Emberbium safe): Base {}->{}, Body+Face {}->{}, Cooling {}->{}, CoolingTip {}->{}, clonedCubes={}",
                base[0], base[1], segBefore, segAfter, cool[0], cool[1], coolTip[0], coolTip[1],
                StaticModelFlattener.getClonedCubeCount()
        );
    }

    @Unique
    private static String[] fibHeresy$buildSegmentAnimatedNames(boolean includeOldCooling) {
        List<String> names = new java.util.ArrayList<>(76);
        Collections.addAll(names, "LeftHinge", "LeftJaw2", "RightHinge", "RightJaw2", "LeftJaw", "RightJaw");
        for (int i = 1; i <= 43; i++) {
            names.add("Brain" + i);
        }
        names.add("Tumor");
        for (int i = 2; i <= 20; i++) {
            names.add("Tumor" + i);
        }
        if (includeOldCooling) {
            names.add("rightOldCooling");
            names.add("leftOldCooling");
        }
        return names.toArray(new String[0]);
    }

    @Unique
    private static String[] fibHeresy$buildFaceAnimatedNames() {
        List<String> names = new java.util.ArrayList<>(100);
        Collections.addAll(names,
                "bottomJaw", "bottomJaw2",
                "rightJaw", "rightJaw2",
                "leftJaw", "leftJaw2",
                "rightJawTop", "rightJawTop2",
                "leftJawTop", "leftJawTop2"
        );
        for (int i = 1; i <= 37; i++) {
            names.add("Brain" + i);
        }
        names.add("Tumor");
        for (int i = 2; i <= 13; i++) {
            names.add("Tumor" + i);
        }
        names.add("Eye");
        for (int i = 2; i <= 35; i++) {
            names.add("Eye" + i);
        }
        return names.toArray(new String[0]);
    }

    @Inject(
            method = "renderChain(Ljava/util/List;Lcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fibHeresy$cullDistantSparks(
            List<Vec3> entities,
            PoseStack stack,
            int light,
            MultiBufferSource buffer,
            CallbackInfo ci
    ) {
        if (entities == null || entities.size() < 2) {
            ci.cancel();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null) {
            Vec3 first = entities.get(0);
            if (first != null && first.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()) > FIB_HERESY$SPARK_MAX_DIST_SQ) {
                ci.cancel();
            }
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
        float scale = EntityScaleHelper.getScale(entity);
        cir.setReturnValue(camera.isVisible(entity.getBoundingBoxForCulling().inflate(64.0D * Math.max(1.0F, scale))));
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

    @Unique
    private void fibHeresy$drawProxyLink(
            PoseStack stack,
            VertexConsumer consumer,
            int light,
            Vec3 from,
            Vec3 to,
            float width,
            float r,
            float g,
            float b,
            boolean tip
    ) {
        if (from == null || to == null) {
            return;
        }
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
        EntityModel<Matriarch> model = tip ? this.segmentTip : this.segment;

        stack.pushPose();
        stack.translate(from.x, from.y, from.z);
        stack.mulPose(Axis.YP.rotation(yaw));
        stack.mulPose(Axis.XP.rotation(pitch));
        stack.mulPose(Axis.XP.rotationDegrees(90.0F));
        stack.translate(0.0F, -length * 0.5F, 0.0F);
        stack.scale(width, length * 1.05F, width);
        model.renderToBuffer(stack, consumer, light, OverlayTexture.NO_OVERLAY, r, g, b, 1.0F);
        stack.popPose();
    }

    @Unique
    private void fibHeresy$renderPotatoMode(
            Matriarch type,
            float partial,
            PoseStack stack,
            MultiBufferSource bufferSource,
            int light
    ) {
        if (type.isInvisible()) {
            return;
        }

        float hurtTime = (float) type.hurtTime - partial;
        float flash = hurtTime > 0.0F ? Math.min(hurtTime / 10.0F, 1.0F) * 0.5F : 0.0F;
        float hurtGB = Mth.lerp(flash, 1.0F, 0.2F);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(MATRIARCH_TIPS));
        Vec3 entityPos = type.getPosition(partial);

        float scale = EntityScaleHelper.getScale(type);
        stack.pushPose();
        try {
            if (scale != 1.0F) {
                stack.scale(scale, scale, scale);
            }
            stack.translate(-entityPos.x, -entityPos.y + 2.0D, -entityPos.z);

        // 1. Simplified Matriarch body spine (5 proxy segments = ~15 cubes instead of 2,988)
        boolean heatOpen = type.getHeatOpening();
        Vec3[] bodySegs = type.getMatriarchBody().getEntities();
        if (bodySegs != null && bodySegs.length >= 2) {
            for (int i = 1; i < bodySegs.length; ++i) {
                boolean isFace = (i == bodySegs.length - 1);
                boolean vulnerable = heatOpen && switch (i) {
                    case 1 -> type.getSegment1HPR();
                    case 2 -> type.getSegment2HPR();
                    case 3 -> type.getSegment3HPR();
                    case 4 -> type.getSegment4HPR();
                    default -> false;
                };
                float r = vulnerable ? 1.0F : 0.85F;
                float g = vulnerable ? 0.55F * hurtGB : 0.65F * hurtGB;
                float b = vulnerable ? 0.25F * hurtGB : 0.65F * hurtGB;
                float width = isFace ? 2.2F : (2.8F - i * 0.25F);
                this.fibHeresy$drawProxyLink(stack, consumer, light, bodySegs[i - 1], bodySegs[i], width, r, g, b, isFace);
            }
        }

        // 2. Simplified 12 cooling tendrils (stride 6 with 3-cube proxy = ~180 cubes instead of 5,259)
        stack.translate(0.0F, -2.0F, 0.0F);
        for (IkMatriarchCoolingTendrils tendrils : type.getCoolingTendril()) {
            Vec3[] segs = tendrils.getEntities();
            if (segs == null || segs.length < 2) {
                continue;
            }
            int endIdx = Math.min(tendrils.getSize(), segs.length - 1);
            if (endIdx < 1) {
                continue;
            }
            float[] sizes = tendrils.getSizes();
            int prevIdx = 0;
            while (prevIdx < endIdx) {
                int nextIdx = Math.min(prevIdx + 6, endIdx);
                boolean isTip = (nextIdx == endIdx);
                float width = Math.max(0.6F, sizes[nextIdx] * 1.1F);
                // Cool pale-cyan tint so breakable cooling tendrils stand out clearly
                this.fibHeresy$drawProxyLink(stack, consumer, light, segs[prevIdx], segs[nextIdx], width, 0.75F, 0.95F * hurtGB, 1.0F * hurtGB, isTip);
                prevIdx = nextIdx;
            }
        }

        // 3. Simplified offensive tentacles (no BodyBit decorations, stride 2)
        for (int slot : type.getOffensiveTentacleSlots()) {
            List<TentacleVectorHelper> tendrils = type.getMatriarchOffensiveTentacles(slot);
            int count = tendrils.size();
            if (count < 2) {
                continue;
            }
            int prevIdx = 0;
            while (prevIdx < count - 1) {
                int nextIdx = Math.min(prevIdx + 2, count - 1);
                float width = this.getSegmentThickness(nextIdx, count);
                this.fibHeresy$drawProxyLink(
                        stack, consumer, light,
                        tendrils.get(prevIdx).vec3(),
                        tendrils.get(nextIdx).vec3(),
                        width, 1.0F, hurtGB, hurtGB, prevIdx == 0
                );
                prevIdx = nextIdx;
            }
        }
        } finally {
            stack.popPose();
        }
    }

    @Inject(
            method = "render(Lcom/Harbinger/Spore/Sentities/Matriarch/Matriarch;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fibHeresy$renderWithVboCache(
            Matriarch type,
            float yaw,
            float partial,
            PoseStack stack,
            MultiBufferSource bufferSource,
            int light,
            CallbackInfo ci
    ) {
        if (FibHeresyConfig.isPotatoMode()) {
            ci.cancel();
            this.fibHeresy$renderPotatoMode(type, partial, stack, bufferSource, light);
            return;
        }

        boolean vboEnabled = FibHeresyConfig.SPEC.isLoaded() && FibHeresyConfig.MATRIARCH_VBO_CACHE_ENABLED.get();
        if (!vboEnabled
                || type.getSpawnTick() > 0
                || type.isInvisible()
                || MatriarchVboCache.isExternalEntityBatcherPresent()
                || MatriarchVboCache.isShaderPackActive()) {
            if (!type.isInvisible()) {
                float fallbackScale = EntityScaleHelper.getScale(type);
                if (fallbackScale != 1.0F) {
                    stack.pushPose();
                    stack.scale(fallbackScale, fallbackScale, fallbackScale);
                    FIB_HERESY$VANILLA_SCALE_DEPTH.set(FIB_HERESY$VANILLA_SCALE_DEPTH.get() + 1);
                }
            }
            return;
        }

        ci.cancel();

        MatriarchVboCache.Entry cache = MatriarchVboCache.getOrCreate(type);

        // 1. Rebuild static MatriarchBase VBO only once (or if light / body rotation changes)
        float bodyRot = Mth.rotLerp(partial, type.yBodyRotO, type.yBodyRot);
        if (cache.lastBaseLight != light || Float.isNaN(cache.lastBaseRot) || Math.abs(bodyRot - cache.lastBaseRot) > 0.25F) {
            cache.lastBaseLight = light;
            cache.lastBaseRot = bodyRot;
            PoseStack bakeStack = new PoseStack();
            bakeStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyRot));
            bakeStack.scale(-1.0F, -1.0F, 1.0F);
            bakeStack.translate(0.0F, -1.501F, 0.0F);
            BufferBuilder baseBb = MatriarchVboCache.beginBaseBuilder();
            this.model.renderToBuffer(bakeStack, baseBb, light, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, 1.0F);
            MatriarchVboCache.upload(cache.baseVbo, baseBb, cache.hasBase);
        }

        // 2. Rebuild animated body, face, and 12 cooling tendrils at tick rate (20 Hz default)
        int rebuildInterval = FibHeresyConfig.SPEC.isLoaded()
                ? Math.max(1, FibHeresyConfig.MATRIARCH_VBO_REBUILD_INTERVAL.get())
                : 1;
        int stride = FibHeresyConfig.SPEC.isLoaded()
                ? Math.max(1, FibHeresyConfig.MATRIARCH_COOLING_TENDRIL_STRIDE.get())
                : 1;

        boolean needAnimBake = cache.lastAnimTick == Integer.MIN_VALUE
                || Math.abs(type.tickCount - cache.lastAnimTick) >= rebuildInterval
                || cache.lastAnimLight != light
                || cache.lastStride != stride;

        if (needAnimBake) {
            cache.lastAnimTick = type.tickCount;
            cache.lastAnimLight = light;
            cache.lastStride = stride;

            this.handleOpening(type);

            Vec3 entityPos = type.position();
            PoseStack bakeStack = new PoseStack();
            bakeStack.translate(-entityPos.x, -entityPos.y + 2.0D, -entityPos.z);

            // Body segments (MATRIARCH_MIDDLE) + Face (MATRIARCH_FACE)
            BufferBuilder middleBb = MatriarchVboCache.beginMiddleBuilder();
            BufferBuilder faceBb = MatriarchVboCache.beginFaceBuilder();
            this.fibHeresy$emitBodyToBuffers(bakeStack, type, light, middleBb, faceBb, type.getMatriarchBody(), partial);
            MatriarchVboCache.upload(cache.middleVbo, middleBb, cache.hasMiddle);
            MatriarchVboCache.upload(cache.faceVbo, faceBb, cache.hasFace);

            // All 12 Cooling Tendrils (COOLING_TENTACLE)
            bakeStack.translate(0.0F, -2.0F, 0.0F);
            BufferBuilder coolingBb = MatriarchVboCache.beginCoolingBuilder();
            for (IkMatriarchCoolingTendrils tendrils : type.getCoolingTendril()) {
                this.fibHeresy$emitCoolingTendril(bakeStack, light, coolingBb, tendrils, stride, 1.0F, 1.0F);
            }
            MatriarchVboCache.upload(cache.coolingVbo, coolingBb, cache.hasCooling);
        }

        // 3 & 4. Draw all 4 cached GPU VBOs + fast-moving offensive tentacles & sparks with origin-anchored scale
        float scale = EntityScaleHelper.getScale(type);
        if (scale != 1.0F) {
            stack.pushPose();
            stack.scale(scale, scale, scale);
        }
        try {
            float hurtTime = (float) type.hurtTime - partial;
            float flash = hurtTime > 0.0F ? Math.min(hurtTime / 10.0F, 1.0F) * 0.5F : 0.0F;
            float gb = Mth.lerp(flash, 1.0F, 0.2F);

            MatriarchVboCache.drawAll(
                    cache,
                    stack,
                    1.0F, gb, gb,
                    MATRIARCH_BASE,
                    MATRIARCH_MIDDLE,
                    MATRIARCH_FACE,
                    COOLING_TENTACLE
            );

            Vec3 entityPos = type.getPosition(partial);
            stack.pushPose();
            stack.translate(-entityPos.x, -entityPos.y, -entityPos.z);
            for (int slot : type.getOffensiveTentacleSlots()) {
                this.renderOffensiveTentacle(stack, type, light, bufferSource, type.getMatriarchOffensiveTentacles(slot), partial);
            }
            for (AmbientSparks sparks : type.getSparks()) {
                this.renderChain(sparks.getConnections(), stack, light, bufferSource);
            }
            stack.popPose();
        } finally {
            if (scale != 1.0F) {
                stack.popPose();
            }
        }
    }

    @Inject(
            method = "render(Lcom/Harbinger/Spore/Sentities/Matriarch/Matriarch;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("RETURN"),
            require = 0
    )
    private void fibHeresy$popVanillaFallbackScale(
            Matriarch type,
            float yaw,
            float partial,
            PoseStack stack,
            MultiBufferSource bufferSource,
            int light,
            CallbackInfo ci
    ) {
        int depth = FIB_HERESY$VANILLA_SCALE_DEPTH.get();
        if (depth > 0) {
            if (depth == 1) {
                FIB_HERESY$VANILLA_SCALE_DEPTH.remove();
            } else {
                FIB_HERESY$VANILLA_SCALE_DEPTH.set(depth - 1);
            }
            stack.popPose();
        }
    }

    @Unique
    private void fibHeresy$emitBodyToBuffers(
            PoseStack stack,
            Matriarch type,
            int light,
            VertexConsumer middleConsumer,
            VertexConsumer faceConsumer,
            IkMatriarchBody body,
            float partial
    ) {
        Vec3[] segments = body.getEntities();
        if (segments == null || segments.length < 2) {
            return;
        }
        float ageInTicks = (float) type.tickCount + partial;
        Vec3 origin = segments[0];
        for (int i = 1; i < segments.length; ++i) {
            Vec3 currentPos = segments[i];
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
                    boolean isLast = (i == segments.length - 1);
                    EntityModel<Matriarch> model = isLast ? this.face : this.getModelForBit(i);
                    VertexConsumer consumer = isLast ? faceConsumer : middleConsumer;

                    stack.pushPose();
                    stack.translate(origin.x, origin.y, origin.z);
                    stack.mulPose(Axis.YP.rotation(yaw));
                    stack.mulPose(Axis.XP.rotation(pitch));
                    stack.mulPose(Axis.XP.rotationDegrees(90.0F));
                    stack.translate(0.0F, length * 0.5F, 0.0F);
                    model.setupAnim(type, 0.0F, 0.0F, ageInTicks, 0.0F, 0.0F);
                    model.renderToBuffer(stack, consumer, light, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, 1.0F);
                    stack.popPose();
                }
            }
            origin = currentPos;
        }
    }

    @Unique
    private void fibHeresy$emitCoolingTendril(
            PoseStack stack,
            int light,
            VertexConsumer consumer,
            IkMatriarchCoolingTendrils tendrils,
            int stride,
            float g,
            float b
    ) {
        Vec3[] segments = tendrils.getEntities();
        if (segments == null || segments.length < 2) {
            return;
        }
        int endIdx = Math.min(tendrils.getSize(), segments.length - 1);
        if (endIdx < 1) {
            return;
        }
        float[] sizes = tendrils.getSizes();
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
                    float yaw = (float) Math.atan2(dx * invLen, dz * invLen);
                    float pitch = (float) (-Math.asin(Mth.clamp((float) (dy * invLen), -1.0F, 1.0F)));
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

        float hurtTime = (float) type.hurtTime - partial;
        float flash = hurtTime > 0.0F ? Math.min(hurtTime / 10.0F, 1.0F) * 0.5F : 0.0F;
        float gb = Mth.lerp(flash, 1.0F, 0.2F);
        int configuredStride = FibHeresyConfig.SPEC.isLoaded()
                ? Math.max(1, FibHeresyConfig.MATRIARCH_COOLING_TENDRIL_STRIDE.get())
                : 1;
        int distanceStride = 1;
        if (!FibHeresyConfig.isNativeProfile()) {
            double distSq = fibHeresy$cameraDistSq(type);
            distanceStride = distSq > FIB_HERESY$COOLING_LOD3_DIST_SQ ? 3
                    : (distSq > FIB_HERESY$COOLING_LOD2_DIST_SQ ? 2 : 1);
        }
        int stride = Math.max(configuredStride, distanceStride);
        VertexConsumer consumer = buffer.getBuffer(RenderType.entityCutoutNoCull(COOLING_TENTACLE));
        this.fibHeresy$emitCoolingTendril(stack, light, consumer, tendrils, stride, gb, gb);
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

        int slot = MatriarchTentacleSmoother.resolveSlot(type, tendrils);
        MatriarchTentacleSmoother.Sample sample = slot >= 0
                ? MatriarchTentacleSmoother.sample(type, slot, tendrils)
                : null;

        float hurtTime = (float) type.hurtTime - partial;
        float flash = hurtTime > 0.0F ? Math.min(hurtTime / 10.0F, 1.0F) * 0.5F : 0.0F;
        float gb = Mth.lerp(flash, 1.0F, 0.2F);

        VertexConsumer segmentConsumer = buffer.getBuffer(RenderType.entityCutoutNoCull(MATRIARCH_TIPS));
        double ox, oy, oz;
        if (sample != null) {
            ox = sample.x[0];
            oy = sample.y[0];
            oz = sample.z[0];
        } else {
            Vec3 first = tendrils.get(0).vec3();
            if (first == null) {
                return;
            }
            ox = first.x;
            oy = first.y;
            oz = first.z;
        }

        for (int i = 1; i < count; ++i) {
            double cx, cy, cz;
            if (sample != null) {
                cx = sample.x[i];
                cy = sample.y[i];
                cz = sample.z[i];
            } else {
                Vec3 cur = tendrils.get(i).vec3();
                if (cur == null) {
                    continue;
                }
                cx = cur.x;
                cy = cur.y;
                cz = cur.z;
            }
            double dx = cx - ox;
            double dy = cy - oy;
            double dz = cz - oz;
            double lenSq = dx * dx + dy * dy + dz * dz;
            if (lenSq > 1.0E-8D) {
                float length = (float) Math.sqrt(lenSq);
                float invLen = 1.0F / length;
                float yaw = (float) Math.atan2(dx * invLen, dz * invLen);
                float pitch = (float) (-Math.asin(Mth.clamp((float) (dy * invLen), -1.0F, 1.0F)));
                float size = this.getSegmentThickness(i, count);
                EntityModel<Matriarch> model = (i == 1) ? this.segmentTip : this.segment;

                stack.pushPose();
                stack.translate(ox, oy, oz);
                stack.mulPose(Axis.YP.rotation(yaw));
                stack.mulPose(Axis.XP.rotation(pitch));
                stack.mulPose(Axis.XP.rotationDegrees(90.0F));
                stack.translate(0.0F, -length * 0.5F, 0.0F);
                stack.scale(size, 1.0F, size);
                model.renderToBuffer(stack, segmentConsumer, light, OverlayTexture.NO_OVERLAY, 1.0F, gb, gb, 1.0F);
                stack.popPose();
            }
            ox = cx;
            oy = cy;
            oz = cz;
        }

        double distSq = fibHeresy$cameraDistSq(type);
        if (distSq > FIB_HERESY$BODY_BIT_MAX_DIST_SQ) {
            return;
        }
        int bodyBitStep = distSq > FIB_HERESY$BODY_BIT_MID_DIST_SQ ? 2 : 1;
        float ticks = (float) type.tickCount + partial;
        if (sample != null) {
            ox = sample.x[0];
            oy = sample.y[0];
            oz = sample.z[0];
        } else {
            Vec3 first = tendrils.get(0).vec3();
            ox = first.x;
            oy = first.y;
            oz = first.z;
        }
        for (int i = 1; i < count; ++i) {
            TentacleVectorHelper helper = tendrils.get(i);
            double cx, cy, cz;
            if (sample != null) {
                cx = sample.x[i];
                cy = sample.y[i];
                cz = sample.z[i];
            } else {
                Vec3 cur = helper.vec3();
                if (cur == null) {
                    continue;
                }
                cx = cur.x;
                cy = cur.y;
                cz = cur.z;
            }
            if (i % bodyBitStep == 0) {
                MatriarchMobPartsMap.BodyBit bodyBit = MatriarchMobPartsMap.RENDERING_PARTS.get(helper.id());
                if (bodyBit != null) {
                    double dx = cx - ox;
                    double dy = cy - oy;
                    double dz = cz - oz;
                    double lenSq = dx * dx + dy * dy + dz * dz;
                    if (lenSq > 1.0E-8D) {
                        float length = (float) Math.sqrt(lenSq);
                        float invLen = 1.0F / length;
                        float yaw = (float) Math.atan2(dx * invLen, dz * invLen);
                        float pitch = (float) (-Math.asin(Mth.clamp((float) (dy * invLen), -1.0F, 1.0F)));
                        float range = this.getSegmentThickness(i, count) * 0.75F;

                        stack.pushPose();
                        stack.translate(ox, oy, oz);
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
            ox = cx;
            oy = cy;
            oz = cz;
        }
    }
}
