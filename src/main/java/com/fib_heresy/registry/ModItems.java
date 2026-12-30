package com.fib_heresy.registry;

import com.Harbinger.Spore.Sitems.SpawnEggType;
import com.fib_heresy.FibHeresy;
import com.fib_heresy.item.HeresySpawnEggItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, FibHeresy.MOD_ID);

    public static final RegistryObject<Item> SHADOW_STALKER_SPAWN_EGG =
            ITEMS.register("shadow_stalker_spawn_egg", () ->
                    new HeresySpawnEggItem(ModEntities.SHADOW_STALKER, 0x6BBF4E, SpawnEggType.EVOLVED));

    public static final RegistryObject<Item> SHADOW_HOST_SPAWN_EGG =
            ITEMS.register("shadow_host_spawn_egg", () ->
                    new HeresySpawnEggItem(ModEntities.SHADOW_HOST, 0x9B59D0, SpawnEggType.HYPER));

    public static final RegistryObject<Item> MUZZLE_HOUND_SPAWN_EGG =
            ITEMS.register("muzzle_hound_spawn_egg", () ->
                    new HeresySpawnEggItem(ModEntities.MUZZLE_HOUND, 0x8BA86B, SpawnEggType.EXPERIMENT));

    public static final RegistryObject<Item> HALLUCINOGENIC_GAS_SPAWN_EGG =
            ITEMS.register("hallucinogenic_gas_spawn_egg", () ->
                    new HeresySpawnEggItem(ModEntities.HALLUCINOGENIC_GAS, 0xFFFFFF, SpawnEggType.UNKNOWN));

    public static final RegistryObject<Item> CINDERFRESSER_SPAWN_EGG =
            ITEMS.register("cinderfresser_spawn_egg", () ->
                    new HeresySpawnEggItem(ModEntities.CINDERFRESSER, 0xD94B16, SpawnEggType.CALAMITY));

    private ModItems() {}
}
