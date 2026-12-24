package com.fib_heresy.event;

import com.Harbinger.Spore.Core.Seffects;
import com.Harbinger.Spore.Core.Sparticles;
import com.fib_heresy.FibHeresy;
import com.fib_heresy.entity.ShadowStalkerEntity;
import com.fib_heresy.registry.ModEntities;
import com.fib_heresy.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Converts Endermen carrying Spore's MYCELIUM infection into {@link ShadowStalkerEntity} upon death.
 */
@Mod.EventBusSubscriber(modid = FibHeresy.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EndermanInfectionEvents {

    private EndermanInfectionEvents() {}

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof EnderMan enderman)) {
            return;
        }
        if (!(enderman.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!enderman.hasEffect(Seffects.MYCELIUM.get())) {
            return;
        }

        ShadowStalkerEntity stalker = ModEntities.SHADOW_STALKER.get().create(serverLevel);
        if (stalker == null) {
            return;
        }

        stalker.moveTo(enderman.getX(), enderman.getY(), enderman.getZ(), enderman.getYRot(), enderman.getXRot());
        stalker.setYHeadRot(enderman.getYHeadRot());
        stalker.setYBodyRot(enderman.yBodyRot);
        stalker.finalizeSpawn(
                serverLevel,
                serverLevel.getCurrentDifficultyAt(enderman.blockPosition()),
                MobSpawnType.CONVERSION,
                null,
                null
        );
        if (enderman.hasCustomName()) {
            stalker.setCustomName(enderman.getCustomName());
            stalker.setCustomNameVisible(enderman.isCustomNameVisible());
        }
        if (enderman.isPersistenceRequired()) {
            stalker.setPersistenceRequired();
        }

        serverLevel.addFreshEntity(stalker);
        serverLevel.sendParticles(
                Sparticles.SPORE_PARTICLE.get(),
                enderman.getX(), enderman.getY() + 1.4D, enderman.getZ(),
                26, 0.45D, 0.9D, 0.45D, 0.04D
        );
        serverLevel.sendParticles(
                ParticleTypes.PORTAL,
                enderman.getX(), enderman.getY() + 1.4D, enderman.getZ(),
                22, 0.45D, 0.9D, 0.45D, 0.12D
        );
        stalker.playSound(ModSounds.SHADOW_CHASE.get(), 1.0F, 0.80F);
    }
}
