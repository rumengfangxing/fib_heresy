package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.ExtremelySusThings.MatriarchDataStorage;
import com.Harbinger.Spore.Sentities.Matriarch.Matriarch;
import com.Harbinger.Spore.Sentities.Matriarch.MatriarchNeocortex.AreaOfInterest;
import com.Harbinger.Spore.Sentities.Matriarch.MatriarchNeocortex.Decision;
import com.Harbinger.Spore.Sentities.Matriarch.MatriarchNeocortex.MatriarchExperimentingEnvironment;
import com.Harbinger.Spore.Sentities.Matriarch.MatriarchNeocortex.NeocortexNeuron;
import com.Harbinger.Spore.Sentities.Matriarch.MatriarchNeocortex.NeocortexSynapse;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Spore 2.2.1 / 2.2.1a memory-safety hotfix for {@link MatriarchDataStorage}:
 * <ol>
 *   <li>Deduplicates and prunes removed/dead entities in {@code MATRIARCH_LIST} to prevent strong
 *       entity reference leaks.</li>
 *   <li>Caps unbounded static Neocortex maps ({@code neurons}, {@code synapses}, {@code decisions},
 *       {@code experimentingEnvironmentMap}, {@code interestAreas}) with lightweight eviction so
 *       8GB RAM clients/servers do not suffer heap & NBT save bloat over long sessions.</li>
 * </ol>
 */
@Mixin(value = MatriarchDataStorage.class, remap = false)
public abstract class MatriarchStoragePerfMixin {

    @Unique
    private static final int FIB_HERESY$MAX_NEURONS = 128;
    @Unique
    private static final int FIB_HERESY$MAX_SYNAPSES = 256;
    @Unique
    private static final int FIB_HERESY$MAX_DECISIONS = 64;
    @Unique
    private static final int FIB_HERESY$MAX_ENVS = 16;
    @Unique
    private static final int FIB_HERESY$MAX_AREAS = 32;

    @Shadow
    @Final
    public static List<Matriarch> MATRIARCH_LIST;

    @Shadow
    @Final
    protected static Map<UUID, NeocortexSynapse> synapses;

    @Shadow
    @Final
    protected static Map<UUID, NeocortexNeuron> neurons;

    @Shadow
    @Final
    protected static Map<UUID, MatriarchExperimentingEnvironment> experimentingEnvironmentMap;

    @Shadow
    @Final
    protected static Map<UUID, Decision> decisions;

    @Shadow
    @Final
    protected static Map<UUID, AreaOfInterest> interestAreas;

    @Unique
    private static <K, V> void fibHeresy$evictToCap(Map<K, V> map, int maxEntries) {
        if (map.size() < maxEntries) {
            return;
        }
        Iterator<K> it = map.keySet().iterator();
        while (map.size() >= maxEntries && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    @Inject(method = "addMatriarch", at = @At("HEAD"), cancellable = true, require = 0)
    private static void fibHeresy$dedupeAndPruneMatriarchs(Matriarch matriarch, CallbackInfo ci) {
        MATRIARCH_LIST.removeIf(m -> m == null || m.isRemoved());
        if (matriarch == null || matriarch.isRemoved() || MATRIARCH_LIST.contains(matriarch)) {
            ci.cancel();
        }
    }

    @Inject(method = "addNeuron", at = @At("HEAD"), require = 0)
    private void fibHeresy$capNeurons(NeocortexNeuron request, CallbackInfo ci) {
        fibHeresy$evictToCap(neurons, FIB_HERESY$MAX_NEURONS);
    }

    @Inject(method = "addSynapse", at = @At("HEAD"), require = 0)
    private void fibHeresy$capSynapses(NeocortexSynapse request, CallbackInfo ci) {
        fibHeresy$evictToCap(synapses, FIB_HERESY$MAX_SYNAPSES);
    }

    @Inject(method = "addDecision", at = @At("HEAD"), require = 0)
    private void fibHeresy$capDecisions(Decision request, CallbackInfo ci) {
        fibHeresy$evictToCap(decisions, FIB_HERESY$MAX_DECISIONS);
    }

    @Inject(method = "addNewExperimentArea", at = @At("HEAD"), require = 0)
    private void fibHeresy$capExperimentAreas(MatriarchExperimentingEnvironment area, CallbackInfo ci) {
        fibHeresy$evictToCap(experimentingEnvironmentMap, FIB_HERESY$MAX_ENVS);
    }

    @Inject(method = "addArea", at = @At("HEAD"), require = 0)
    private void fibHeresy$capInterestAreas(AreaOfInterest request, CallbackInfo ci) {
        fibHeresy$evictToCap(interestAreas, FIB_HERESY$MAX_AREAS);
    }
}
