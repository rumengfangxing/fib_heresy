package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Sentities.BaseEntities.HohlMultipart;
import com.fib_heresy.entity.CinderfresserEntity;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Grants native fire &amp; lava immunity (and suppresses the burning flame overlay on both client
 * and server) to {@link HohlMultipart} body segments belonging to a {@link CinderfresserEntity}.
 */
@Mixin(HohlMultipart.class)
public abstract class HohlMultipartMixin extends LivingEntity {

    protected HohlMultipartMixin(EntityType<? extends LivingEntity> entityType, Level level) {
        super(entityType, level);
    }

    @Unique
    private boolean fibHeresy$belongsToCinderfresser() {
        Level level = this.level();
        Entity cursor = this;
        for (int hops = 0; hops < 16 && cursor instanceof HohlMultipart hm; hops++) {
            Entity parent = null;
            int parentId = hm.getParentIntId();
            if (parentId != -1) {
                parent = level.getEntity(parentId);
            }
            if (parent == null) {
                parent = hm.getParentSafe();
            }
            if (parent instanceof CinderfresserEntity) {
                return true;
            }
            cursor = parent;
        }
        return false;
    }

    @Override
    public boolean fireImmune() {
        return this.fibHeresy$belongsToCinderfresser() || super.fireImmune();
    }

    @Override
    public boolean displayFireAnimation() {
        return !this.fibHeresy$belongsToCinderfresser() && super.displayFireAnimation();
    }

    @Inject(
            method = "isInvulnerableTo(Lnet/minecraft/world/damagesource/DamageSource;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void fibHeresy$cinderSegmentFireInvulnerability(
            DamageSource source,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (source.is(DamageTypeTags.IS_FIRE) && this.fibHeresy$belongsToCinderfresser()) {
            cir.setReturnValue(true);
        }
    }
}
