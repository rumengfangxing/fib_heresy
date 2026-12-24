package com.fib_heresy.client.renderer;

import com.fib_heresy.entity.HallucinogenicGasEntity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/**
 * Mirrors Spore's {@code ScentEntityRenderer}: the gas cloud is rendered purely via pale-pink
 * particles emitted by {@link HallucinogenicGasEntity#aiStep()}.
 */
public class HallucinogenicGasRenderer extends EntityRenderer<HallucinogenicGasEntity> {
    private static final ResourceLocation BLANK =
            new ResourceLocation("spore", "textures/entity/empty.png");

    public HallucinogenicGasRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(HallucinogenicGasEntity entity) {
        return BLANK;
    }
}
