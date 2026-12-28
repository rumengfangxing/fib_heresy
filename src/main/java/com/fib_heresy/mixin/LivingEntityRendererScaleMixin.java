package com.fib_heresy.mixin;

import com.Harbinger.Spore.Client.Renderers.MatriarchRenderer;
import com.fib_heresy.util.EntityScaleHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies {@code fib_heresy:entity_scale} to standard {@link LivingEntityRenderer} models
 * (e.g. {@code spore:proto}, infected, calamities). Explicitly skips {@link MatriarchRenderer},
 * which applies origin-anchored scaling in {@code MatriarchRendererPerfMixin} to prevent double-scaling.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererScaleMixin<T extends LivingEntity, M extends EntityModel<T>> {

    @Inject(method = "scale", at = @At("TAIL"))
    private void fibHeresy$applyEntityScale(T entity, PoseStack poseStack, float partialTickTime, CallbackInfo ci) {
        if ((Object) this instanceof MatriarchRenderer) {
            return;
        }
        float scale = EntityScaleHelper.getScale(entity);
        if (scale != 1.0F) {
            poseStack.scale(scale, scale, scale);
        }
    }
}
