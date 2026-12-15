package com.experiencedbutter.villagetransit.mixin;

import com.experiencedbutter.villagetransit.food.Packaging;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Safety net: packaged food is unsealed when extracted from any Create mounted item storage wrapper. */
@Mixin(targets = "com.simibubi.create.api.contraption.storage.item.WrapperMountedItemStorage")
public class WrapperMountedItemStorageMixin {

    @Inject(method = "extractItem", at = @At("RETURN"), cancellable = true)
    private void cvtransit$unsealExtracted(int slot, int amount, boolean simulate,
                                           CallbackInfoReturnable<ItemStack> cir) {
        ItemStack result = cir.getReturnValue();
        if (!simulate && result != null && !result.isEmpty() && Packaging.isPackaged(result)) {
            cir.setReturnValue(Packaging.unseal(result));
        }
    }
}