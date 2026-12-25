package com.fib_heresy.mixin;

import com.fib_heresy.client.DisorientationClientHandler;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Completely hides the temporary host entity's model, layers, and shadow while
 * {@code [迷乱]} (Disorientation) splices its perspective into the player's camera,
 * preventing the camera from clipping inside organic/GeckoLib head or jaw geometry.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void fibHeresy$skipDisorientationHostShouldRender(
            E entity,
            Frustum frustum,
            double camX,
            double camY,
            double camZ,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (entity != null && entity == DisorientationClientHandler.getActiveCameraHost()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void fibHeresy$skipDisorientationHostRender(
            E entity,
            double x,
            double y,
            double z,
            float rotationYaw,
            float partialTicks,
            PoseStack matrixStack,
            MultiBufferSource buffer,
            int packedLight,
            CallbackInfo ci
    ) {
        if (entity != null && entity == DisorientationClientHandler.getActiveCameraHost()) {
            ci.cancel();
        }
    }
}
