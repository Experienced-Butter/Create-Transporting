package com.experiencedbutter.villagetransit.mixin;

import com.experiencedbutter.villagetransit.food.Packaging;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Safety net for Create/NeoForge combined wrappers (portable storage interface, mounted storage wrappers). */
@Mixin(net.neoforged.neoforge.items.wrapper.CombinedInvWrapper.class)
public class CombinedInvWrapperMixin {

    @Inject(method = "extractItem", at = @At("RETURN"), cancellable = true)
    private void cvtransit$unsealExtracted(int slot, int amount, boolean simulate,
                                           CallbackInfoReturnable<ItemStack> cir) {
        ItemStack result = cir.getReturnValue();
        if (result != null && !result.isEmpty() && Packaging.isPackaged(result)) {
            cir.setReturnValue(Packaging.unseal(result, !simulate));
        }
    }
}