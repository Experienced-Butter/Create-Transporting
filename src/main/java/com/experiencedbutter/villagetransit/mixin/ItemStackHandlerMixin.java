package com.experiencedbutter.villagetransit.mixin;

import com.experiencedbutter.villagetransit.food.Packaging;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Packaged food is unsealed when any standard item handler (chute, hopper, portable interface) extracts it. */
@Mixin(net.neoforged.neoforge.items.ItemStackHandler.class)
public class ItemStackHandlerMixin {

    @Inject(method = "extractItem", at = @At("RETURN"), cancellable = true)
    private void cvtransit$unsealExtracted(int slot, int amount, boolean simulate,
                                           CallbackInfoReturnable<ItemStack> cir) {
        ItemStack result = cir.getReturnValue();
        if (!simulate && result != null && !result.isEmpty() && Packaging.isPackaged(result)) {
            cir.setReturnValue(Packaging.unseal(result));
        }
    }
}