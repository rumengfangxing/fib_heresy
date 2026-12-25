package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Sentities.Matriarch.MatriarchNeocortex.PlayerTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Spore 2.2.1 / 2.2.1a hotfix:
 * {@link PlayerTracker#tick()} increments {@code this.tick} every 2 seconds and calls
 * {@code removeHordeSize()} whenever {@code this.tick >= 450} (15 minutes), but never
 * resets {@code this.tick}, permanently pinning {@code hordeSize} to 2 after 15 minutes.
 */
@Mixin(value = PlayerTracker.class, remap = false)
public abstract class PlayerTrackerTickMixin {

    @Shadow
    private int tick;

    @Inject(method = "tick", at = @At("TAIL"), require = 0)
    private void fibHeresy$resetDecayTick(CallbackInfo ci) {
        if (this.tick >= 450) {
            this.tick = 0;
        }
    }
}
