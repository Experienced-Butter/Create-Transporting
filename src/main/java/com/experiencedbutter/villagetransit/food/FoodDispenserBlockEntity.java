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
public class FoodDispenserBlockEntity extends BlockEntity {

    public static final int SLOTS = 9;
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
        return map == null ? java.util.List.of() : java.util.List.copyOf(map.values());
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
        if (!FoodRegistry.isSupportedFood(stack) || Packaging.isPackaged(stack)) {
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

    public ItemStack removeOne(int slot) {
        if (slot < 0 || slot >= items.size()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = items.get(slot);
        items.set(slot, ItemStack.EMPTY);
        changed();
        return stack;
    }

    public int filledSlots() {
        int count = 0;
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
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

    private void changed() {
        setChanged();
        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (ItemStack stack : items) {
            list.add(stack.save(registries));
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
                    ? ItemStack.parse(registries, list.getCompound(i)).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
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