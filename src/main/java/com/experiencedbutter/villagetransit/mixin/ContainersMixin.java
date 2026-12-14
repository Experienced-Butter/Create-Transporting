package com.experiencedbutter.villagetransit.mixin;

import com.experiencedbutter.villagetransit.food.Packaging;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Packaged food dropped into the world (broken vault, dismantled train) comes out unsealed. */
@Mixin(Containers.class)
public class ContainersMixin {

    @Inject(method = "dropItemStack(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"), cancellable = true)
    private static void cvtransit$unsealDropped(Level level, double x, double y, double z, ItemStack stack,
                                                CallbackInfo ci) {
        if (Packaging.isPackaged(stack)) {
            Containers.dropItemStack(level, x, y, z, Packaging.unseal(stack));
            ci.cancel();
        }
    }
}