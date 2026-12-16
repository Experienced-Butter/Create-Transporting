package com.experiencedbutter.villagetransit.mixin;

import com.experiencedbutter.villagetransit.food.Packaging;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Packaged food popped into the world by any block (train dismantle, vault breaks, etc.) drops unsealed. */
@Mixin(Block.class)
public class BlockPopResourceMixin {

    @Inject(method = "popResource(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"), cancellable = true)
    private static void cvtransit$unsealPopResource(Level level, BlockPos pos, ItemStack stack, CallbackInfo ci) {
        if (Packaging.isPackaged(stack)) {
            Block.popResource(level, pos, Packaging.unseal(stack));
            ci.cancel();
        }
    }

    @Inject(method = "popResourceFromFace(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"), cancellable = true)
    private static void cvtransit$unsealPopResourceFromFace(Level level, BlockPos pos, Direction direction, ItemStack stack,
                                                            CallbackInfo ci) {
        if (Packaging.isPackaged(stack)) {
            Block.popResourceFromFace(level, pos, direction, Packaging.unseal(stack));
            ci.cancel();
        }
    }
}