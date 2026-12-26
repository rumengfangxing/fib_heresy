package com.fib_heresy.network;

import com.fib_heresy.client.DisorientationClientHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Syncs whether a non-local {@link net.minecraft.world.entity.LivingEntity} currently has
 * {@code fib_heresy:disorientation} to tracking clients, since vanilla 1.20.1 only sends full
 * MobEffect packets to the affected player themselves.
 */
public record DisorientedStatePacket(int entityId, boolean disoriented) {
    public static void encode(DisorientedStatePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeBoolean(msg.disoriented);
    }

    public static DisorientedStatePacket decode(FriendlyByteBuf buf) {
        return new DisorientedStatePacket(buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(DisorientedStatePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                DisorientationClientHandler.setEntityDisoriented(msg.entityId, msg.disoriented)
        ));
        ctx.setPacketHandled(true);
    }
}
