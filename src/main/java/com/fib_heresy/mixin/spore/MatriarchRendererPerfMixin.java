package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Client.Renderers.MatriarchRenderer;
import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Spore 2.2.1 / 2.2.1a client FPS hotfix for {@link MatriarchRenderer}:
 * {@code shouldRender} unconditionally renders the entire 2,991-part Matriarch + 12 cooling
 * tentacles + offensive tentacles up to 1,024 blocks away even behind the camera (zero frustum
 * culling). This mixin caps render distance to 256 blocks and applies an inflated 64-block frustum
 * check so tentacles never pop at screen edges while eliminating off-screen draw calls.
 */
@Mixin(value = MatriarchRenderer.class, remap = false)
public abstract class MatriarchRendererPerfMixin {

    @Unique
    private static final double FIB_HERESY$RENDER_DIST_SQ = 256.0 * 256.0;

    @Inject(
            method = "shouldRender(Lcom/Harbinger/Spore/Sentities/Matriarch/Matriarch;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fibHeresy$frustumAndDistanceCull(
            Matriarch entity,
            Frustum camera,
            double camX,
            double camY,
            double camZ,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (entity == null || entity.distanceToSqr(camX, camY, camZ) > FIB_HERESY$RENDER_DIST_SQ) {
            cir.setReturnValue(false);
            return;
        }
        cir.setReturnValue(camera.isVisible(entity.getBoundingBoxForCulling().inflate(64.0)));
    }
}
