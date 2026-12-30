package com.fib_heresy.util;

import com.Harbinger.Spore.Sentities.BaseEntities.HohlMultipart;
import com.Harbinger.Spore.Sentities.Calamities.Hohlfresser;
import com.fib_heresy.registry.ModAttributes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.level.Level;
import net.minecraftforge.entity.PartEntity;

import javax.annotation.Nullable;

/**
 * Fast-path helper for reading {@code fib_heresy:entity_scale}.
 * Returns exact {@code 1.0F} when unscaled so mixins incur near-zero overhead on normal mobs.
 * Also inherits root {@link Hohlfresser} scale onto {@link HohlMultipart} segments (which extend
 * {@link LivingEntity} rather than {@link PartEntity}).
 */
public final class EntityScaleHelper {

    public static final float MIN_SCALE = 0.25F;
    public static final float MAX_SCALE = 4.0F;
    private static final float EPSILON = 1.0E-3F;

    private EntityScaleHelper() {
    }

    public static float getScale(@Nullable LivingEntity entity) {
        if (entity == null || !ModAttributes.ENTITY_SCALE.isPresent()) {
            return 1.0F;
        }
        LivingEntity resolved = resolveScaleOwner(entity);
        AttributeInstance inst = resolved.getAttribute(ModAttributes.ENTITY_SCALE.get());
        if (inst == null) {
            return 1.0F;
        }
        double raw = inst.getValue();
        if (!Double.isFinite(raw)) {
            return 1.0F;
        }
        float clamped = Mth.clamp((float) raw, MIN_SCALE, MAX_SCALE);
        return Math.abs(clamped - 1.0F) < EPSILON ? 1.0F : clamped;
    }

    private static LivingEntity resolveScaleOwner(LivingEntity entity) {
        if (!(entity instanceof HohlMultipart)) {
            return entity;
        }
        Level level = entity.level();
        Entity cursor = entity;
        for (int hops = 0; hops < 16 && cursor instanceof HohlMultipart hm; hops++) {
            Entity parent = null;
            int parentId = hm.getParentIntId();
            if (parentId != -1) {
                parent = level.getEntity(parentId);
            }
            if (parent == null && !level.isClientSide) {
                parent = hm.getParentSafe();
            }
            if (parent instanceof Hohlfresser root) {
                return root;
            }
            if (parent == null || parent == cursor) {
                break;
            }
            cursor = parent;
        }
        return entity;
    }

    public static boolean isScaled(@Nullable LivingEntity entity) {
        return getScale(entity) != 1.0F;
    }

    public static float getScaleForAny(@Nullable Entity entity) {
        if (entity instanceof LivingEntity living) {
            return getScale(living);
        }
        if (entity instanceof PartEntity<?> part && part.getParent() instanceof LivingEntity parent) {
            return getScale(parent);
        }
        return 1.0F;
    }
}
