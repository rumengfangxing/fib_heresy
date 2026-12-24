package com.fib_heresy.registry;

import com.fib_heresy.FibHeresy;
import com.fib_heresy.effect.DisorientationEffect;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModEffects {
    public static final DeferredRegister<MobEffect> MOB_EFFECTS =
            DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, FibHeresy.MOD_ID);

    public static final RegistryObject<MobEffect> DISORIENTATION =
            MOB_EFFECTS.register("disorientation", DisorientationEffect::new);

    private ModEffects() {}
}
