package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.food.FoodShelfBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Applies the server's shelf content update to the client block entity (renderer reads it every frame). */
public final class ClientShelfSync {

    private ClientShelfSync() {
    }

    public static void apply(BlockPos pos, ItemStack held) {
        Level level = Minecraft.getInstance().level;
        if (level != null && level.getBlockEntity(pos) instanceof FoodShelfBlockEntity shelf) {
            shelf.applyClientHeld(held);
        }
    }
}