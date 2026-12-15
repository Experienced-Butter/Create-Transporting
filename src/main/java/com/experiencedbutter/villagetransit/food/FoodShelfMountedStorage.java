package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.registry.ModMountedStorageTypes;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.api.contraption.storage.SyncedMountedStorage;
import com.simibubi.create.api.contraption.storage.item.MountedItemStorageType;
import com.simibubi.create.api.contraption.storage.item.WrapperMountedItemStorage;
import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * Mounted storage for the food shelf on Create contraptions (trains). Create serialises it into the contraption
 * NBT, syncs it to clients while the carriage is loaded and calls {@link #afterSync} so the client-side block
 * entity receives the food and the block entity renderer draws it — the same mechanism Create's depot uses.
 */
public class FoodShelfMountedStorage extends WrapperMountedItemStorage<ItemStackHandler>
        implements SyncedMountedStorage {

    public static final MapCodec<FoodShelfMountedStorage> CODEC =
            ItemStack.OPTIONAL_CODEC.xmap(FoodShelfMountedStorage::new, FoodShelfMountedStorage::getItem)
                    .fieldOf("value");

    private boolean dirty;

    protected FoodShelfMountedStorage(ItemStack stack) {
        this(ModMountedStorageTypes.foodShelfType(), stack);
    }

    protected FoodShelfMountedStorage(MountedItemStorageType<?> type, ItemStack stack) {
        super(type, new Handler(stack));
        ((Handler) wrapped).onChange = () -> dirty = true;
    }

    public static FoodShelfMountedStorage fromShelf(FoodShelfBlockEntity shelf) {
        return new FoodShelfMountedStorage(shelf.held().copy());
    }

    public ItemStack getItem() {
        return getStackInSlot(0);
    }

    public void setItem(ItemStack stack) {
        setStackInSlot(0, stack == null ? ItemStack.EMPTY : stack.copyWithCount(stack.isEmpty() ? 0 : 1));
    }

    @Override
    public void unmount(Level level, BlockState state, BlockPos pos, BlockEntity be) {
        if (be instanceof FoodShelfBlockEntity shelf) {
            shelf.setHeld(getStackInSlot(0).copy());
        }
    }

    @Override
    public boolean isDirty() {
        return dirty;
    }

    @Override
    public void markClean() {
        dirty = false;
    }

    @Override
    public void afterSync(Contraption contraption, BlockPos pos) {
        BlockEntity be = contraption.getBlockEntityClientSide(pos);
        if (be instanceof FoodShelfBlockEntity shelf) {
            shelf.setHeld(getStackInSlot(0).copy());
        }
    }

    /** Single-slot handler: supported, non-packaged food only, stack size one. */
    private static final class Handler extends ItemStackHandler {
        private Runnable onChange = () -> {
        };

        private Handler(ItemStack initial) {
            super(1);
            setStackInSlot(0, initial == null ? ItemStack.EMPTY : initial.copyWithCount(initial.isEmpty() ? 0 : 1));
        }

        @Override
        protected void onContentsChanged(int slot) {
            onChange.run();
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return FoodRegistry.isSupportedFood(stack) && !Packaging.isPackaged(stack);
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }
    }
}