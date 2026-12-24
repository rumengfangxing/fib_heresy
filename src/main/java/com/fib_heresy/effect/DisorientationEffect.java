package com.fib_heresy.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * 迷乱 (Disorientation) — Hallucinogenic fungal effect.
 * Players suffer visual distortion + pale-pink haze while their camera detaches and hops
 * across nearby infected or similarly disoriented entities (without blocking player inputs).
 * Non-player mobs pause their AI until the effect expires.
 */
public class DisorientationEffect extends MobEffect {
    public static final int EFFECT_COLOR = 0xE8A0BF;

    public DisorientationEffect() {
        super(MobEffectCategory.HARMFUL, EFFECT_COLOR);
    }
}
