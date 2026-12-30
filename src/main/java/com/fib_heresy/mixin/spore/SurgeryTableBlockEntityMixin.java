package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.SBlockEntities.SurgeryTableBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Standardizes Spore's {@link SurgeryTableBlockEntity} inventory semantics:
 * <ul>
 *   <li>Stops {@code serverTick} from materializing virtual recipe outputs into real
 *       {@link ItemStackHandler} slots 20 and 24 (output previews are managed by virtual
 *       {@code ResultContainer} slots inside {@code SurgeryMenu} and {@code GraftingMenu}).</li>
 *   <li>Prevents breaking the block ({@link #fibHeresy$safeDrops}) from dropping phantom
 *       crafted outputs from slots 20 or 24.</li>
 *   <li>Wraps sided {@link ForgeCapabilities#ITEM_HANDLER} access (hoppers/pipes/funnels)
 *       so external automation cannot insert into or extract from output slots 20 and 24.</li>
 * </ul>
 */
@Mixin(value = SurgeryTableBlockEntity.class, remap = false)
public abstract class SurgeryTableBlockEntityMixin {

    @Shadow
    @Final
    public ItemStackHandler itemHandler;

    @Unique
    private LazyOptional<IItemHandler> fibHeresy$sidedItemHandler = LazyOptional.empty();

    @Inject(method = "updateOutputSlot", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$keepSurgeryOutputVirtual(CallbackInfo ci) {
        ci.cancel();
        if (!this.itemHandler.getStackInSlot(SurgeryTableBlockEntity.OUTPUT_SLOT).isEmpty()) {
            this.itemHandler.setStackInSlot(SurgeryTableBlockEntity.OUTPUT_SLOT, ItemStack.EMPTY);
        }
    }

    @Inject(method = "updateSecondOutputSlot", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$keepGraftingOutputVirtual(CallbackInfo ci) {
        ci.cancel();
        if (!this.itemHandler.getStackInSlot(SurgeryTableBlockEntity.GRATING_OUTPUT).isEmpty()) {
            this.itemHandler.setStackInSlot(SurgeryTableBlockEntity.GRATING_OUTPUT, ItemStack.EMPTY);
        }
    }

    @Inject(method = "drops", at = @At("HEAD"), cancellable = true, require = 0)
    private void fibHeresy$safeDrops(CallbackInfo ci) {
        ci.cancel();
        SurgeryTableBlockEntity self = (SurgeryTableBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null) {
            return;
        }
        double x = self.getBlockPos().getX();
        double y = self.getBlockPos().getY();
        double z = self.getBlockPos().getZ();
        for (int i = 0; i < this.itemHandler.getSlots(); i++) {
            if (i == SurgeryTableBlockEntity.OUTPUT_SLOT || i == SurgeryTableBlockEntity.GRATING_OUTPUT) {
                continue;
            }
            ItemStack stack = this.itemHandler.getStackInSlot(i);
            if (!stack.isEmpty()) {
                Containers.dropItemStack(level, x, y, z, stack);
            }
        }
    }

    @Inject(method = "getCapability", at = @At("HEAD"), cancellable = true, require = 0)
    private <T> void fibHeresy$guardSidedItemHandler(
            @NotNull Capability<T> cap,
            @Nullable Direction side,
            CallbackInfoReturnable<LazyOptional<T>> cir
    ) {
        if (cap == ForgeCapabilities.ITEM_HANDLER && side != null) {
            if (!this.fibHeresy$sidedItemHandler.isPresent()) {
                this.fibHeresy$sidedItemHandler = LazyOptional.of(() -> new SidedSafeItemHandler(this.itemHandler));
            }
            cir.setReturnValue(this.fibHeresy$sidedItemHandler.cast());
        }
    }

    @Inject(method = "invalidateCaps", at = @At("TAIL"), require = 0)
    private void fibHeresy$invalidateSidedCap(CallbackInfo ci) {
        this.fibHeresy$sidedItemHandler.invalidate();
    }

    @Unique
    private static final class SidedSafeItemHandler implements IItemHandler {
        private final ItemStackHandler delegate;

        private SidedSafeItemHandler(ItemStackHandler delegate) {
            this.delegate = delegate;
        }

        private static boolean isOutputSlot(int slot) {
            return slot == SurgeryTableBlockEntity.OUTPUT_SLOT
                    || slot == SurgeryTableBlockEntity.GRATING_OUTPUT;
        }

        @Override
        public int getSlots() {
            return this.delegate.getSlots();
        }

        @Override
        @NotNull
        public ItemStack getStackInSlot(int slot) {
            return isOutputSlot(slot) ? ItemStack.EMPTY : this.delegate.getStackInSlot(slot);
        }

        @Override
        @NotNull
        public ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            if (isOutputSlot(slot)) {
                return stack;
            }
            return this.delegate.insertItem(slot, stack, simulate);
        }

        @Override
        @NotNull
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (isOutputSlot(slot)) {
                return ItemStack.EMPTY;
            }
            return this.delegate.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return isOutputSlot(slot) ? 0 : this.delegate.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return !isOutputSlot(slot) && this.delegate.isItemValid(slot, stack);
        }
    }
}
