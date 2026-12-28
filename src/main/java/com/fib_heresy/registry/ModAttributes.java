package com.fib_heresy.registry;

import com.fib_heresy.FibHeresy;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Custom attributes registered by {@code fib_heresy}.
 */
public final class ModAttributes {

    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(ForgeRegistries.ATTRIBUTES, FibHeresy.MOD_ID);

    /**
     * Universal entity scale multiplier (default 1.0, clamped 0.25..4.0),
     * synced to clients for rendering, standard hitboxes, Forge {@code PartEntity}
     * multipart hitboxes, and world-coordinate IK entities such as {@code spore:matriarch}.
     */
    public static final RegistryObject<Attribute> ENTITY_SCALE = ATTRIBUTES.register(
            "entity_scale",
            () -> new RangedAttribute("attribute.name.fib_heresy.entity_scale", 1.0D, 0.25D, 4.0D)
                    .setSyncable(true)
    );

    private ModAttributes() {
    }
}
