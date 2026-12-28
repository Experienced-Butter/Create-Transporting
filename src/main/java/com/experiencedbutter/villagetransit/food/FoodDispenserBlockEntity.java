package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Food dispenser storage: a fixed number of slots (same count as Create's postbox), each holding a single
 * supported food portion. Also stores the binding target (a train station or a docking connector).
 */
public class FoodDispenserBlockEntity extends BlockEntity implements net.minecraft.world.Container {

    /** Same capacity as Create's postbox: 18 slots (2 rows of 9). */
    public static final int SLOTS = 18;
    public static final int TARGET_NONE = 0;
    public static final int TARGET_STATION = 1;
    public static final int TARGET_CONNECTOR = 2;

    /** Loaded dispensers per dimension, used to find dispensers bound to a station or connector. */
    private static final java.util.Map<ResourceKey<Level>, java.util.Map<BlockPos, FoodDispenserBlockEntity>> ALL_BY_DIM =
            new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (level != null && !level.isClientSide) {
            ALL_BY_DIM.computeIfAbsent(level.dimension(), key -> new java.util.concurrent.ConcurrentHashMap<>())
                    .put(worldPosition.immutable(), this);
        }
    }

    @Override
    public void setRemoved() {
        if (level != null && !level.isClientSide) {
            var map = ALL_BY_DIM.get(level.dimension());
            if (map != null) {
                map.remove(worldPosition, this);
            }
        }
        super.setRemoved();
    }

    public static java.util.Collection<FoodDispenserBlockEntity> loadedIn(Level level) {
        var map = ALL_BY_DIM.get(level.dimension());
        return map == null || map.isEmpty() ? java.util.List.of() : java.util.List.copyOf(map.values());
    }

    public static java.util.List<FoodDispenserBlockEntity> boundTo(Level level, int targetType, BlockPos targetPos) {
        var map = ALL_BY_DIM.get(level.dimension());
        if (map == null || map.isEmpty()) {
            return java.util.List.of();
        }
        java.util.List<FoodDispenserBlockEntity> result = new java.util.ArrayList<>();
        for (FoodDispenserBlockEntity dispenser : map.values()) {
            if (dispenser.targetType == targetType && dispenser.targetPos.equals(targetPos)) {
                result.add(dispenser);
            }
        }
        return result;
    }

    private final net.minecraft.core.NonNullList<ItemStack> items =
            net.minecraft.core.NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private int targetType = TARGET_NONE;
    private BlockPos targetPos = BlockPos.ZERO;
    private ResourceKey<Level> targetDim;

    public FoodDispenserBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.FOOD_DISPENSER.get(), pos, state);
    }

    public net.minecraft.core.NonNullList<ItemStack> items() {
        return items;
    }

    /** Places one portion into the first free slot; returns false when full or the item is not a supported food. */
    public boolean accept(ItemStack stack) {
        // FoodRegistry rejects packaged stacks before looking up a profile.
        if (!FoodRegistry.isSupportedFood(stack)) {
            return false;
        }
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).isEmpty()) {
                items.set(i, stack.copyWithCount(1));
                changed();
                return true;
            }
        }
        return false;
    }

    /** Drain one entire slot, including legacy overfull stacks when breaking the dispenser. */
    public ItemStack removeOne(int slot) {
        if (slot < 0 || slot >= items.size()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = items.set(slot, ItemStack.EMPTY);
        changed();
        return stack;
    }

    public int filledSlots() {
        // Both items() and the stacks are mutable; count live slots without allocating an iterator.
        int count = 0;
        for (int i = 0, size = items.size(); i < size; i++) {
            if (!items.get(i).isEmpty()) {
                count++;
            }
        }
        return count;
    }

    public int targetType() {
        return targetType;
    }

    public BlockPos targetPos() {
        return targetPos;
    }

    public ResourceKey<Level> targetDim() {
        return targetDim;
    }

    public void setTarget(Level level, int type, BlockPos pos) {
        this.targetType = type;
        this.targetPos = pos == null ? BlockPos.ZERO : pos.immutable();
        this.targetDim = level == null ? null : level.dimension();
        changed();
    }

    // ------------------------------------------------------------------ Container (used by the GUI menu)
    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0, size = items.size(); i < size; i++) {
            if (!items.get(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return slot >= 0 && slot < items.size() ? items.get(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        if (slot < 0 || slot >= items.size() || amount <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = items.get(slot);
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        // External saves may contain more than a single portion in this slot.
        int taken = Math.min(amount, stack.getCount());
        ItemStack out = stack.copyWithCount(taken);
        items.set(slot, taken == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - taken));
        changed();
        return out;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        if (slot < 0 || slot >= items.size()) {
            return ItemStack.EMPTY;
        }
        return items.set(slot, ItemStack.EMPTY);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= items.size()) {
            return;
        }
        items.set(slot, stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
        changed();
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < items.size(); i++) {
            items.set(i, ItemStack.EMPTY);
        }
        changed();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return FoodRegistry.isSupportedFood(stack);
    }

    @Override
    public boolean stillValid(net.minecraft.world.entity.player.Player player) {
        return level != null && !level.isClientSide
                && level.getBlockEntity(worldPosition) == this
                && player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                worldPosition.getZ() + 0.5) <= 64.0;
    }

    private void changed() {
        setChanged();
        if (level instanceof ServerLevel serverLevel) {
            BlockState state = getBlockState();
            serverLevel.sendBlockUpdated(worldPosition, state, state, 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (int i = 0, size = items.size(); i < size; i++) {
            list.add(items.get(i).saveOptional(registries));
        }
        tag.put("Items", list);
        tag.putInt("TargetType", targetType);
        tag.putLong("TargetPos", targetPos.asLong());
        if (targetDim != null) {
            tag.putString("TargetDim", targetDim.location().toString());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        net.minecraft.nbt.ListTag list = tag.getList("Items", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            net.minecraft.world.item.ItemStack stack = i < list.size()
                    ? ItemStack.parseOptional(registries, list.getCompound(i)) : ItemStack.EMPTY;
            items.set(i, FoodRegistry.isSupportedFood(stack) ? stack : ItemStack.EMPTY);
        }
        targetType = tag.getInt("TargetType");
        targetPos = BlockPos.of(tag.getLong("TargetPos"));
        targetDim = tag.contains("TargetDim")
                ? ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                        ResourceLocation.parse(tag.getString("TargetDim")))
                : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
