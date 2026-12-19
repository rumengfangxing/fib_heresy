package com.fib_heresy.client.model;

import com.fib_heresy.FibHeresy;
import com.fib_heresy.entity.ShadowHostEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

public class ShadowHostModel extends GeoModel<ShadowHostEntity> {
    private static final ResourceLocation MODEL =
            new ResourceLocation(FibHeresy.MOD_ID, "geo/entity/shadow_host.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/shadow_host.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(FibHeresy.MOD_ID, "animations/entity/shadow_host.animation.json");

    @Override
    public ResourceLocation getModelResource(ShadowHostEntity animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(ShadowHostEntity animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(ShadowHostEntity animatable) {
        return ANIMATION;
    }

    @Override
    public void setCustomAnimations(ShadowHostEntity animatable, long instanceId, AnimationState<ShadowHostEntity> animationState) {
        super.setCustomAnimations(animatable, instanceId, animationState);
        int charges = animatable.getDodgeCharges();
        setCoreVisible("shadow_core_1", charges >= 1);
        setCoreVisible("shadow_core_2", charges >= 2);
        setCoreVisible("shadow_core_3", charges >= 3);
    }

    private void setCoreVisible(String boneName, boolean visible) {
        CoreGeoBone bone = this.getAnimationProcessor().getBone(boneName);
        if (bone != null) {
            bone.setHidden(!visible);
        }
    }
}
