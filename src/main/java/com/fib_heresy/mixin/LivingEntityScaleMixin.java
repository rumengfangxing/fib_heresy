package com.fib_heresy.mixin;

import com.fib_heresy.util.EntityScaleHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.entity.PartEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Watches {@code fib_heresy:entity_scale} changes on {@link LivingEntity} and refreshes
 * both root and multipart {@link PartEntity} dimensions immediately on spawn, sync, or chunk reload.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityScaleMixin {

    @Unique
    private float fibHeresy$lastAppliedScale = 1.0F;

    @Inject(method = "tick", at = @At("TAIL"))
    private void fibHeresy$syncDimensionsOnScaleChange(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        float currentScale = EntityScaleHelper.getScale(self);
        if (Math.abs(currentScale - this.fibHeresy$lastAppliedScale) > 1.0E-3F) {
            this.fibHeresy$lastAppliedScale = currentScale;
            self.refreshDimensions();
            if (self.isMultipartEntity()) {
                PartEntity<?>[] parts = self.getParts();
                if (parts != null) {
                    for (PartEntity<?> part : parts) {
                        if (part != null) {
                            part.refreshDimensions();
                        }
                    }
                }
            }
        }
    }
}
