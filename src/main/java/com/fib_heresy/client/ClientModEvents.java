package com.fib_heresy.client;

import com.fib_heresy.FibHeresy;
import com.fib_heresy.client.particle.HallucinogenicSporeParticle;
import com.fib_heresy.client.renderer.CinderfresserRenderer;
import com.fib_heresy.client.renderer.HallucinogenicGasRenderer;
import com.fib_heresy.client.renderer.MuzzleHoundRenderer;
import com.fib_heresy.client.renderer.ShadowHostRenderer;
import com.fib_heresy.client.renderer.ShadowStalkerRenderer;
import com.fib_heresy.registry.ModEntities;
import com.fib_heresy.registry.ModParticles;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = FibHeresy.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientModEvents {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.SHADOW_STALKER.get(), ShadowStalkerRenderer::new);
        event.registerEntityRenderer(ModEntities.SHADOW_HOST.get(), ShadowHostRenderer::new);
        event.registerEntityRenderer(ModEntities.MUZZLE_HOUND.get(), MuzzleHoundRenderer::new);
        event.registerEntityRenderer(ModEntities.HALLUCINOGENIC_GAS.get(), HallucinogenicGasRenderer::new);
        event.registerEntityRenderer(ModEntities.CINDERFRESSER.get(), CinderfresserRenderer::new);
    }

    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.HALLUCINOGENIC_SPORE.get(), HallucinogenicSporeParticle.Provider::new);
    }

    @SubscribeEvent
    public static void registerGuiOverlays(RegisterGuiOverlaysEvent event) {
        event.registerBelowAll("disorientation", DisorientationClientHandler::renderOverlay);
    }

    private ClientModEvents() {}
}
