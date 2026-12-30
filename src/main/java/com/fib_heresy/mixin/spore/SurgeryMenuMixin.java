package com.fib_heresy.mixin.spore;

import com.Harbinger.Spore.Core.Sitems;
import com.Harbinger.Spore.Recipes.SurgeryRecipe;
import com.Harbinger.Spore.SBlockEntities.SurgeryTableBlockEntity;
import com.Harbinger.Spore.Screens.SurgeryMenu;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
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

import java.util.Optional;

/**
 * Standardizes {@link SurgeryMenu} to vanilla Crafting Table semantics:
 * <ul>
 *   <li>Replaces output slot 56 with a virtual {@link ResultContainer}-backed slot so inventory
 *       sorters, bulk extractors, and race conditions can never take an output without consuming
 *       the matching recipe + stitch.</li>
 *   <li>Refreshes the virtual result slot on every {@link #broadcastChanges()} tick (covering
 *       manual clicks, JEI transfers, and multi-player edits).</li>
 *   <li>Blocks double-click {@code PICKUP_ALL} on the output slot via {@link #canTakeItemForPickAll}.</li>
 *   <li>Fixes the broken {@code pIndex == 20} check in {@code quickMoveStack}, adds safe Shift-click
 *       crafting on slot 56, and smart-routes stitches/agents.</li>
 *   <li>Fixes {@code removed(Player)} so only surgery input slots (0..19) are returned, never
 *       leaking output slots 20 or 24.</li>
 * </ul>
 */
@Mixin(SurgeryMenu.class)
public abstract class SurgeryMenuMixin extends AbstractContainerMenu {

    @Unique
    private static final int FIB_HERESY$PLAYER_SLOTS = 36;
    @Unique
    private static final int FIB_HERESY$GRID_START = 36;
    @Unique
    private static final int FIB_HERESY$GRID_END = 52;
    @Unique
    private static final int FIB_HERESY$STITCH_SLOT = 52;
    @Unique
    private static final int FIB_HERESY$AGENT_START = 53;
    @Unique
    private static final int FIB_HERESY$AGENT_END = 56;
    @Unique
    private static final int FIB_HERESY$OUTPUT_SLOT = 56;

    @Shadow(remap = false)
    @Final
    public SurgeryTableBlockEntity blockEntity;

    @Shadow(remap = false)
    @Final
    private Level level;

    @Unique
    private final ResultContainer fibHeresy$resultSlots = new ResultContainer();

    protected SurgeryMenuMixin(@Nullable MenuType<?> menuType, int containerId) {
        super(menuType, containerId);
    }

    @Inject(
            method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/inventory/ContainerData;)V",
            at = @At("TAIL"),
            remap = false
    )
    private void fibHeresy$installVirtualResultSlot(
            int containerId,
            Inventory inv,
            BlockEntity entity,
            ContainerData data,
            CallbackInfo ci
    ) {
        if (this.slots.size() <= FIB_HERESY$OUTPUT_SLOT) {
            return;
        }
        Slot virtualOutput = new Slot(this.fibHeresy$resultSlots, 0, 124, 53) {
            @Override
            public boolean mayPlace(@NotNull ItemStack stack) {
                return false;
            }

            @Override
            public boolean mayPickup(@NotNull Player player) {
                if (SurgeryMenuMixin.this.level.isClientSide) {
                    return this.hasItem();
                }
                return this.hasItem() && SurgeryMenuMixin.this.fibHeresy$computeServerOutput().isPresent();
            }

            @Override
            @NotNull
            public ItemStack remove(int amount) {
                if (!SurgeryMenuMixin.this.level.isClientSide
                        && SurgeryMenuMixin.this.fibHeresy$computeServerOutput().isEmpty()) {
                    this.set(ItemStack.EMPTY);
                    return ItemStack.EMPTY;
                }
                return super.remove(amount);
            }

            @Override
            public void onTake(@NotNull Player player, @NotNull ItemStack stack) {
                if (!SurgeryMenuMixin.this.level.isClientSide) {
                    if (SurgeryMenuMixin.this.fibHeresy$computeServerOutput().isEmpty()) {
                        stack.setCount(0);
                        this.set(ItemStack.EMPTY);
                        return;
                    }
                    SurgeryMenuMixin.this.blockEntity.consumeItems();
                    SurgeryMenuMixin.this.blockEntity.assembleWeapon(player, stack);
                    SurgeryMenuMixin.this.fibHeresy$updateResult();
                }
                super.onTake(player, stack);
            }
        };
        virtualOutput.index = FIB_HERESY$OUTPUT_SLOT;
        this.slots.set(FIB_HERESY$OUTPUT_SLOT, virtualOutput);
        this.fibHeresy$updateResult();
    }

    @Unique
    private Optional<ItemStack> fibHeresy$computeServerOutput() {
        if (this.level == null || this.level.isClientSide || this.blockEntity == null) {
            return Optional.empty();
        }
        ItemStack stitch = this.blockEntity.itemHandler.getStackInSlot(SurgeryTableBlockEntity.STRING_SLOT);
        if (stitch.isEmpty() || !stitch.is(this.blockEntity.stringLikeItem)) {
            return Optional.empty();
        }
        Optional<SurgeryRecipe> match = this.blockEntity.getCurrentRecipe();
        if (match == null || match.isEmpty()) {
            return Optional.empty();
        }
        ItemStack result = match.get().getResultItem(this.level.registryAccess());
        return result.isEmpty() ? Optional.empty() : Optional.of(result.copy());
    }

    @Unique
    private void fibHeresy$updateResult() {
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        ItemStack desired = this.fibHeresy$computeServerOutput().orElse(ItemStack.EMPTY);
        ItemStack current = this.fibHeresy$resultSlots.getItem(0);
        if (!ItemStack.matches(current, desired)) {
            this.fibHeresy$resultSlots.setItem(0, desired);
        }
    }

    @Unique
    private static boolean fibHeresy$canFitInPlayerInventory(Inventory inv, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        int remaining = stack.getCount();
        for (int i = 0; i < FIB_HERESY$PLAYER_SLOTS; i++) {
            ItemStack slotStack = inv.getItem(i);
            if (slotStack.isEmpty()) {
                return true;
            }
            if (ItemStack.isSameItemSameTags(slotStack, stack)) {
                int space = Math.min(inv.getMaxStackSize(), slotStack.getMaxStackSize()) - slotStack.getCount();
                if (space > 0) {
                    remaining -= space;
                    if (remaining <= 0) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public void broadcastChanges() {
        this.fibHeresy$updateResult();
        super.broadcastChanges();
    }

    @Override
    public boolean canTakeItemForPickAll(@NotNull ItemStack stack, @NotNull Slot slot) {
        return slot.container != this.fibHeresy$resultSlots && super.canTakeItemForPickAll(stack, slot);
    }

    @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
    private void fibHeresy$standardQuickMoveStack(
            Player playerIn,
            int pIndex,
            CallbackInfoReturnable<ItemStack> cir
    ) {
        if (pIndex < 0 || pIndex >= this.slots.size()) {
            cir.setReturnValue(ItemStack.EMPTY);
            return;
        }
        Slot sourceSlot = this.slots.get(pIndex);
        if (!sourceSlot.hasItem()) {
            cir.setReturnValue(ItemStack.EMPTY);
            return;
        }

        // Standard Shift-click crafting on virtual output slot 56
        if (pIndex == FIB_HERESY$OUTPUT_SLOT) {
            if (this.level.isClientSide) {
                cir.setReturnValue(ItemStack.EMPTY);
                return;
            }
            Optional<ItemStack> expected = this.fibHeresy$computeServerOutput();
            if (expected.isEmpty()) {
                this.fibHeresy$resultSlots.setItem(0, ItemStack.EMPTY);
                cir.setReturnValue(ItemStack.EMPTY);
                return;
            }
            ItemStack previewCopy = expected.get().copy();
            if (!fibHeresy$canFitInPlayerInventory(playerIn.getInventory(), previewCopy)) {
                cir.setReturnValue(ItemStack.EMPTY);
                return;
            }

            ItemStack crafted = expected.get().copy();
            this.blockEntity.consumeItems();
            this.blockEntity.assembleWeapon(playerIn, crafted);
            if (!this.moveItemStackTo(crafted, 0, FIB_HERESY$PLAYER_SLOTS, true) && !crafted.isEmpty()) {
                playerIn.drop(crafted, false);
            }
            this.fibHeresy$updateResult();
            cir.setReturnValue(previewCopy);
            return;
        }

        ItemStack sourceStack = sourceSlot.getItem();
        ItemStack copyOfSource = sourceStack.copy();

        if (pIndex < FIB_HERESY$PLAYER_SLOTS) {
            boolean moved = false;
            if (sourceStack.is(this.blockEntity.stringLikeItem)) {
                moved = this.moveItemStackTo(sourceStack, FIB_HERESY$STITCH_SLOT, FIB_HERESY$STITCH_SLOT + 1, false);
            } else if (sourceStack.is(Sitems.HARDENING_AGENT.get())) {
                moved = this.moveItemStackTo(sourceStack, FIB_HERESY$AGENT_START, FIB_HERESY$AGENT_START + 1, false);
            } else if (sourceStack.is(Sitems.SHARPENING_AGENT.get())) {
                moved = this.moveItemStackTo(sourceStack, FIB_HERESY$AGENT_START + 1, FIB_HERESY$AGENT_START + 2, false);
            } else if (sourceStack.is(Sitems.INTEGRATING_AGENT.get())) {
                moved = this.moveItemStackTo(sourceStack, FIB_HERESY$AGENT_START + 2, FIB_HERESY$AGENT_END, false);
            }
            if (!moved && !this.moveItemStackTo(sourceStack, FIB_HERESY$GRID_START, FIB_HERESY$GRID_END, false)) {
                cir.setReturnValue(ItemStack.EMPTY);
                return;
            }
        } else if (pIndex < FIB_HERESY$OUTPUT_SLOT) {
            if (!this.moveItemStackTo(sourceStack, 0, FIB_HERESY$PLAYER_SLOTS, false)) {
                cir.setReturnValue(ItemStack.EMPTY);
                return;
            }
        } else {
            cir.setReturnValue(ItemStack.EMPTY);
            return;
        }

        if (sourceStack.isEmpty()) {
            sourceSlot.set(ItemStack.EMPTY);
        } else {
            sourceSlot.setChanged();
        }
        sourceSlot.onTake(playerIn, sourceStack);
        this.fibHeresy$updateResult();
        cir.setReturnValue(copyOfSource);
    }

    @Inject(method = "removed", at = @At("HEAD"), cancellable = true)
    private void fibHeresy$safeRemoved(Player playerIn, CallbackInfo ci) {
        ci.cancel();
        super.removed(playerIn);
        this.fibHeresy$resultSlots.setItem(0, ItemStack.EMPTY);
        if (playerIn instanceof ServerPlayer serverPlayer) {
            boolean dropItems = !serverPlayer.isAlive() || serverPlayer.hasDisconnected();
            // Return only Surgery input slots (0..19); never touch output slots 20/24 or grafting slots 21..23
            for (int i = 0; i < SurgeryTableBlockEntity.OUTPUT_SLOT; i++) {
                ItemStack existing = this.blockEntity.itemHandler.getStackInSlot(i);
                if (existing.isEmpty()) {
                    continue;
                }
                ItemStack extracted = this.blockEntity.itemHandler.extractItem(i, existing.getCount(), false);
                if (extracted.isEmpty()) {
                    continue;
                }
                if (dropItems) {
                    playerIn.drop(extracted, false);
                } else {
                    playerIn.getInventory().placeItemBackInInventory(extracted);
                }
            }
        }
    }
}
