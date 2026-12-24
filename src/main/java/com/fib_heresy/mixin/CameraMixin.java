package com.fib_heresy.mixin;

import com.fib_heresy.client.DisorientationClientHandler;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Overrides ONLY the rendered camera position & rotation during {@code [迷乱]} dirty-frame pulses
 * so that {@code Minecraft.cameraEntity} stays on the local player — preserving 100% of player
 * movement, melee hit-raycasting, block interaction, and item usage.
 * Pushes the camera slightly forward along the host's look direction (with block-clip safety)
 * so the camera does not sit inside the mob's own head/chest geometry.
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

        double eyeX = Mth.lerp(partialTick, host.xo, host.getX());
        double eyeY = Mth.lerp(partialTick, host.yo, host.getY()) + host.getEyeHeight();
        double eyeZ = Mth.lerp(partialTick, host.zo, host.getZ());
        float yRot = Mth.rotLerp(partialTick, host.yHeadRotO, host.yHeadRot);
        float xRot = Mth.lerp(partialTick, host.xRotO, host.getXRot());

        // Forward look unit vector from host's interpolated head rotation
        float yawRad = -yRot * Mth.DEG_TO_RAD - Mth.PI;
        float pitchRad = -xRot * Mth.DEG_TO_RAD;
        double cosPitch = Math.cos(pitchRad);
        Vec3 look = new Vec3(
                Math.sin(yawRad) * cosPitch,
                Math.sin(pitchRad),
                Math.cos(yawRad) * cosPitch
        );

        double forwardPush = Math.max(0.45D, host.getBbWidth() * 0.58D);
        Vec3 start = new Vec3(eyeX, eyeY, eyeZ);
        Vec3 target = start.add(look.scale(forwardPush));

        if (level != null) {
            HitResult hit = level.clip(new ClipContext(
                    start, target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, host
            ));
            if (hit.getType() != HitResult.Type.MISS) {
                double dist = hit.getLocation().distanceTo(start);
                target = start.add(look.scale(Math.max(0.05D, dist - 0.12D)));
            }
        }

        this.detached = true;
        this.setRotation(yRot, xRot);
        this.setPosition(target.x, target.y, target.z);
    }
}
