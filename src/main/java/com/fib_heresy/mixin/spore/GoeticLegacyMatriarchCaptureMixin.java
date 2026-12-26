package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Prevents {@code goeticlegacy}'s {@code LanternSoulRenderCapture} from wrapping {@link Matriarch}
 * in a CPU vertex-teeing {@code EntityVertexConsumers$Writer} every frame.
 * <p>
 * Root cause confirmed via client Spark profile ({@code 8JJXgzkVdq}) and bytecode inspection:
 * {@code LanternSoulGhostMeshes.accept()} discards any captured mesh whose bounding size exceeds
 * 64 blocks ({@code size.lengthSqr() > 4096.0}) without inserting the entity's UUID into its
 * throttle map ({@code ENTITIES}). Because {@code Matriarch} always exceeds 64 blocks, {@code admit()}
 * returns {@code true} on almost every single frame:
 * <ol>
 *   <li>Wrapping {@code MultiBufferSource} in {@code EntityVertexConsumers$Writer} strips
 *       {@code AcceleratedRendering}'s {@code IAcceleratedVertexConsumer}, forcing {@code Matriarch}
 *       off GPU instancing and onto CPU {@code Flerovium} + vertex teeing (~19.4% render thread).</li>
 *   <li>Returning {@code null} for the {@code Entity} argument of {@code begin(Entity, float)}
 *       cleanly falls through {@code entity instanceof LivingEntity} and returns an inactive
 *       {@code Capture} (still maintaining {@code current}/{@code previous} stack balance), so
 *       {@code Capture.wrap(bufferSource)} returns the original {@code MultiBufferSource} untouched
 *       and {@code AcceleratedRendering} accelerates {@code Matriarch} on 100% of frames.</li>
 * </ol>
 */
@Pseudo
@Mixin(targets = "com.qoocies.goeticlegacy.client.visual.lantern.soul.LanternSoulRenderCapture", remap = false)
public final class GoeticLegacyMatriarchCaptureMixin {

    @ModifyVariable(method = "begin", at = @At("HEAD"), argsOnly = true, index = 0, require = 0)
    private static Entity fibHeresy$skipMatriarchSoulCapture(Entity entity) {
        return entity instanceof Matriarch ? null : entity;
    }
}
