package com.fib_heresy.client.model;

import com.fib_heresy.FibHeresy;
import com.fib_heresy.entity.MuzzleHoundEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * Spore-style procedural quadruped kinematics for the Muzzle Hound (铁嘴菌犬).
 * All legs remain children of {@code body} so crouch windups and breathing never detach joints;
 * vertical gallop bounce is applied to {@code root}.
 */
public class MuzzleHoundModel extends GeoModel<MuzzleHoundEntity> {
    private static final ResourceLocation MODEL =
            new ResourceLocation(FibHeresy.MOD_ID, "geo/entity/muzzle_hound.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FibHeresy.MOD_ID, "textures/entity/muzzle_hound.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(FibHeresy.MOD_ID, "animations/entity/muzzle_hound.animation.json");

    @Override
    public ResourceLocation getModelResource(MuzzleHoundEntity animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(MuzzleHoundEntity animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(MuzzleHoundEntity animatable) {
        return ANIMATION;
    }

    @Override
    public void setCustomAnimations(MuzzleHoundEntity animatable, long instanceId, AnimationState<MuzzleHoundEntity> animationState) {
        super.setCustomAnimations(animatable, instanceId, animationState);

        float partialTick = animationState.getPartialTick();
        float age = animatable.tickCount + partialTick;
        float limbPos = animatable.walkAnimation.position(partialTick);
        float limbSpeed = Math.min(1.0F, animatable.walkAnimation.speed(partialTick) * 1.6F);
        boolean chasing = animatable.isChasing();
        boolean windingUp = animatable.isWindingUp();
        boolean frenzied = animatable.isFrenzied();
        float attackTime = animatable.getAttackAnim(partialTick);
        float bite = Mth.sin(attackTime * (float) Math.PI);

        EntityModelData modelData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        float headYaw = modelData != null ? modelData.netHeadYaw() * Mth.DEG_TO_RAD : 0.0F;
        float headPitch = modelData != null ? modelData.headPitch() * Mth.DEG_TO_RAD : 0.0F;

        float freq = chasing ? 1.05F : 0.68F;
        float stride = Mth.cos(limbPos * freq) * limbSpeed;
        float breath = Mth.sin(age * (frenzied ? 0.24F : 0.11F));
        float tremor = frenzied ? Mth.sin(age * 1.7F) * 0.045F : 0.0F;

        CoreGeoBone root = this.getAnimationProcessor().getBone("root");
        if (root != null) {
            if (windingUp) {
                root.setPosY(-1.6F + tremor * 8.0F);
            } else {
                float bounce = Math.abs(Mth.sin(limbPos * freq)) * limbSpeed * (chasing ? 1.15F : 0.55F);
                root.setPosY(bounce);
            }
        }

        CoreGeoBone body = this.getAnimationProcessor().getBone("body");
        if (body != null) {
            float pitch = windingUp ? 0.24F : (chasing ? -0.08F : 0.0F);
            body.setRotX(pitch + breath * (frenzied ? 0.045F : 0.025F) - bite * 0.18F);
            body.setRotZ(stride * (chasing ? 0.07F : 0.035F) + tremor * 0.6F);
        }

        CoreGeoBone head = this.getAnimationProcessor().getBone("head");
        if (head != null) {
            head.setRotY(headYaw + tremor * 1.8F);
            head.setRotX(headPitch + (windingUp ? -0.20F : (chasing ? 0.12F : 0.0F)) + bite * 0.22F);
            head.setRotZ(tremor * 1.4F + (chasing ? Mth.sin(age * 0.14F) * 0.05F : 0.0F));
        }

        CoreGeoBone jaw = this.getAnimationProcessor().getBone("jaw");
        if (jaw != null) {
            // Jaw snaps open inside the fixed iron muzzle cage
            float open = 0.08F + Math.abs(breath) * (frenzied ? 0.18F : 0.08F)
                    + (windingUp ? 0.30F : 0.0F) + bite * 0.38F;
            jaw.setRotX(-Math.min(0.55F, open));
        }

        CoreGeoBone tail = this.getAnimationProcessor().getBone("tail");
        if (tail != null) {
            tail.setRotY(Mth.sin(age * (frenzied ? 0.55F : 0.20F)) * (chasing ? 0.32F : 0.14F));
            tail.setRotX(chasing ? 0.22F : -0.18F);
        }

        CoreGeoBone legFL = this.getAnimationProcessor().getBone("leg_fl");
        CoreGeoBone legFR = this.getAnimationProcessor().getBone("leg_fr");
        CoreGeoBone legBL = this.getAnimationProcessor().getBone("leg_bl");
        CoreGeoBone legBR = this.getAnimationProcessor().getBone("leg_br");

        if (windingUp) {
            if (legFL != null) legFL.setRotX(-0.55F);
            if (legFR != null) legFR.setRotX(-0.55F);
            if (legBL != null) legBL.setRotX(0.45F);
            if (legBR != null) legBR.setRotX(0.45F);
        } else if (chasing) {
            // Bounding gallop pairing front legs together against hind legs
            float amp = 1.05F;
            if (legFL != null) legFL.setRotX(stride * amp);
            if (legFR != null) legFR.setRotX(stride * amp * 0.92F + 0.15F * limbSpeed);
            if (legBL != null) legBL.setRotX(-stride * amp);
            if (legBR != null) legBR.setRotX(-stride * amp * 0.92F - 0.15F * limbSpeed);
        } else {
            // Diagonal trot
            float amp = 0.85F;
            if (legFL != null) legFL.setRotX(stride * amp);
            if (legBR != null) legBR.setRotX(stride * amp);
            if (legFR != null) legFR.setRotX(-stride * amp);
            if (legBL != null) legBL.setRotX(-stride * amp);
        }
    }
}
