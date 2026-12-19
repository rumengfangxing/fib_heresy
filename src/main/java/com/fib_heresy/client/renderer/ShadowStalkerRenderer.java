package com.fib_heresy.client.renderer;

import com.fib_heresy.client.layer.ShadowStalkerGlowLayer;
import com.fib_heresy.client.model.ShadowStalkerModel;
import com.fib_heresy.entity.ShadowStalkerEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public class ShadowStalkerRenderer extends GeoEntityRenderer<ShadowStalkerEntity> {
    public ShadowStalkerRenderer(EntityRendererProvider.Context context) {
        super(context, new ShadowStalkerModel());
        this.shadowRadius = 0.55F;
        this.addRenderLayer(new ShadowStalkerGlowLayer(this));
    }
}
