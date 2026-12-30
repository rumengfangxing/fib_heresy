package com.fib_heresy.util;

import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lightweight distance-tiered IK throttling policy and runtime diagnostics counters
 * for Spore {@link Matriarch}.
 */
public final class MatriarchPerfStats {

    public static final double MID_RANGE_DIST_SQ = 64.0D * 64.0D;
    public static final double FAR_RANGE_DIST_SQ = 96.0D * 96.0D;

    private static final AtomicLong SERVER_IK_EXECUTED = new AtomicLong();
    private static final AtomicLong SERVER_IK_SKIPPED = new AtomicLong();

    private MatriarchPerfStats() {
    }

    public static double computeNearestPlayerDistSq(Matriarch matriarch) {
        List<? extends Player> players = matriarch.level().players();
        if (players.isEmpty()) {
            return Double.POSITIVE_INFINITY;
        }
        double minDistSq = Double.POSITIVE_INFINITY;
        for (int i = 0, size = players.size(); i < size; i++) {
            Player player = players.get(i);
            if (player == null || player.isRemoved()) {
                continue;
            }
            double distSq = player.distanceToSqr(matriarch);
            if (distSq < minDistSq) {
                minDistSq = distSq;
            }
        }
        return minDistSq;
    }

    public static boolean isMatriarchActive(Matriarch matriarch) {
        return !matriarch.isAlive()
                || matriarch.tickCount < 40
                || matriarch.getSpawnTick() > 0
                || matriarch.hurtTime > 0
                || matriarch.getTarget() != null;
    }

    /**
     * Returns the IK update tick divisor for a Matriarch:
     * <ul>
     *   <li>{@code 1} (20 Hz): active combat/spawning, or player within 64 blocks.</li>
     *   <li>{@code 2} (10 Hz): idle, nearest player 64–96 blocks away.</li>
     *   <li>{@code 4} (5 Hz): idle, no player within 96 blocks.</li>
     * </ul>
     */
    public static int computeIkDivisor(double nearestPlayerDistSq, boolean active) {
        if (active || nearestPlayerDistSq <= MID_RANGE_DIST_SQ) {
            return 1;
        }
        if (nearestPlayerDistSq <= FAR_RANGE_DIST_SQ) {
            return 2;
        }
        return 4;
    }

    public static void recordIkExecuted(boolean isClientSide) {
        if (!isClientSide) {
            SERVER_IK_EXECUTED.incrementAndGet();
        }
    }

    public static void recordIkSkipped(boolean isClientSide) {
        if (!isClientSide) {
            SERVER_IK_SKIPPED.incrementAndGet();
        }
    }

    public static long getServerIkExecuted() {
        return SERVER_IK_EXECUTED.get();
    }

    public static long getServerIkSkipped() {
        return SERVER_IK_SKIPPED.get();
    }

    public static void reset() {
        SERVER_IK_EXECUTED.set(0L);
        SERVER_IK_SKIPPED.set(0L);
    }
}
