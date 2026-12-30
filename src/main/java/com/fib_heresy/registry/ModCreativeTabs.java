package com.fib_heresy.registry;

import com.fib_heresy.FibHeresy;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, FibHeresy.MOD_ID);

    public static final RegistryObject<CreativeModeTab> MAIN_TAB =
            CREATIVE_TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + FibHeresy.MOD_ID))
                    .icon(() -> new ItemStack(ModItems.SHADOW_HOST_SPAWN_EGG.get()))
                    .displayItems((params, output) -> {
                        output.accept(ModItems.SHADOW_STALKER_SPAWN_EGG.get());
                        output.accept(ModItems.SHADOW_HOST_SPAWN_EGG.get());
                        output.accept(ModItems.MUZZLE_HOUND_SPAWN_EGG.get());
                        output.accept(ModItems.HALLUCINOGENIC_GAS_SPAWN_EGG.get());
                        output.accept(ModItems.CINDERFRESSER_SPAWN_EGG.get());
                    })
                    .build());

    private ModCreativeTabs() {}
}
