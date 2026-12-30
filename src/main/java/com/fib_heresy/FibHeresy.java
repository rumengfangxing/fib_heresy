package com.fib_heresy;

import com.fib_heresy.command.FibHeresyCommands;
import com.fib_heresy.config.FibHeresyClientConfig;
import com.fib_heresy.config.FibHeresyConfig;
import com.fib_heresy.entity.CinderfresserEntity;
import com.fib_heresy.entity.HallucinogenicGasEntity;
import com.fib_heresy.entity.MuzzleHoundEntity;
import com.fib_heresy.entity.ShadowHostEntity;
import com.fib_heresy.entity.ShadowStalkerEntity;
import com.fib_heresy.network.ModNetwork;
import com.fib_heresy.registry.ModAttributes;
import com.fib_heresy.registry.ModCreativeTabs;
import com.fib_heresy.registry.ModEffects;
import com.fib_heresy.registry.ModEntities;
import com.fib_heresy.registry.ModItems;
import com.fib_heresy.registry.ModParticles;
import com.fib_heresy.registry.ModSounds;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.EntityAttributeModificationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(FibHeresy.MOD_ID)
public class FibHeresy {
    public static final String MOD_ID = "fib_heresy";

    public FibHeresy() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, FibHeresyConfig.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, FibHeresyClientConfig.SPEC);

        ModEntities.ENTITY_TYPES.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModCreativeTabs.CREATIVE_TABS.register(modEventBus);
        ModSounds.SOUND_EVENTS.register(modEventBus);
        ModEffects.MOB_EFFECTS.register(modEventBus);
        ModParticles.PARTICLE_TYPES.register(modEventBus);
        ModAttributes.ATTRIBUTES.register(modEventBus);

        modEventBus.addListener(this::commonSetup);
        modEventBus.addListener(this::registerAttributes);
        modEventBus.addListener(this::modifyAttributes);
        MinecraftForge.EVENT_BUS.addListener(this::registerCommands);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(ModNetwork::register);
    }

    private void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(ModEntities.SHADOW_STALKER.get(), ShadowStalkerEntity.createAttributes().build());
        event.put(ModEntities.SHADOW_HOST.get(), ShadowHostEntity.createAttributes().build());
        event.put(ModEntities.MUZZLE_HOUND.get(), MuzzleHoundEntity.createAttributes().build());
        event.put(ModEntities.HALLUCINOGENIC_GAS.get(), HallucinogenicGasEntity.createAttributes().build());
        event.put(ModEntities.CINDERFRESSER.get(), CinderfresserEntity.createAttributes().build());
    }

    private void registerCommands(RegisterCommandsEvent event) {
        FibHeresyCommands.register(event.getDispatcher());
    }

    private void modifyAttributes(EntityAttributeModificationEvent event) {
        Attribute entityScale = ModAttributes.ENTITY_SCALE.get();
        for (EntityType<? extends LivingEntity> type : event.getTypes()) {
            if (!event.has(type, entityScale)) {
                event.add(type, entityScale);
            }
        }
    }
}
