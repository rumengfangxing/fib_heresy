package com.fib_heresy.registry;

import com.fib_heresy.FibHeresy;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, FibHeresy.MOD_ID);

    public static final RegistryObject<SimpleParticleType> HALLUCINOGENIC_SPORE =
            PARTICLE_TYPES.register("hallucinogenic_spore", () -> new SimpleParticleType(false));

    private ModParticles() {}
}
