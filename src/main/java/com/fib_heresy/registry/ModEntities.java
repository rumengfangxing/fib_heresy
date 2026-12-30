package com.fib_heresy.registry;

import com.fib_heresy.FibHeresy;
import com.fib_heresy.entity.CinderfresserEntity;
import com.fib_heresy.entity.HallucinogenicGasEntity;
import com.fib_heresy.entity.MuzzleHoundEntity;
import com.fib_heresy.entity.ShadowHostEntity;
import com.fib_heresy.entity.ShadowStalkerEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, FibHeresy.MOD_ID);

    public static final RegistryObject<EntityType<ShadowStalkerEntity>> SHADOW_STALKER =
            ENTITY_TYPES.register("shadow_stalker", () ->
                    EntityType.Builder.of(ShadowStalkerEntity::new, MobCategory.MONSTER)
                            .sized(0.75F, 3.1F)
                            .clientTrackingRange(10)
                            .build("shadow_stalker"));

    public static final RegistryObject<EntityType<ShadowHostEntity>> SHADOW_HOST =
            ENTITY_TYPES.register("shadow_host", () ->
                    EntityType.Builder.of(ShadowHostEntity::new, MobCategory.MONSTER)
                            .sized(0.85F, 3.7F)
                            .clientTrackingRange(10)
                            .build("shadow_host"));

    public static final RegistryObject<EntityType<MuzzleHoundEntity>> MUZZLE_HOUND =
            ENTITY_TYPES.register("muzzle_hound", () ->
                    EntityType.Builder.of(MuzzleHoundEntity::new, MobCategory.MONSTER)
                            .sized(0.85F, 1.05F)
                            .clientTrackingRange(10)
                            .build("muzzle_hound"));

    public static final RegistryObject<EntityType<HallucinogenicGasEntity>> HALLUCINOGENIC_GAS =
            ENTITY_TYPES.register("hallucinogenic_gas", () ->
                    EntityType.Builder.of(HallucinogenicGasEntity::new, MobCategory.MISC)
                            .sized(0.6F, 0.6F)
                            .clientTrackingRange(10)
                            .build("hallucinogenic_gas"));

    public static final RegistryObject<EntityType<CinderfresserEntity>> CINDERFRESSER =
            ENTITY_TYPES.register("cinderfresser", () ->
                    EntityType.Builder.of(CinderfresserEntity::new, MobCategory.MONSTER)
                            .sized(3.5F, 3.5F)
                            .fireImmune()
                            .clientTrackingRange(16)
                            .build("cinderfresser"));

    private ModEntities() {}
}
