package com.fib_heresy.mixin.spore;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Fixes Spore's JEI recipe transfer slot registration in {@code JeiSporePlugin#registerRecipeTransferHandlers}:
 * <ul>
 *   <li>{@code SurgeryMenu}: changes {@code recipeSlotCount} from {@code 20} to {@code 16} so JEI
 *       fills only the 4x4 surgery grid (slots 36..51) without clearing the player's stitches
 *       (slot 52) or mutation agents (slots 53..55).</li>
 *   <li>{@code GraftingMenu}: changes {@code recipeSlotStart} from {@code 21} (the BlockEntity
 *       itemHandler index) to {@code 36} (the actual menu slot index) so JEI populates the 3
 *       grafting input slots (36..38) instead of dumping ingredients into player inventory slots
 *       21..23.</li>
 * </ul>
 * Uses {@code @ModifyConstant} with {@code require = 0} so JEI remains strictly optional at
 * compile time and runtime.
 */
@Mixin(targets = "com.Harbinger.Spore.Compat.JeiSporePlugin", remap = false)
public abstract class JeiSporePluginMixin {

    @ModifyConstant(
            method = "registerRecipeTransferHandlers",
            constant = @Constant(intValue = 20),
            require = 0
    )
    private int fibHeresy$fixSurgeryRecipeSlotCount(int original) {
        return 16;
    }

    @ModifyConstant(
            method = "registerRecipeTransferHandlers",
            constant = @Constant(intValue = 21),
            require = 0
    )
    private int fibHeresy$fixGraftingRecipeSlotStart(int original) {
        return 36;
    }
}
