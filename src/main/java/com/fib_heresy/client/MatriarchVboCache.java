package com.fib_heresy.client;

import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import org.joml.Matrix4f;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Per-Matriarch GPU {@link VertexBuffer} (VBO) cache that eliminates per-frame CPU
 * {@code ModelPart} tree recursion and {@code BufferBuilder} vertex transformation.
 *
 * <ul>
 *   <li>Static {@code MatriarchBase} (717 parts / 634 cubes) is baked once and only re-uploaded
 *       when {@code packedLight} or {@code yBodyRot} changes.</li>
 *   <li>Animated body segments, face, and all 12 cooling tendrils are re-baked at tick rate
 *       (20 Hz by default, matching Spore's IK tick rate with 100% native smoothness) instead of
 *       60&ndash;300 times per second on the render thread.</li>
 *   <li>Automatically yields to standard {@code MultiBufferSource} rendering whenever an
 *       Iris/Oculus shader pack is active.</li>
 * </ul>
 */
public final class MatriarchVboCache {

    private static final long STALE_TTL_NANOS = 5_000_000_000L;
    private static final Matrix4f IDENTITY_MAT = new Matrix4f();

    private static final Map<Integer, Entry> CACHE = new HashMap<>();
    private static long lastPruneNanos = 0L;

    // Reusable render-thread BufferBuilders (zero per-bake direct-buffer allocation)
    private static final BufferBuilder BASE_BB = new BufferBuilder(1 << 18);
    private static final BufferBuilder MIDDLE_BB = new BufferBuilder(1 << 20);
    private static final BufferBuilder FACE_BB = new BufferBuilder(1 << 18);
    private static final BufferBuilder COOLING_BB = new BufferBuilder(1 << 20);

    // Optional Iris/Oculus shader-pack & GPU entity-batcher checks (cached, zero hard dependency)
    private static boolean irisChecked = false;
    private static Object irisApiInstance = null;
    private static Method irisIsShaderInUse = null;
    private static boolean batcherChecked = false;
    private static boolean externalEntityBatcherPresent = false;

    private MatriarchVboCache() {
    }

    /**
     * Returns true when a GPU entity rendering accelerator (AcceleratedRendering or ImmediatelyFast)
     * is installed. Bypassing {@code MultiBufferSource} with raw {@code BufferBuilder} VBO uploads
     * disables GPU compute/batching acceleration and causes a net FPS regression.
     */
    public static boolean isExternalEntityBatcherPresent() {
        if (!batcherChecked) {
            batcherChecked = true;
            try {
                ModList mods = ModList.get();
                externalEntityBatcherPresent = mods.isLoaded("acceleratedrendering")
                        || mods.isLoaded("immediatelyfast");
            } catch (Throwable ignored) {
                externalEntityBatcherPresent = false;
            }
        }
        return externalEntityBatcherPresent;
    }

    public static boolean isShaderPackActive() {
        if (!irisChecked) {
            irisChecked = true;
            try {
                Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Method getInstance = apiClass.getMethod("getInstance");
                irisApiInstance = getInstance.invoke(null);
                irisIsShaderInUse = apiClass.getMethod("isShaderPackInUse");
            } catch (Throwable ignored) {
                irisApiInstance = null;
                irisIsShaderInUse = null;
            }
        }
        if (irisApiInstance != null && irisIsShaderInUse != null) {
            try {
                return Boolean.TRUE.equals(irisIsShaderInUse.invoke(irisApiInstance));
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    public static Entry getOrCreate(Matriarch entity) {
        long now = System.nanoTime();
        if (now - lastPruneNanos > 2_000_000_000L) {
            lastPruneNanos = now;
            Iterator<Map.Entry<Integer, Entry>> it = CACHE.entrySet().iterator();
            while (it.hasNext()) {
                Entry e = it.next().getValue();
                if (now - e.lastUsedNanos > STALE_TTL_NANOS) {
                    e.close();
                    it.remove();
                }
            }
        }
        Entry entry = CACHE.computeIfAbsent(entity.getId(), id -> new Entry());
        entry.lastUsedNanos = now;
        return entry;
    }

    public static BufferBuilder beginBaseBuilder() {
        if (BASE_BB.building()) {
            BASE_BB.discard();
        }
        BASE_BB.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        return BASE_BB;
    }

    public static BufferBuilder beginMiddleBuilder() {
        if (MIDDLE_BB.building()) {
            MIDDLE_BB.discard();
        }
        MIDDLE_BB.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        return MIDDLE_BB;
    }

    public static BufferBuilder beginFaceBuilder() {
        if (FACE_BB.building()) {
            FACE_BB.discard();
        }
        FACE_BB.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        return FACE_BB;
    }

    public static BufferBuilder beginCoolingBuilder() {
        if (COOLING_BB.building()) {
            COOLING_BB.discard();
        }
        COOLING_BB.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        return COOLING_BB;
    }

    public static void upload(VertexBuffer target, BufferBuilder bb, boolean[] hasDataFlag) {
        BufferBuilder.RenderedBuffer rendered = bb.end();
        if (rendered.drawState().vertexCount() > 0) {
            target.bind();
            target.upload(rendered);
            VertexBuffer.unbind();
            hasDataFlag[0] = true;
        } else {
            rendered.release();
            hasDataFlag[0] = false;
        }
    }

    public static void drawAll(
            Entry entry,
            PoseStack stack,
            float r,
            float g,
            float b,
            ResourceLocation baseTex,
            ResourceLocation middleTex,
            ResourceLocation faceTex,
            ResourceLocation coolingTex
    ) {
        Matrix4f savedView = new Matrix4f(RenderSystem.getModelViewMatrix());
        Matrix4f modelView = new Matrix4f(savedView).mul(stack.last().pose());
        Matrix4f projection = RenderSystem.getProjectionMatrix();

        // Baked normals are in world space; align diffuse light directions to world space
        // so (Normal . LightDir) matches vanilla view-space shading, then restore the real
        // camera view matrix (NOT entity-translated stack.last().pose()).
        Lighting.setupLevel(IDENTITY_MAT);
        try {
            drawOne(entry.baseVbo, entry.hasBase[0], baseTex, modelView, projection, r, g, b);
            drawOne(entry.middleVbo, entry.hasMiddle[0], middleTex, modelView, projection, r, g, b);
            drawOne(entry.faceVbo, entry.hasFace[0], faceTex, modelView, projection, r, g, b);
            drawOne(entry.coolingVbo, entry.hasCooling[0], coolingTex, modelView, projection, r, g, b);
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            Lighting.setupLevel(savedView);
        }
    }

    private static void drawOne(
            VertexBuffer vbo,
            boolean hasData,
            ResourceLocation texture,
            Matrix4f modelView,
            Matrix4f projection,
            float r,
            float g,
            float b
    ) {
        if (!hasData || vbo == null || vbo.isInvalid()) {
            return;
        }
        RenderType rt = RenderType.entityCutoutNoCull(texture);
        rt.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        if (shader != null) {
            RenderSystem.setShaderColor(r, g, b, 1.0F);
            vbo.bind();
            vbo.drawWithShader(modelView, projection, shader);
            VertexBuffer.unbind();
        }
        rt.clearRenderState();
    }

    public static final class Entry {
        public final VertexBuffer baseVbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
        public final VertexBuffer middleVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        public final VertexBuffer faceVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        public final VertexBuffer coolingVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);

        public final boolean[] hasBase = new boolean[1];
        public final boolean[] hasMiddle = new boolean[1];
        public final boolean[] hasFace = new boolean[1];
        public final boolean[] hasCooling = new boolean[1];

        public int lastBaseLight = Integer.MIN_VALUE;
        public float lastBaseRot = Float.NaN;

        public int lastAnimTick = Integer.MIN_VALUE;
        public int lastAnimLight = Integer.MIN_VALUE;
        public int lastStride = -1;

        public long lastUsedNanos = 0L;

        public void close() {
            baseVbo.close();
            middleVbo.close();
            faceVbo.close();
            coolingVbo.close();
        }
    }
}
