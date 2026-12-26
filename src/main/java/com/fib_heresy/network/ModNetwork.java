package com.fib_heresy.network;

import com.fib_heresy.FibHeresy;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

public final class ModNetwork {
    private static final String PROTOCOL_VERSION = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(FibHeresy.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static int nextId = 0;

    private ModNetwork() {}

    public static void register() {
        CHANNEL.registerMessage(
                nextId++,
                DisorientedStatePacket.class,
                DisorientedStatePacket::encode,
                DisorientedStatePacket::decode,
                DisorientedStatePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        );
    }

    public static void syncDisorientedState(LivingEntity entity, boolean disoriented) {
        if (entity == null || entity.level().isClientSide) {
            return;
        }
        CHANNEL.send(
                PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity),
                new DisorientedStatePacket(entity.getId(), disoriented)
        );
    }

    public static void syncDisorientedStateTo(ServerPlayer viewer, LivingEntity target, boolean disoriented) {
        if (viewer == null || target == null) {
            return;
        }
        CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> viewer),
                new DisorientedStatePacket(target.getId(), disoriented)
        );
    }
}
