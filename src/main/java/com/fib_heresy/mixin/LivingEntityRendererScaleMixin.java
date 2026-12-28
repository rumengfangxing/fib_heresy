package com.fib_heresy.mixin;

import com.Harbinger.Spore.Client.Renderers.MatriarchRenderer;
import com.fib_heresy.util.EntityScaleHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies {@code fib_heresy:entity_scale} to all {@link LivingEntityRenderer} models
 * (including {@code spore:proto}, infected, calamities, players, and vanilla/modded mobs).
 * <p>
 * Injects inside {@code render} right after {@code this.scale(...)} rather than inside
 * {@code scale(...)} itself, so subclasses that override {@code scale(...)} without calling
 * {@code super.scale(...)} (such as {@code ProtoRenderer} and {@code SlimeRenderer}) still
 * receive the attribute scale with feet properly anchored on the ground. Explicitly skips
 * {@link MatriarchRenderer}, which applies origin-anchored scaling in
 * {@code MatriarchRendererPerfMixin} to prevent double-scaling.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererScaleMixin<T extends LivingEntity, M extends EntityModel<T>> {

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;scale(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;F)V",
                    shift = At.Shift.AFTER
            )
    )
    private void fibHeresy$applyEntityScale(
            T entity,
            float entityYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            CallbackInfo ci
    ) {
        if ((Object) this instanceof MatriarchRenderer) {
            return;
        }
        float scale = EntityScaleHelper.getScale(entity);
        if (scale != 1.0F) {
            poseStack.scale(scale, scale, scale);
        }
    }
}
