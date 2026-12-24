package com.fib_heresy.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/**
 * 1:1 recolored counterpart to Spore's {@code SporeParticle} ({@code spore_4.png}),
 * matching its translucent sprite size, slow drift, and smooth fade-out.
 */
public class HallucinogenicSporeParticle extends TextureSheetParticle {
    protected HallucinogenicSporeParticle(ClientLevel level, double x, double y, double z,
                                          double xd, double yd, double zd, SpriteSet sprites) {
        super(level, x, y, z, xd, yd, zd);
        this.friction = 0.96F;
        this.xd = xd * 0.25D + (this.random.nextDouble() - 0.5D) * 0.02D;
        this.yd = yd * 0.25D + 0.015D + this.random.nextDouble() * 0.015D;
        this.zd = zd * 0.25D + (this.random.nextDouble() - 0.5D) * 0.02D;
        this.quadSize = 0.14F + this.random.nextFloat() * 0.08F;
        this.lifetime = 32 + this.random.nextInt(24);
        this.hasPhysics = true;
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        float lifeRatio = (float) this.age / (float) Math.max(1, this.lifetime);
        this.alpha = Math.max(0.0F, 0.85F * (1.0F - lifeRatio * lifeRatio));
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double xd, double yd, double zd) {
            return new HallucinogenicSporeParticle(level, x, y, z, xd, yd, zd, this.sprites);
        }
    }
}
