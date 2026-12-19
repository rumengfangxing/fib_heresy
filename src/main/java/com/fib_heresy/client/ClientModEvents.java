package com.fib_heresy.client;

import com.fib_heresy.FibHeresy;
import com.fib_heresy.client.renderer.ShadowHostRenderer;
import com.fib_heresy.client.renderer.ShadowStalkerRenderer;
import com.fib_heresy.registry.ModEntities;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = FibHeresy.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientModEvents {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.SHADOW_STALKER.get(), ShadowStalkerRenderer::new);
        event.registerEntityRenderer(ModEntities.SHADOW_HOST.get(), ShadowHostRenderer::new);
    }

    private ClientModEvents() {}
}
