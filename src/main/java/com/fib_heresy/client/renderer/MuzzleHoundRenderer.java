package com.fib_heresy.client.renderer;

import com.fib_heresy.client.layer.MuzzleHoundGlowLayer;
import com.fib_heresy.client.model.MuzzleHoundModel;
import com.fib_heresy.entity.MuzzleHoundEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public class MuzzleHoundRenderer extends GeoEntityRenderer<MuzzleHoundEntity> {
    public MuzzleHoundRenderer(EntityRendererProvider.Context context) {
        super(context, new MuzzleHoundModel());
        this.shadowRadius = 0.52F;
        this.addRenderLayer(new MuzzleHoundGlowLayer(this));
    }
}
