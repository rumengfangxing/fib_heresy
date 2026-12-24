package com.fib_heresy.registry;

import com.Harbinger.Spore.Sentities.BaseEntities.Calamity;
import com.Harbinger.Spore.Sentities.BaseEntities.Infected;
import com.Harbinger.Spore.Sentities.BaseEntities.Organoid;
import com.Harbinger.Spore.Sentities.BaseEntities.UtilityEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

public final class HeresyTags {
    /**
     * Spore's canonical entity type tag for fungal/infected creatures.
     * Modpack datapack fixes (such as missing entities) are automatically honored.
     */
    public static final TagKey<EntityType<?>> SPORE_FUNGUS_ENTITIES =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("spore", "fungus_entities"));

    private HeresyTags() {}

    public static boolean isInfectedFaction(Entity entity) {
        if (entity == null) {
            return false;
        }
        return entity.getType().is(SPORE_FUNGUS_ENTITIES)
                || entity instanceof Infected
                || entity instanceof Organoid
                || entity instanceof Calamity
                || entity instanceof UtilityEntity;
    }
}
