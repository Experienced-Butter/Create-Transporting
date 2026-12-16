package com.experiencedbutter.villagetransit.mixin;

import com.experiencedbutter.villagetransit.food.Packaging;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Packaged food is vehicle-only: when a mounted item vault is unmounted (train disassembly / contraption
 * dismantle), convert every packaged stack back to normal food before it is applied to the world vault.
 */
@Mixin(targets = "com.simibubi.create.content.logistics.vault.ItemVaultMountedStorage")
public class ItemVaultMountedStorageMixin {

    @Inject(method = "unmount", at = @At("HEAD"))
    private void cvtransit$unsealOnUnmount(Level level, BlockState state, BlockPos pos, BlockEntity blockEntity,
                                           CallbackInfo ci) {
        IItemHandlerModifiable inventory = (IItemHandlerModifiable) (Object) this;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (Packaging.isPackaged(stack)) {
                inventory.setStackInSlot(slot, Packaging.unseal(stack));
            }
        }
    }
}