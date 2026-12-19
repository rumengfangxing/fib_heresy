package com.fib_heresy.client.model;

import com.fib_heresy.FibHeresy;
import com.fib_heresy.entity.ShadowStalkerEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * Uses Spore-style procedural setupAnim kinematics directly inside GeckoLib's setCustomAnimations
 * so head tracking, idle breathing, walk stride, and predatory chase lunging never freeze or slide.
 */
public class ShadowStalkerModel extends GeoModel<ShadowStalkerEntity> {
    private static final ResourceLocation MODEL =
            new ResourceLocation(FibHeresy.MOD_ID, "geo/entity/shadow_stalker.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/shadow_stalker.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(FibHeresy.MOD_ID, "animations/entity/shadow_stalker.animation.json");

    @Override
    public ResourceLocation getModelResource(ShadowStalkerEntity animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(ShadowStalkerEntity animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(ShadowStalkerEntity animatable) {
        return ANIMATION;
    }

    @Override
    public void setCustomAnimations(ShadowStalkerEntity animatable, long instanceId, AnimationState<ShadowStalkerEntity> animationState) {
        super.setCustomAnimations(animatable, instanceId, animationState);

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

        float freq = chasing ? 0.95F : 0.6662F;
        float stride = Mth.cos(limbPos * freq) * limbSpeed;
        float breath = Mth.sin(age * 0.09F);

        CoreGeoBone root = this.getAnimationProcessor().getBone("root");
        CoreGeoBone body = this.getAnimationProcessor().getBone("body");
        if (body != null) {
            float baseLean = chasing ? -0.38F : -0.10F;
            body.setRotX(baseLean - breath * 0.04F - swing * 0.35F);
            body.setRotZ(stride * (chasing ? 0.10F : 0.05F));
            if (root != null) {
                root.setPosY(Math.abs(Mth.sin(limbPos * freq)) * limbSpeed * (chasing ? 1.4F : 0.8F));
            }
        }

        CoreGeoBone head = this.getAnimationProcessor().getBone("head");
        if (head != null) {
            head.setRotY(headYaw);
            head.setRotX(headPitch + (chasing ? 0.30F : 0.08F));
            head.setRotZ(Mth.sin(age * 0.06F) * 0.04F);
        }

        CoreGeoBone jawLeft = this.getAnimationProcessor().getBone("jaw_left");
        CoreGeoBone jawRight = this.getAnimationProcessor().getBone("jaw_right");
        float jawOpen = (chasing ? 0.42F : 0.10F) + Math.abs(breath) * 0.10F + swing * 0.35F;
        if (jawLeft != null) {
            jawLeft.setRotZ(-jawOpen);
        }
        if (jawRight != null) {
            jawRight.setRotZ(jawOpen);
        }

        CoreGeoBone rightLeg = this.getAnimationProcessor().getBone("right_leg");
        CoreGeoBone leftLeg = this.getAnimationProcessor().getBone("left_leg");
        float legAmp = chasing ? 1.15F : 0.85F;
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
                rightArm.setRotX(1.22F + stride * 0.38F + swing * 0.95F);
                rightArm.setRotZ(0.18F);
            } else {
                rightArm.setRotX(-stride * 0.72F + breath * 0.05F + swing * 1.15F);
                rightArm.setRotZ(0.06F + breath * 0.03F);
            }
        }
        if (leftArm != null) {
            if (chasing) {
                leftArm.setRotX(1.05F - stride * 0.38F + swing * 0.45F);
                leftArm.setRotZ(-0.18F);
            } else {
                leftArm.setRotX(stride * 0.72F - breath * 0.05F + swing * 0.35F);
                leftArm.setRotZ(-0.06F - breath * 0.03F);
            }
        }
    }
}
