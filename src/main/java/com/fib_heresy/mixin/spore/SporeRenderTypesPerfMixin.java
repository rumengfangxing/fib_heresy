package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Client.Layers.SporeRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Memoizes {@link SporeRenderTypes#glowingTranslucent(ResourceLocation)} per texture.
 * <p>
 * In Spore 2.2.1a, {@code glowingTranslucent} allocates a brand-new {@code CompositeRenderType}
 * on every single call (used by 11+ glowing layers including {@code CradleGlow}, {@code Howitzer},
 * {@code Sinker}, {@code Gorgon}, {@code Volatile}, {@code Stalh}, etc.), causing per-frame
 * allocations and breaking {@code MultiBufferSource} batching across entities sharing a texture.
 */
@Mixin(value = SporeRenderTypes.class, remap = false)
public abstract class SporeRenderTypesPerfMixin {

    @Unique
    private static final Map<ResourceLocation, RenderType> FIB_HERESY$GLOWING_CACHE = new ConcurrentHashMap<>();

    @Inject(
            method = "glowingTranslucent(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/client/renderer/RenderType;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void fibHeresy$returnCachedGlowingTranslucent(
            ResourceLocation texture,
            CallbackInfoReturnable<RenderType> cir
    ) {
        if (texture == null) {
            return;
        }
        RenderType cached = FIB_HERESY$GLOWING_CACHE.get(texture);
        if (cached != null) {
            cir.setReturnValue(cached);
        }
    }

    @Inject(
            method = "glowingTranslucent(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/client/renderer/RenderType;",
            at = @At("RETURN"),
            require = 0
    )
    private static void fibHeresy$cacheGlowingTranslucent(
            ResourceLocation texture,
            CallbackInfoReturnable<RenderType> cir
    ) {
        if (texture != null && cir.getReturnValue() != null) {
            FIB_HERESY$GLOWING_CACHE.putIfAbsent(texture, cir.getReturnValue());
        }
    }
}
