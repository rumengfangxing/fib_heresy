package com.fib_heresy.client;

import com.fib_heresy.mixin.ModelPartAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lossless static {@link ModelPart} subtree flattener designed specifically for
 * {@code AcceleratedRendering} + {@code ImmediatelyFast} + {@code Oculus} pipelines.
 * <p>
 * Spore's Matriarch &amp; Cradle models contain thousands of deeply nested static decorative
 * {@link ModelPart} bones (e.g. {@code MatriarchBase} has 717 parts with 0 animated bones;
 * {@code CoolingTentacle} has 13 parts drawn 337 times/frame). Even with GPU accelerators like
 * AcceleratedRendering, Minecraft still walks every {@code ModelPart} on the CPU and submits
 * one {@code doRender} instance per bone.
 * <p>
 * This flattener walks each model ONCE at renderer init, keeps the root and every animated bone
 * (plus their ancestor chains) intact, and bakes every static child subtree's {@code Cube}
 * geometry directly into its nearest kept ancestor's local coordinate space. The resulting
 * model is 100% pixel-identical to vanilla Spore and still renders through standard
 * {@code MultiBufferSource} so AcceleratedRendering caches each flattened bone as a single GPU mesh.
 */
public final class StaticModelFlattener {
    private static final Logger LOGGER = LoggerFactory.getLogger("fib_heresy/ModelFlattener");

    private static boolean reflectionInit = false;
    private static boolean reflectionAvailable = false;
    private static Field cubePolygonsField;
    private static Field polygonVerticesField;
    private static Field polygonNormalField;
    private static Field vertexPosField;
    private static Field embeddiumSimpleCuboidField;
    private static int clearedSimpleCuboidCount = 0;

    private StaticModelFlattener() {}

    private static void ensureReflection() {
        if (reflectionInit) {
            return;
        }
        reflectionInit = true;
        try {
            Class<?> polygonClass = Class.forName("net.minecraft.client.model.geom.ModelPart$Polygon");
            Class<?> vertexClass = Class.forName("net.minecraft.client.model.geom.ModelPart$Vertex");
            cubePolygonsField = findFieldWithFallback(ModelPart.Cube.class, "f_104341_", "polygons");
            polygonVerticesField = findFieldWithFallback(polygonClass, "f_104359_", "vertices");
            polygonNormalField = findFieldWithFallback(polygonClass, "f_104360_", "normal");
            vertexPosField = findFieldWithFallback(vertexClass, "f_104371_", "pos");
            embeddiumSimpleCuboidField = findEmbeddiumSimpleCuboidField();
            reflectionAvailable = true;
        } catch (Throwable t) {
            LOGGER.warn("Failed to initialize ModelPart reflection; static model flattening disabled.", t);
            reflectionAvailable = false;
        }
    }

    private static Field findEmbeddiumSimpleCuboidField() {
        for (Field f : ModelPart.Cube.class.getDeclaredFields()) {
            String name = f.getName();
            if (name.contains("simpleCuboid") || name.equals("embeddium$simpleCuboid")) {
                try {
                    f.setAccessible(true);
                    LOGGER.info("Detected Emberbium/Embeddium ModelPart.Cube field '{}' — will clear on baked cubes to prevent fallback explosion.", name);
                    return f;
                } catch (Throwable t) {
                    LOGGER.warn("Found '{}' on ModelPart.Cube but could not setAccessible.", name, t);
                }
            }
        }
        return null;
    }

    private static Field findFieldWithFallback(Class<?> clazz, String srgName, String mojmapName) throws NoSuchFieldException {
        try {
            Field f = ObfuscationReflectionHelper.findField(clazz, srgName);
            f.setAccessible(true);
            return f;
        } catch (Throwable ignored) {
            Field f = clazz.getDeclaredField(mojmapName);
            f.setAccessible(true);
            return f;
        }
    }

    /**
     * Collects {@link ModelPart} field instances by field name on {@code modelInstance} (walking superclasses).
     */
    public static Set<ModelPart> collectFieldsByName(Object modelInstance, String... fieldNames) {
        Set<ModelPart> result = Collections.newSetFromMap(new IdentityHashMap<>());
        if (modelInstance == null || fieldNames == null || fieldNames.length == 0) {
            return result;
        }
        for (String name : fieldNames) {
            ModelPart part = getModelPartField(modelInstance, name);
            if (part != null) {
                result.add(part);
            }
        }
        return result;
    }

    public static ModelPart getModelPartField(Object modelInstance, String fieldName) {
        if (modelInstance == null || fieldName == null) {
            return null;
        }
        Class<?> cls = modelInstance.getClass();
        while (cls != null && cls != Object.class) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                if (ModelPart.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return (ModelPart) f.get(modelInstance);
                }
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    /**
     * Flattens all static subtrees under {@code root}, preserving {@code root}, every bone in
     * {@code animatedParts}, and every ancestor of an animated bone.
     *
     * @return {@code int[]{partsBefore, partsAfter}} for diagnostic logging.
     */
    public static int[] flatten(ModelPart root, Set<ModelPart> animatedParts) {
        if (root == null) {
            return new int[]{0, 0};
        }
        ensureReflection();
        int before = countParts(root);
        if (!reflectionAvailable) {
            return new int[]{before, before};
        }

        Set<ModelPart> keptParts = Collections.newSetFromMap(new IdentityHashMap<>());
        keptParts.add(root);
        markKeptAncestors(root, animatedParts, keptParts);

        // Guard against double-transforming Vector3f instances shared across adjacent Cube faces
        Set<Vector3f> transformedPositions = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Vector3f> transformedNormals = Collections.newSetFromMap(new IdentityHashMap<>());

        try {
            flattenKeptNode(root, keptParts, transformedPositions, transformedNormals);
        } catch (Throwable t) {
            LOGGER.warn("Error while flattening ModelPart tree; leaving remaining nodes untouched.", t);
        }
        int after = countParts(root);
        return new int[]{before, after};
    }

    private static boolean markKeptAncestors(ModelPart node, Set<ModelPart> animatedParts, Set<ModelPart> keptParts) {
        boolean mustKeep = animatedParts.contains(node) || keptParts.contains(node);
        Map<String, ModelPart> children = ((ModelPartAccessor) (Object) node).fibHeresy$getChildren();
        for (ModelPart child : children.values()) {
            if (markKeptAncestors(child, animatedParts, keptParts)) {
                mustKeep = true;
            }
        }
        if (mustKeep) {
            keptParts.add(node);
        }
        return mustKeep;
    }

    private static void flattenKeptNode(
            ModelPart kept,
            Set<ModelPart> keptParts,
            Set<Vector3f> transformedPositions,
            Set<Vector3f> transformedNormals
    ) throws IllegalAccessException {
        ModelPartAccessor acc = (ModelPartAccessor) (Object) kept;
        List<ModelPart.Cube> mergedCubes = new ArrayList<>(acc.fibHeresy$getCubes());
        Map<String, ModelPart> keptChildren = new HashMap<>();

        for (Map.Entry<String, ModelPart> entry : acc.fibHeresy$getChildren().entrySet()) {
            ModelPart child = entry.getValue();
            if (keptParts.contains(child)) {
                keptChildren.put(entry.getKey(), child);
                flattenKeptNode(child, keptParts, transformedPositions, transformedNormals);
            } else {
                PoseStack localPose = new PoseStack();
                bakeStaticSubtree(child, localPose, mergedCubes, transformedPositions, transformedNormals);
            }
        }

        acc.fibHeresy$setCubes(List.copyOf(mergedCubes));
        acc.fibHeresy$setChildren(Map.copyOf(keptChildren));
    }

    private static void bakeStaticSubtree(
            ModelPart part,
            PoseStack poseStack,
            List<ModelPart.Cube> outCubes,
            Set<Vector3f> transformedPositions,
            Set<Vector3f> transformedNormals
    ) throws IllegalAccessException {
        if (!part.visible) {
            return;
        }
        poseStack.pushPose();
        part.translateAndRotate(poseStack);

        ModelPartAccessor acc = (ModelPartAccessor) (Object) part;
        if (!part.skipDraw) {
            PoseStack.Pose pose = poseStack.last();
            Matrix4f mat = pose.pose();
            Matrix3f normMat = pose.normal();
            boolean flipWinding = mat.determinant() < 0.0F;

            for (ModelPart.Cube cube : acc.fibHeresy$getCubes()) {
                Object[] polygons = (Object[]) cubePolygonsField.get(cube);
                if (polygons != null) {
                    for (Object poly : polygons) {
                        Object[] vertices = (Object[]) polygonVerticesField.get(poly);
                        if (vertices != null) {
                            for (Object vertex : vertices) {
                                Vector3f pos = (Vector3f) vertexPosField.get(vertex);
                                if (pos != null && transformedPositions.add(pos)) {
                                    pos.div(16.0F);
                                    mat.transformPosition(pos);
                                    pos.mul(16.0F);
                                }
                            }
                            if (flipWinding && vertices.length > 1) {
                                for (int i = 0, j = vertices.length - 1; i < j; i++, j--) {
                                    Object tmp = vertices[i];
                                    vertices[i] = vertices[j];
                                    vertices[j] = tmp;
                                }
                            }
                        }
                        Vector3f normal = (Vector3f) polygonNormalField.get(poly);
                        if (normal != null && transformedNormals.add(normal)) {
                            normMat.transform(normal);
                            if (normal.lengthSquared() > 1.0E-8F) {
                                normal.normalize();
                            }
                        }
                    }
                }
                if (embeddiumSimpleCuboidField != null) {
                    // Emberbium/Embeddium's fast_render ModelPartMixin reads embeddium$simpleCuboid
                    // (cached at Cube.<init> in pre-flattened local space) instead of cube.polygons
                    // whenever AcceleratedRendering falls back to vanilla/Sodium rendering.
                    // Clearing it forces Emberbium to call cube.compile(), which renders our exact
                    // transformed polygons with zero visual corruption.
                    embeddiumSimpleCuboidField.set(cube, null);
                    clearedSimpleCuboidCount++;
                }
                outCubes.add(cube);
            }
        }

        for (ModelPart child : acc.fibHeresy$getChildren().values()) {
            bakeStaticSubtree(child, poseStack, outCubes, transformedPositions, transformedNormals);
        }

        poseStack.popPose();
    }

    public static int getClearedSimpleCuboidCount() {
        return clearedSimpleCuboidCount;
    }

    public static int countParts(ModelPart root) {
        if (root == null) {
            return 0;
        }
        int total = 1;
        for (ModelPart child : ((ModelPartAccessor) (Object) root).fibHeresy$getChildren().values()) {
            total += countParts(child);
        }
        return total;
    }
}
