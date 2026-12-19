package com.fib_heresy.client.renderer;

import com.fib_heresy.client.layer.ShadowHostAfterimageLayer;
import com.fib_heresy.client.layer.ShadowHostGlowLayer;
import com.fib_heresy.client.model.ShadowHostModel;
import com.fib_heresy.entity.ShadowHostEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public class ShadowHostRenderer extends GeoEntityRenderer<ShadowHostEntity> {
    public ShadowHostRenderer(EntityRendererProvider.Context context) {
        super(context, new ShadowHostModel());
        this.shadowRadius = 0.65F;
        this.addRenderLayer(new ShadowHostGlowLayer(this));
        this.addRenderLayer(new ShadowHostAfterimageLayer(this));
    }
}
