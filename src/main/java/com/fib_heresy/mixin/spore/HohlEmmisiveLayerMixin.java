package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Sentities.BaseEntities.HohlMultipart;
import com.fib_heresy.client.CinderfresserRenderHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses Spore's green bile emissive layer ({@code HohlSegRenderer$HohlEmmisive})
 * on {@link HohlMultipart} segments belonging to a {@code CinderfresserEntity}, so the
 * charred molten-ember emissive layer is not polluted by green acid glow.
 */
@Mixin(targets = "com.Harbinger.Spore.Client.Renderers.HohlSegRenderer$HohlEmmisive", remap = false)
public abstract class HohlEmmisiveLayerMixin {

    @Inject(
            method = {"render", "m_6494_"},
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fibHeresy$suppressGreenBileGlow(
            PoseStack matrixStack,
            MultiBufferSource buffer,
            int packedLight,
            HohlMultipart entity,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch,
            CallbackInfo ci
    ) {
        if (CinderfresserRenderHelper.isCinderSegment(entity)) {
            ci.cancel();
        }
    }
}
