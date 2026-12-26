package com.fib_heresy.registry;

import com.fib_heresy.FibHeresy;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, FibHeresy.MOD_ID);

    public static final RegistryObject<SoundEvent> SHADOW_AMBIENT = register("entity.shadow.ambient");
    public static final RegistryObject<SoundEvent> SHADOW_CHASE = register("entity.shadow.chase");
    public static final RegistryObject<SoundEvent> SHADOW_DODGE = register("entity.shadow.dodge");
    public static final RegistryObject<SoundEvent> SHADOW_HURT = register("entity.shadow.hurt");
    public static final RegistryObject<SoundEvent> SHADOW_DEATH = register("entity.shadow.death");

    public static final RegistryObject<SoundEvent> HOUND_AMBIENT = register("entity.hound.ambient");
    public static final RegistryObject<SoundEvent> HOUND_LUNGE = register("entity.hound.lunge");
    public static final RegistryObject<SoundEvent> HOUND_BITE = register("entity.hound.bite");
    public static final RegistryObject<SoundEvent> HOUND_HURT = register("entity.hound.hurt");
    public static final RegistryObject<SoundEvent> HOUND_DEATH = register("entity.hound.death");

    public static final RegistryObject<SoundEvent> GAS_ARMING = register("entity.gas.arming");
    public static final RegistryObject<SoundEvent> GAS_BURST = register("entity.gas.burst");

    public static final RegistryObject<SoundEvent> DISORIENTATION_PULSE = register("effect.disorientation.pulse");

    private static RegistryObject<SoundEvent> register(String name) {
        return SOUND_EVENTS.register(name, () ->
                SoundEvent.createVariableRangeEvent(new ResourceLocation(FibHeresy.MOD_ID, name)));
    }

    private ModSounds() {}
}
