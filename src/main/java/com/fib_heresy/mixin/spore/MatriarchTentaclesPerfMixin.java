package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.ExtremelySusThings.Package.MatriarchSyncTentaclesPackage;
import com.Harbinger.Spore.ExtremelySusThings.SporePacketHandler;
import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import com.Harbinger.Spore.Sentities.Matriarch.MatriarchOffensiveTentacles;
import com.Harbinger.Spore.Sentities.Matriarch.TentacleVectorHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Spore 2.2.1 / 2.2.1a network & GC hotfix for {@link MatriarchOffensiveTentacles#syncTentacles}:
 * <ol>
 *   <li>Throttles packet broadcasts from 160/sec/player (8 tentacles * 20 tps) down to every 2 ticks
 *       while active (10 Hz) and every 4 ticks while idle (5 Hz), staggered by tentacle slot.
 *       Paired with client-side continuous interpolation in {@code MatriarchTentacleSmoother} so
 *       tentacles animate smoothly at full display refresh rate with 50%–75% fewer packets.</li>
 *   <li>Reduces broadcast radius from 1,024 blocks ({@code distanceTo}) to 256 blocks
 *       ({@code distanceToSqr <= 65536.0}, zero {@code Math.sqrt}).</li>
 *   <li>Skips allocating {@code TentacleVectorHelper} lists entirely when no player is within range.</li>
 * </ol>
 */
@Mixin(value = MatriarchOffensiveTentacles.class, remap = false)
public abstract class MatriarchTentaclesPerfMixin {

    @Unique
    private static final double FIB_HERESY$SYNC_RANGE_SQ = 256.0 * 256.0;

    @Shadow
    @Final
    protected Matriarch matriarch;

    @Shadow
    @Final
    protected int slot;

    @Shadow
    @Final
    protected List<Vec3> entities;

    @Shadow
    @Final
    protected Map<Integer, Integer> segmentEffectIds;

    @Shadow
    private int attackTicks;

    @Shadow
    private int activeTicks;

    @Shadow
    private LivingEntity lockedTarget;

    @Inject(method = "syncTentacles", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$throttledSyncTentacles(CallbackInfo ci) {
        ci.cancel();
        Level level = this.matriarch.level();
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        boolean active = this.activeTicks > 0 || this.attackTicks > 0 || this.lockedTarget != null;
        int interval = active ? 2 : 4;
        if (((this.matriarch.tickCount + this.slot) % interval) != 0) {
            return;
        }
        List<ServerPlayer> players = serverLevel.players();
        if (players.isEmpty()) {
            return;
        }

        Vec3 origin = this.matriarch.position();
        List<ServerPlayer> recipients = null;
        for (ServerPlayer player : players) {
            if (player.position().distanceToSqr(origin) <= FIB_HERESY$SYNC_RANGE_SQ) {
                if (recipients == null) {
                    recipients = new ArrayList<>(4);
                }
                recipients.add(player);
            }
        }
        if (recipients == null) {
            return;
        }

        int size = this.entities.size();
        List<TentacleVectorHelper> helpers = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            helpers.add(new TentacleVectorHelper(this.entities.get(i), this.segmentEffectIds.getOrDefault(i, -1)));
        }
        MatriarchSyncTentaclesPackage packet = new MatriarchSyncTentaclesPackage(this.matriarch.getId(), this.slot, helpers);
        for (ServerPlayer player : recipients) {
            SporePacketHandler.sendToClient(packet, player);
        }
    }
}
