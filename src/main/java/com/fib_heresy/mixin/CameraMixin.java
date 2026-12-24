package com.fib_heresy.mixin;

import com.fib_heresy.client.DisorientationClientHandler;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Overrides ONLY the rendered camera position & rotation during {@code [迷乱]} so that
 * {@code Minecraft.cameraEntity} stays on the local player — preserving 100% of player
 * movement, melee hit-raycasting, block interaction, and item usage.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Inject(method = "setup", at = @At("TAIL"))
    private void fibHeresy$overrideCameraForDisorientation(
            BlockGetter level,
            Entity entity,
            boolean detachedIn,
            boolean thirdPersonReverse,
            float partialTick,
            CallbackInfo ci
    ) {
        LivingEntity host = DisorientationClientHandler.getActiveCameraHost();
        if (host == null) {
            return;
        }

        double x = Mth.lerp(partialTick, host.xo, host.getX());
        double y = Mth.lerp(partialTick, host.yo, host.getY()) + host.getEyeHeight();
        double z = Mth.lerp(partialTick, host.zo, host.getZ());
        float yRot = Mth.rotLerp(partialTick, host.yHeadRotO, host.yHeadRot);
        float xRot = Mth.lerp(partialTick, host.xRotO, host.getXRot());

        this.detached = true;
        this.setRotation(yRot, xRot);
        this.setPosition(x, y, z);
    }
}
