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

    private static final int SLOT = 0;
    private static final int SLOT_COUNT = 1;

    public static final MapCodec<FoodShelfMountedStorage> CODEC =
            ItemStack.OPTIONAL_CODEC.xmap(FoodShelfMountedStorage::new, FoodShelfMountedStorage::getItem)
                    .fieldOf("value");

    private boolean dirty;

    protected FoodShelfMountedStorage(ItemStack stack) {
        this(ModMountedStorageTypes.foodShelfType(), stack);
    }

    protected FoodShelfMountedStorage(MountedItemStorageType<?> type, ItemStack stack) {
        super(type, new Handler(stack));
        // Attach only after the initial slot write: freshly mounted storage starts clean.
        ((Handler) wrapped).owner = this;
    }

    public static FoodShelfMountedStorage fromShelf(FoodShelfBlockEntity shelf) {
        // Handler normalises and copies the stack; avoid copying it once before construction.
        return new FoodShelfMountedStorage(shelf.held());
    }

    public ItemStack getItem() {
        return getStackInSlot(SLOT);
    }

    public void setItem(ItemStack stack) {
        setStackInSlot(SLOT, singleStack(stack));
    }

    @Override
    public void unmount(Level level, BlockState state, BlockPos pos, BlockEntity be) {
        if (be instanceof FoodShelfBlockEntity shelf) {
            shelf.setHeld(getStackInSlot(SLOT).copy());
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
            shelf.setHeld(getStackInSlot(SLOT).copy());
        }
    }

    /** Single-slot handler: supported, non-packaged food only, stack size one. */
    private static final class Handler extends ItemStackHandler {
        private FoodShelfMountedStorage owner;

        private Handler(ItemStack initial) {
            super(SLOT_COUNT);
            setStackInSlot(SLOT, singleStack(initial));
        }

        @Override
        protected void onContentsChanged(int slot) {
            if (owner != null) {
                owner.dirty = true;
            }
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return FoodRegistry.isSupportedFood(stack) && !Packaging.isPackaged(stack);
        }

        @Override
        public int getSlotLimit(int slot) {
            return SLOT_COUNT;
        }
    }

    private static ItemStack singleStack(ItemStack stack) {
        return stack == null ? ItemStack.EMPTY : stack.copyWithCount(stack.isEmpty() ? 0 : 1);
    }
}
