package com.fib_heresy.client.model;

import com.fib_heresy.FibHeresy;
import com.fib_heresy.entity.ShadowHostEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * Uses Spore-style procedural setupAnim kinematics directly inside GeckoLib's setCustomAnimations:
 * crisp walk stride, predatory chase lunge, orbiting shadow cores tied to dodge charges,
 * and spinning void core.
 */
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
        float partialTick = animationState.getPartialTick();
        float age = animatable.tickCount + partialTick;
        float limbPos = animatable.walkAnimation.position(partialTick);
        float limbSpeed = Math.min(1.0F, animatable.walkAnimation.speed(partialTick) * 1.4F);
        boolean chasing = animatable.isChasing();
        float attackTime = animatable.getAttackAnim(partialTick);
        float swing = Mth.sin(attackTime * (float) Math.PI);

        EntityModelData modelData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        float headYaw = modelData != null ? modelData.netHeadYaw() * Mth.DEG_TO_RAD : 0.0F;
        float headPitch = modelData != null ? modelData.headPitch() * Mth.DEG_TO_RAD : 0.0F;

        float freq = chasing ? 0.92F : 0.62F;
        float stride = Mth.cos(limbPos * freq) * limbSpeed;
        float breath = Mth.sin(age * 0.08F);

        CoreGeoBone root = this.getAnimationProcessor().getBone("root");
        CoreGeoBone body = this.getAnimationProcessor().getBone("body");
        if (body != null) {
            float baseLean = chasing ? -0.40F : -0.10F;
            body.setRotX(baseLean - breath * 0.04F - swing * 0.35F);
            body.setRotZ(stride * (chasing ? 0.11F : 0.05F));
            if (root != null) {
                root.setPosY(breath * 0.7F + Math.abs(Mth.sin(limbPos * freq)) * limbSpeed * (chasing ? 1.8F : 0.9F));
            }
        }

        CoreGeoBone head = this.getAnimationProcessor().getBone("head");
        if (head != null) {
            head.setRotY(headYaw);
            head.setRotX(headPitch + (chasing ? 0.32F : 0.08F));
            head.setRotZ(Mth.sin(age * 0.05F) * 0.04F);
        }

        CoreGeoBone voidCore = this.getAnimationProcessor().getBone("void_core");
        if (voidCore != null) {
            float spinSpeed = chasing ? 0.18F : 0.06F;
            voidCore.setRotY(age * spinSpeed);
            float pulse = (chasing ? 1.15F : 1.0F) + breath * 0.12F;
            voidCore.setScaleX(pulse);
            voidCore.setScaleY(pulse);
            voidCore.setScaleZ(pulse);
        }

        CoreGeoBone rightLeg = this.getAnimationProcessor().getBone("right_leg");
        CoreGeoBone leftLeg = this.getAnimationProcessor().getBone("left_leg");
        float legAmp = chasing ? 1.10F : 0.80F;
        if (rightLeg != null) {
            rightLeg.setRotX(stride * legAmp);
        }
        if (leftLeg != null) {
            leftLeg.setRotX(-stride * legAmp);
        }

        CoreGeoBone rightArm = this.getAnimationProcessor().getBone("right_arm");
        CoreGeoBone leftArm = this.getAnimationProcessor().getBone("left_arm");
        if (rightArm != null) {
            if (chasing) {
                rightArm.setRotX(1.30F + stride * 0.42F + swing * 0.95F);
                rightArm.setRotZ(0.20F);
            } else {
                rightArm.setRotX(-stride * 0.70F + breath * 0.06F + swing * 1.1F);
                rightArm.setRotZ(0.08F + breath * 0.03F);
            }
        }
        if (leftArm != null) {
            if (chasing) {
                leftArm.setRotX(1.22F - stride * 0.42F + swing * 0.85F);
                leftArm.setRotZ(-0.20F);
            } else {
                leftArm.setRotX(stride * 0.70F - breath * 0.06F + swing * 0.95F);
                leftArm.setRotZ(-0.08F - breath * 0.03F);
            }
        }

        // Orbiting shadow cores directly encode remaining dodge charges (0..3)
        animateCore("shadow_core_1", charges >= 1, age, 0.0F);
        animateCore("shadow_core_2", charges >= 2, age, 2.094F);
        animateCore("shadow_core_3", charges >= 3, age, 4.188F);
    }

    private void animateCore(String boneName, boolean visible, float age, float phase) {
        CoreGeoBone bone = this.getAnimationProcessor().getBone(boneName);
        if (bone == null) {
            return;
        }
        bone.setHidden(!visible);
        if (visible) {
            float angle = age * 0.09F + phase;
            bone.setPosX(Mth.cos(angle) * 2.1F);
            bone.setPosY(Mth.sin(angle * 1.3F) * 2.4F);
            bone.setPosZ(Mth.sin(angle) * 1.8F);
            bone.setRotY(age * 0.12F + phase);
        }
    }
}
