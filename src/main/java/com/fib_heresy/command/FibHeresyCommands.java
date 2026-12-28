package com.fib_heresy.command;

import com.Harbinger.Spore.ExtremelySusThings.MatriarchDataStorage;
import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import com.fib_heresy.config.FibHeresyConfig;
import com.fib_heresy.util.MatriarchPerfStats;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Administrative diagnostic commands for FIB: Heresy ({@code /fibheresy perf}).
 */
public final class FibHeresyCommands {

    private FibHeresyCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("fibheresy")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("perf")
                        .executes(ctx -> showPerf(ctx.getSource()))
                        .then(Commands.literal("reset")
                                .executes(ctx -> resetPerf(ctx.getSource())))));
    }

    private static int resetPerf(CommandSourceStack source) {
        MatriarchPerfStats.reset();
        source.sendSuccess(() -> Component.literal("[fib_heresy] Matriarch IK performance counters reset."), false);
        return 1;
    }

    private static int showPerf(CommandSourceStack source) {
        FibHeresyConfig.MatriarchPerfProfile profile = FibHeresyConfig.getEffectivePerfProfile();
        boolean ikThrottle = FibHeresyConfig.isRemoteIkThrottleEnabled();
        long executed = MatriarchPerfStats.getServerIkExecuted();
        long skipped = MatriarchPerfStats.getServerIkSkipped();
        long total = executed + skipped;
        double savedPct = total > 0 ? (skipped * 100.0D / total) : 0.0D;

        List<Matriarch> loaded = new ArrayList<>();
        for (Matriarch m : new ArrayList<>(MatriarchDataStorage.MATRIARCH_LIST)) {
            if (m != null && !m.isRemoved() && m.isAlive()) {
                loaded.add(m);
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append(String.format(
                Locale.ROOT,
                "[fib_heresy] Profile=%s | RemoteIKThrottle=%s | ServerIK executed=%d, skipped=%d (%.1f%% saved) | LoadedMatriarchs=%d",
                profile.name(), ikThrottle, executed, skipped, savedPct, loaded.size()
        ));

        for (int i = 0; i < loaded.size(); i++) {
            Matriarch m = loaded.get(i);
            double distSq = MatriarchPerfStats.computeNearestPlayerDistSq(m);
            boolean active = MatriarchPerfStats.isMatriarchActive(m);
            int divisor = ikThrottle ? MatriarchPerfStats.computeIkDivisor(distSq, active) : 1;
            String distStr = Double.isInfinite(distSq) ? "none" : String.format(Locale.ROOT, "%.1fm", Math.sqrt(distSq));
            sb.append(String.format(
                    Locale.ROOT,
                    "\n  #%d [%s @ %.0f, %.0f, %.0f] nearestPlayer=%s active=%s -> IK %d Hz (1/%d)",
                    i + 1,
                    m.level().dimension().location(),
                    m.getX(), m.getY(), m.getZ(),
                    distStr,
                    active,
                    20 / divisor,
                    divisor
            ));
        }

        final String msg = sb.toString();
        source.sendSuccess(() -> Component.literal(msg), false);
        return loaded.size() + 1;
    }
}
