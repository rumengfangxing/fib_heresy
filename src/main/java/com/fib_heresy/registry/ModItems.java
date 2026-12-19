package com.fib_heresy.registry;

import com.fib_heresy.FibHeresy;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, FibHeresy.MOD_ID);

    public static final RegistryObject<Item> SHADOW_STALKER_SPAWN_EGG =
            ITEMS.register("shadow_stalker_spawn_egg", () ->
                    new ForgeSpawnEggItem(ModEntities.SHADOW_STALKER, 0x1A151E, 0x76C840, new Item.Properties()));

    public static final RegistryObject<Item> SHADOW_HOST_SPAWN_EGG =
            ITEMS.register("shadow_host_spawn_egg", () ->
                    new ForgeSpawnEggItem(ModEntities.SHADOW_HOST, 0x120E17, 0x9B59D0, new Item.Properties()));

    public static final RegistryObject<Item> MUZZLE_HOUND_SPAWN_EGG =
            ITEMS.register("muzzle_hound_spawn_egg", () ->
                    new ForgeSpawnEggItem(ModEntities.MUZZLE_HOUND, 0x3E3633, 0x7AA84F, new Item.Properties()));

    private ModItems() {}
}
