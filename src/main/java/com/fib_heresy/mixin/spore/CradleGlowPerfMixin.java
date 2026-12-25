package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Sentities.Matriarch.Others.Cradle;
import com.fib_heresy.config.FibHeresyConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Culls the expensive {@code CradleGlow} translucent second pass (112 extra cubes per Cradle)
 * beyond 20 blocks from the camera or when Matriarch Potato Mode is enabled.
 */
@Mixin(targets = "com.Harbinger.Spore.Client.Renderers.CradleRenderer$CradleGlow", remap = false)
public abstract class CradleGlowPerfMixin {

    @Unique
    private static final double FIB_HERESY$GLOW_MAX_DIST_SQ = 20.0D * 20.0D;

    @Inject(
            method = {"render", "m_6494_"},
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fibHeresy$cullDistantCradleGlow(
            PoseStack matrixStack,
            MultiBufferSource buffer,
            int packedLight,
            Cradle entity,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch,
            CallbackInfo ci
    ) {
        if (entity == null) {
            return;
        }
        if (FibHeresyConfig.SPEC.isLoaded() && FibHeresyConfig.MATRIARCH_POTATO_MODE.get()) {
            ci.cancel();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null) {
            Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
            if (entity.distanceToSqr(camPos.x, camPos.y, camPos.z) > FIB_HERESY$GLOW_MAX_DIST_SQ) {
                ci.cancel();
            }
        }
    }
}
