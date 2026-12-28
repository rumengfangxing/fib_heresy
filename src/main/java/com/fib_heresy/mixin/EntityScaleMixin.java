package com.fib_heresy.mixin;

import com.fib_heresy.util.EntityScaleHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Scales {@link EntityDimensions} and eye height for all {@link LivingEntity} and
 * {@link PartEntity} subclasses (including overrides that do not call {@code super.getDimensions}),
 * and re-projects {@link PartEntity} world coordinates around their parent's origin to match
 * scaled rendering 1:1.
 */
@Mixin(Entity.class)
public abstract class EntityScaleMixin {

    @Unique
    private static final ThreadLocal<Boolean> FIB_HERESY$PROJECTING_PART =
            ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Unique
    private EntityDimensions fibHeresy$unscaledDimensions;

    @Shadow
    protected abstract float getEyeHeight(Pose pose, EntityDimensions dimensions);

    @Redirect(
            method = "refreshDimensions",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;getDimensions(Lnet/minecraft/world/entity/Pose;)Lnet/minecraft/world/entity/EntityDimensions;"
            )
    )
    private EntityDimensions fibHeresy$scaleRefreshDimensions(Entity self, Pose pose) {
        EntityDimensions raw = self.getDimensions(pose);
        this.fibHeresy$unscaledDimensions = raw;
        float scale = EntityScaleHelper.getScaleForAny(self);
        return scale == 1.0F ? raw : raw.scale(scale);
    }

    @Redirect(
            method = "refreshDimensions",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;getEyeHeight(Lnet/minecraft/world/entity/Pose;Lnet/minecraft/world/entity/EntityDimensions;)F"
            )
    )
    private float fibHeresy$scaleRefreshEyeHeight(Entity self, Pose pose, EntityDimensions scaledDims) {
        EntityDimensions unscaled = this.fibHeresy$unscaledDimensions;
        this.fibHeresy$unscaledDimensions = null;
        float scale = EntityScaleHelper.getScaleForAny(self);
        if (scale == 1.0F || unscaled == null) {
            return this.getEyeHeight(pose, scaledDims);
        }
        // Compute eye height from unscaled dimensions and multiply once by scale so both
        // proportional (height * 0.85) and hardcoded constant overrides scale linearly (never S^2).
        return this.getEyeHeight(pose, unscaled) * scale;
    }

    @Inject(method = "setPos(DDD)V", at = @At("HEAD"), cancellable = true)
    private void fibHeresy$projectPartEntityPosition(double x, double y, double z, CallbackInfo ci) {
        if (FIB_HERESY$PROJECTING_PART.get()) {
            return;
        }
        Entity self = (Entity) (Object) this;
        if (!(self instanceof PartEntity<?> part)) {
            return;
        }
        Entity parentEntity = part.getParent();
        if (!(parentEntity instanceof LivingEntity parent)) {
            return;
        }
        float scale = EntityScaleHelper.getScale(parent);
        if (scale == 1.0F) {
            return;
        }

        Vec3 root = parent.position();
        double nx = root.x + (x - root.x) * scale;
        double ny = root.y + (y - root.y) * scale;
        double nz = root.z + (z - root.z) * scale;

        ci.cancel();
        FIB_HERESY$PROJECTING_PART.set(Boolean.TRUE);
        try {
            self.setPos(nx, ny, nz);
        } finally {
            FIB_HERESY$PROJECTING_PART.set(Boolean.FALSE);
        }
    }
}
