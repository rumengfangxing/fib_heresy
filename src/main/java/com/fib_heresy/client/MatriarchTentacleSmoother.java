package com.fib_heresy.client;

import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import com.Harbinger.Spore.Sentities.Matriarch.TentacleVectorHelper;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Client-side continuous linear interpolator for Spore {@link Matriarch} offensive tentacles.
 * <p>
 * Spore renders {@code clientTentacleVectors} directly at the latest packet positions with zero
 * sub-tick interpolation. When server broadcasts are throttled (e.g. 5–10 Hz instead of 20 Hz),
 * raw positions snap/twitch visibly. This smoother tracks packet arrivals per {@code (Matriarch, slot)}
 * and produces C0-continuous interpolated segment coordinates every render frame with zero per-frame
 * heap allocations on the hot path.
 */
public final class MatriarchTentacleSmoother {
    private static final long MIN_INTERVAL_NS = 55_000_000L;   // 55 ms (~1.1 ticks)
    private static final long MAX_INTERVAL_NS = 320_000_000L;  // 320 ms (~6.4 ticks)
    private static final long DEFAULT_INTERVAL_NS = 120_000_000L;
    private static final double SNAP_DISTANCE_SQ = 16.0D * 16.0D;

    private static final WeakHashMap<Matriarch, Map<Integer, SlotState>> STATES = new WeakHashMap<>();

    private MatriarchTentacleSmoother() {}

    public static final class Sample {
        public int count;
        public double[] x;
        public double[] y;
        public double[] z;
    }

    private static final class SlotState {
        List<TentacleVectorHelper> lastRawList;
        int count;
        double[] prevX = new double[0];
        double[] prevY = new double[0];
        double[] prevZ = new double[0];
        double[] targetX = new double[0];
        double[] targetY = new double[0];
        double[] targetZ = new double[0];
        final Sample out = new Sample();
        long lastPacketNanos;
        long smoothedIntervalNanos = DEFAULT_INTERVAL_NS;

        void ensureCapacity(int n) {
            if (prevX.length < n) {
                prevX = new double[n];
                prevY = new double[n];
                prevZ = new double[n];
                targetX = new double[n];
                targetY = new double[n];
                targetZ = new double[n];
                out.x = new double[n];
                out.y = new double[n];
                out.z = new double[n];
            }
        }
    }

    /**
     * Resolves the slot index for {@code tendrils} on {@code matriarch} by reference identity,
     * falling back to {@code -1} if unmatched.
     */
    public static int resolveSlot(Matriarch matriarch, List<TentacleVectorHelper> tendrils) {
        if (matriarch == null || tendrils == null) {
            return -1;
        }
        for (int slot : matriarch.getOffensiveTentacleSlots()) {
            if (matriarch.getMatriarchOffensiveTentacles(slot) == tendrils) {
                return slot;
            }
        }
        return -1;
    }

    /**
     * Returns smoothly interpolated world-space coordinates for every node in {@code tendrils}.
     * The returned {@link Sample} is reused per slot (valid until the next call for the same slot).
     */
    public static Sample sample(Matriarch matriarch, int slot, List<TentacleVectorHelper> tendrils) {
        int n = tendrils.size();
        Map<Integer, SlotState> perEntity = STATES.computeIfAbsent(matriarch, k -> new HashMap<>(8));
        SlotState state = perEntity.computeIfAbsent(slot, k -> new SlotState());

        long now = System.nanoTime();
        if (tendrils != state.lastRawList) {
            onNewPacket(state, tendrils, n, now);
        }

        double alpha;
        if (state.smoothedIntervalNanos <= 0L) {
            alpha = 1.0D;
        } else {
            double raw = (double) (now - state.lastPacketNanos) / (double) state.smoothedIntervalNanos;
            alpha = raw <= 0.0D ? 0.0D : (raw >= 1.0D ? 1.0D : raw);
        }

        state.out.count = n;
        for (int i = 0; i < n; i++) {
            double px = state.prevX[i];
            double py = state.prevY[i];
            double pz = state.prevZ[i];
            state.out.x[i] = px + (state.targetX[i] - px) * alpha;
            state.out.y[i] = py + (state.targetY[i] - py) * alpha;
            state.out.z[i] = pz + (state.targetZ[i] - pz) * alpha;
        }
        return state.out;
    }

    private static void onNewPacket(SlotState state, List<TentacleVectorHelper> tendrils, int n, long now) {
        boolean canBlend = state.lastRawList != null && state.count == n && n > 0;
        double currentAlpha = 1.0D;
        if (canBlend && state.smoothedIntervalNanos > 0L) {
            double raw = (double) (now - state.lastPacketNanos) / (double) state.smoothedIntervalNanos;
            currentAlpha = raw <= 0.0D ? 0.0D : (raw >= 1.0D ? 1.0D : raw);
        }

        if (canBlend) {
            // Check for sudden teleport / reset before blending
            for (int i = 0; i < n; i++) {
                Vec3 v = tendrils.get(i).vec3();
                if (v == null) {
                    canBlend = false;
                    break;
                }
                double cx = state.prevX[i] + (state.targetX[i] - state.prevX[i]) * currentAlpha;
                double cy = state.prevY[i] + (state.targetY[i] - state.prevY[i]) * currentAlpha;
                double cz = state.prevZ[i] + (state.targetZ[i] - state.prevZ[i]) * currentAlpha;
                double dx = v.x - cx;
                double dy = v.y - cy;
                double dz = v.z - cz;
                if (dx * dx + dy * dy + dz * dz > SNAP_DISTANCE_SQ) {
                    canBlend = false;
                    break;
                }
            }
        }

        state.ensureCapacity(n);

        if (canBlend) {
            // Snapshot current interpolated pose into prev for C0 continuity
            for (int i = 0; i < n; i++) {
                state.prevX[i] = state.prevX[i] + (state.targetX[i] - state.prevX[i]) * currentAlpha;
                state.prevY[i] = state.prevY[i] + (state.targetY[i] - state.prevY[i]) * currentAlpha;
                state.prevZ[i] = state.prevZ[i] + (state.targetZ[i] - state.prevZ[i]) * currentAlpha;
            }
            long measured = now - state.lastPacketNanos;
            if (measured >= 25_000_000L && measured <= 600_000_000L) {
                long clamped = Math.max(MIN_INTERVAL_NS, Math.min(MAX_INTERVAL_NS, measured));
                state.smoothedIntervalNanos = (state.smoothedIntervalNanos * 3L + clamped) / 4L;
            }
        } else {
            state.smoothedIntervalNanos = DEFAULT_INTERVAL_NS;
        }

        for (int i = 0; i < n; i++) {
            Vec3 v = tendrils.get(i).vec3();
            double vx = v != null ? v.x : 0.0D;
            double vy = v != null ? v.y : 0.0D;
            double vz = v != null ? v.z : 0.0D;
            state.targetX[i] = vx;
            state.targetY[i] = vy;
            state.targetZ[i] = vz;
            if (!canBlend) {
                state.prevX[i] = vx;
                state.prevY[i] = vy;
                state.prevZ[i] = vz;
            }
        }

        state.count = n;
        state.lastPacketNanos = now;
        state.lastRawList = tendrils;
    }
}
