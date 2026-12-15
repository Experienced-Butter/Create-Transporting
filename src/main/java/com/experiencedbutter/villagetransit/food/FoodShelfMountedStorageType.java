package com.experiencedbutter.villagetransit.food;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.api.contraption.storage.item.MountedItemStorageType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Mounted storage type that lets Create carry food shelf contents on trains. */
public class FoodShelfMountedStorageType extends MountedItemStorageType<FoodShelfMountedStorage> {

    public FoodShelfMountedStorageType() {
        super(FoodShelfMountedStorage.CODEC);
    }

    @Override
    public FoodShelfMountedStorage mount(Level level, BlockState state, BlockPos pos, BlockEntity be) {
        return be instanceof FoodShelfBlockEntity shelf ? FoodShelfMountedStorage.fromShelf(shelf) : null;
    }
}