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
 * Uses a natural diagonal trot/run cycle with restrained swing angles so legs never splay
 * horizontally or rock like a seesaw.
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
        float limbSpeed = Mth.clamp(animatable.walkAnimation.speed(partialTick), 0.0F, 1.0F);
        boolean chasing = animatable.isChasing();
        boolean windingUp = animatable.isWindingUp();
        boolean frenzied = animatable.isFrenzied();
        float attackTime = animatable.getAttackAnim(partialTick);
        float bite = Mth.sin(attackTime * (float) Math.PI);

        EntityModelData modelData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        float headYaw = modelData != null ? modelData.netHeadYaw() * Mth.DEG_TO_RAD : 0.0F;
        float headPitch = modelData != null ? modelData.headPitch() * Mth.DEG_TO_RAD : 0.0F;

        float freq = chasing ? 0.85F : 0.6662F;
        float stride = Mth.cos(limbPos * freq) * limbSpeed;
        float breath = Mth.sin(age * (frenzied ? 0.22F : 0.10F));
        float tremor = frenzied ? Mth.sin(age * 1.5F) * 0.03F : 0.0F;

        CoreGeoBone root = this.getAnimationProcessor().getBone("root");
        if (root != null) {
            if (windingUp) {
                root.setPosY(-0.9F + tremor * 5.0F);
            } else {
                float bounce = Math.abs(Mth.sin(limbPos * freq)) * limbSpeed * (chasing ? 0.55F : 0.30F);
                root.setPosY(bounce);
            }
        }

        CoreGeoBone body = this.getAnimationProcessor().getBone("body");
        if (body != null) {
            float pitch = windingUp ? -0.14F : (chasing ? -0.06F : 0.0F);
            body.setRotX(pitch + breath * (frenzied ? 0.03F : 0.018F) - bite * 0.10F);
            body.setRotZ(stride * (chasing ? 0.045F : 0.025F) + tremor * 0.4F);
        }

        CoreGeoBone head = this.getAnimationProcessor().getBone("head");
        if (head != null) {
            head.setRotY(headYaw + tremor * 1.3F);
            head.setRotX(headPitch + (windingUp ? 0.18F : (chasing ? 0.08F : 0.0F)) + bite * 0.16F);
            head.setRotZ(tremor + (chasing ? Mth.sin(age * 0.12F) * 0.035F : 0.0F));
        }

        CoreGeoBone jaw = this.getAnimationProcessor().getBone("jaw");
        if (jaw != null) {
            float open = 0.06F + Math.abs(breath) * (frenzied ? 0.14F : 0.06F)
                    + (windingUp ? 0.24F : 0.0F) + bite * 0.32F;
            jaw.setRotX(-Math.min(0.45F, open));
        }

        CoreGeoBone tail = this.getAnimationProcessor().getBone("tail");
        if (tail != null) {
            tail.setRotY(Mth.sin(age * (frenzied ? 0.45F : 0.18F)) * (chasing ? 0.24F : 0.12F));
            tail.setRotX(chasing ? 0.16F : -0.12F);
        }

        CoreGeoBone legFL = this.getAnimationProcessor().getBone("leg_fl");
        CoreGeoBone legFR = this.getAnimationProcessor().getBone("leg_fr");
        CoreGeoBone legBL = this.getAnimationProcessor().getBone("leg_bl");
        CoreGeoBone legBR = this.getAnimationProcessor().getBone("leg_br");

        if (windingUp) {
            // Subtle planted crouch without splaying legs horizontally
            if (legFL != null) legFL.setRotX(-0.26F);
            if (legFR != null) legFR.setRotX(-0.26F);
            if (legBL != null) legBL.setRotX(0.24F);
            if (legBR != null) legBR.setRotX(0.24F);
        } else {
            // Consistent diagonal wolf trot/run cycle (never scissor-gallops)
            float amp = chasing ? 0.78F : 0.62F;
            if (legFL != null) legFL.setRotX(stride * amp);
            if (legBR != null) legBR.setRotX(stride * amp);
            if (legFR != null) legFR.setRotX(-stride * amp);
            if (legBL != null) legBL.setRotX(-stride * amp);
        }
    }
}
