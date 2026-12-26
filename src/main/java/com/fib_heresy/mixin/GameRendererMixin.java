package com.fib_heresy.mixin;

import com.fib_heresy.client.DisorientationClientHandler;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides the floating first-person hand and suppresses the player's own walk/hurt camera bob
 * while the camera is detached onto a {@code [迷乱]} (Disorientation) host entity.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void fibHeresy$hideHandWhenDisoriented(PoseStack poseStack, Camera camera, float partialTick, CallbackInfo ci) {
        if (DisorientationClientHandler.getActiveCameraHost() != null) {
            ci.cancel();
        }
    }

    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
    private void fibHeresy$suppressWalkBobOnHost(PoseStack poseStack, float partialTick, CallbackInfo ci) {
        if (DisorientationClientHandler.getActiveCameraHost() != null) {
            ci.cancel();
        }
    }

    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void fibHeresy$suppressHurtBobOnHost(PoseStack poseStack, float partialTick, CallbackInfo ci) {
        if (DisorientationClientHandler.getActiveCameraHost() != null) {
            ci.cancel();
        }
    }
}
