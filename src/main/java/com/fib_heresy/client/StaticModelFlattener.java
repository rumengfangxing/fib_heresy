package com.fib_heresy.client;

import com.fib_heresy.mixin.ModelPartAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lossless, non-mutating static {@link ModelPart} subtree flattener designed for
 * {@code AcceleratedRendering} + {@code ModernFix} + {@code Emberbium} + {@code Flerovium} + {@code Oculus}.
 * <p>
 * <b>Critical ModernFix safety:</b> ModernFix's {@code compact_entity_models} ({@code CubeDefinitionMixin})
 * deduplicates identical {@link ModelPart.Cube} instances globally across symmetrical bones and across
 * model instances (e.g., {@code MatriarchSegment2} {@code midSegModel} and {@code midSegModel2}).
 * Therefore, this flattener <b>NEVER mutates any original {@code Cube}, {@code Polygon}, {@code Vertex},
 * or {@code Vector3f} in-place</b>. Every baked static cube is allocated as a fresh {@link ModelPart.Cube}
 * with brand-new {@code Polygon}/{@code Vertex}/{@code Vector3f} instances, and any
 * {@code embeddium$simpleCuboid} fast-path cache is cleared <em>only</em> on those newly allocated cubes.
 */
public final class StaticModelFlattener {
    private static final Logger LOGGER = LoggerFactory.getLogger("fib_heresy/ModelFlattener");

    private static boolean reflectionInit = false;
    private static boolean reflectionAvailable = false;

    private static Class<?> polygonClass;
    private static Class<?> vertexClass;
    private static Constructor<?> polygonCtor;
    private static Constructor<?> vertexCtor;

    private static Field cubePolygonsField;
    private static Field polygonVerticesField;
    private static Field polygonNormalField;
    private static Field vertexPosField;
    private static Field vertexUField;
    private static Field vertexVField;
    private static Field embeddiumSimpleCuboidField;
    private static int clonedCubeCount = 0;

    private StaticModelFlattener() {}

    private static void ensureReflection() {
        if (reflectionInit) {
            return;
        }
        reflectionInit = true;
        try {
            polygonClass = Class.forName("net.minecraft.client.model.geom.ModelPart$Polygon");
            vertexClass = Class.forName("net.minecraft.client.model.geom.ModelPart$Vertex");

            Class<?> vertexArrayClass = Array.newInstance(vertexClass, 0).getClass();
            polygonCtor = polygonClass.getDeclaredConstructor(
                    vertexArrayClass,
                    float.class, float.class, float.class, float.class,
                    float.class, float.class,
                    boolean.class,
                    Direction.class
            );
            polygonCtor.setAccessible(true);

            vertexCtor = vertexClass.getDeclaredConstructor(Vector3f.class, float.class, float.class);
            vertexCtor.setAccessible(true);

            cubePolygonsField = findFieldWithFallback(ModelPart.Cube.class, "f_104341_", "polygons");
            polygonVerticesField = findFieldWithFallback(polygonClass, "f_104359_", "vertices");
            polygonNormalField = findFieldWithFallback(polygonClass, "f_104360_", "normal");
            vertexPosField = findFieldWithFallback(vertexClass, "f_104371_", "pos");
            vertexUField = findFieldWithFallback(vertexClass, "f_104372_", "u");
            vertexVField = findFieldWithFallback(vertexClass, "f_104373_", "v");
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
                    LOGGER.info("Detected Emberbium/Embeddium ModelPart.Cube field '{}' — will clear on newly cloned baked cubes.", name);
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

        try {
            flattenKeptNode(root, keptParts);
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

    private static void flattenKeptNode(ModelPart kept, Set<ModelPart> keptParts) throws Exception {
        ModelPartAccessor acc = (ModelPartAccessor) (Object) kept;
        List<ModelPart.Cube> mergedCubes = new ArrayList<>(acc.fibHeresy$getCubes());
        Map<String, ModelPart> keptChildren = new HashMap<>();

        for (Map.Entry<String, ModelPart> entry : acc.fibHeresy$getChildren().entrySet()) {
            ModelPart child = entry.getValue();
            if (keptParts.contains(child)) {
                keptChildren.put(entry.getKey(), child);
                flattenKeptNode(child, keptParts);
            } else {
                PoseStack localPose = new PoseStack();
                bakeStaticSubtree(child, localPose, mergedCubes);
            }
        }

        acc.fibHeresy$setCubes(List.copyOf(mergedCubes));
        acc.fibHeresy$setChildren(Map.copyOf(keptChildren));
    }

    private static void bakeStaticSubtree(
            ModelPart part,
            PoseStack poseStack,
            List<ModelPart.Cube> outCubes
    ) throws Exception {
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

            for (ModelPart.Cube srcCube : acc.fibHeresy$getCubes()) {
                ModelPart.Cube cloned = cloneAndTransformCube(srcCube, mat, normMat, flipWinding);
                if (cloned != null) {
                    outCubes.add(cloned);
                    clonedCubeCount++;
                }
            }
        }

        for (ModelPart child : acc.fibHeresy$getChildren().values()) {
            bakeStaticSubtree(child, poseStack, outCubes);
        }

        poseStack.popPose();
    }

    /**
     * Allocates a completely independent {@link ModelPart.Cube} with newly cloned and transformed
     * {@code Polygon}/{@code Vertex}/{@code Vector3f} objects, never mutating {@code srcCube}
     * (which may be deduplicated and shared by ModernFix's {@code MFIX_CUBE_CACHE}).
     */
    private static ModelPart.Cube cloneAndTransformCube(
            ModelPart.Cube srcCube,
            Matrix4f mat,
            Matrix3f normMat,
            boolean flipWinding
    ) throws Exception {
        Object[] srcPolygons = (Object[]) cubePolygonsField.get(srcCube);
        if (srcPolygons == null || srcPolygons.length == 0) {
            return null;
        }

        Object newPolygons = Array.newInstance(polygonClass, srcPolygons.length);
        for (int p = 0; p < srcPolygons.length; p++) {
            Object srcPoly = srcPolygons[p];
            Object[] srcVerts = (Object[]) polygonVerticesField.get(srcPoly);
            Vector3f srcNormal = (Vector3f) polygonNormalField.get(srcPoly);

            int vLen = srcVerts != null ? srcVerts.length : 0;
            Object newVerts = Array.newInstance(vertexClass, vLen);
            for (int v = 0; v < vLen; v++) {
                int dstIdx = flipWinding ? (vLen - 1 - v) : v;
                Object sv = srcVerts[v];
                Vector3f sp = (Vector3f) vertexPosField.get(sv);
                float su = vertexUField.getFloat(sv);
                float svCoord = vertexVField.getFloat(sv);

                Vector3f np = new Vector3f(sp.x / 16.0F, sp.y / 16.0F, sp.z / 16.0F);
                mat.transformPosition(np);
                np.mul(16.0F);
                Array.set(newVerts, dstIdx, vertexCtor.newInstance(np, su, svCoord));
            }

            // Polygon's constructor remaps indices 0..3 of the passed array and sets normal = Direction.step().
            // Pass a fresh 4-element scratch array for construction, then install our exact newVerts & transformed normal.
            Object dummyVert = vertexCtor.newInstance(new Vector3f(), 0.0F, 0.0F);
            Object dummyArr = Array.newInstance(vertexClass, 4);
            for (int i = 0; i < 4; i++) {
                Array.set(dummyArr, i, dummyVert);
            }
            Object newPoly = polygonCtor.newInstance(dummyArr, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, false, Direction.UP);
            polygonVerticesField.set(newPoly, newVerts);

            Vector3f dstNormal = (Vector3f) polygonNormalField.get(newPoly);
            if (srcNormal != null) {
                dstNormal.set(srcNormal);
                normMat.transform(dstNormal);
                if (dstNormal.lengthSquared() > 1.0E-8F) {
                    dstNormal.normalize();
                }
            }
            Array.set(newPolygons, p, newPoly);
        }

        // Direct public Cube constructor bypasses CubeDefinition.bake(), so ModernFix will never cache/share it.
        ModelPart.Cube newCube = new ModelPart.Cube(
                0, 0,
                0.0F, 0.0F, 0.0F,
                0.0F, 0.0F, 0.0F,
                0.0F, 0.0F, 0.0F,
                false,
                1.0F, 1.0F,
                Collections.emptySet()
        );
        cubePolygonsField.set(newCube, newPolygons);
        if (embeddiumSimpleCuboidField != null) {
            embeddiumSimpleCuboidField.set(newCube, null);
        }
        return newCube;
    }

    public static int getClonedCubeCount() {
        return clonedCubeCount;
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
