package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** One non-stackable food portion on a food shelf. */
public class FoodShelfBlockEntity extends BlockEntity {

    private ItemStack held = ItemStack.EMPTY;
    /** Structure id -> shelf positions inside the physical structure (same pattern as SeatBlockEntity). */
    public static final java.util.Map<java.util.UUID, java.util.Set<BlockPos>> BY_STRUCTURE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private java.util.UUID structureId;

    @Override
    public void setLevel(net.minecraft.world.level.Level level) {
        super.setLevel(level);
        registerStructure();
    }

    /** Resolves the Sable structure that owns this shelf; no-op for shelves standing in the world. */
    public void registerStructure() {
        if (level == null || level.isClientSide) {
            return;
        }
        Object sub = com.experiencedbutter.villagetransit.aviation.SableBridge.containing(this).orElse(null);
        if (sub == null && level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            sub = com.experiencedbutter.villagetransit.aviation.SableBridge.structureAt(serverLevel, worldPosition)
                    .orElse(null);
        }
        if (sub == null) {
            return;
        }
        structureId = com.experiencedbutter.villagetransit.aviation.SableBridge.uniqueId(sub).orElse(null);
        if (structureId != null) {
            BY_STRUCTURE.computeIfAbsent(structureId, key -> java.util.concurrent.ConcurrentHashMap.newKeySet())
                    .add(worldPosition.immutable());
        }
    }

    public java.util.UUID structureId() {
        return structureId;
    }

    public static java.util.Set<BlockPos> shelvesOf(java.util.UUID structureId) {
        return BY_STRUCTURE.getOrDefault(structureId, java.util.Set.of());
    }

    @Override
    public void setRemoved() {
        for (java.util.Set<BlockPos> shelves : BY_STRUCTURE.values()) {
            shelves.remove(worldPosition);
        }
        super.setRemoved();
    }

    public FoodShelfBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.FOOD_SHELF.get(), pos, state);
    }

    public ItemStack held() {
        return held;
    }

    public boolean hasFood() {
        return FoodRegistry.isSupportedFood(held);
    }

    /** Profile of the portion currently on the shelf, or null when empty / not a supported food. */
    public FoodProfile profile() {
        return FoodRegistry.profile(held);
    }

    public void setHeld(ItemStack stack) {
        // Placement supplies one portion. Never truncate a restored stack or mutate its owner's copy.
        held = stack == null ? ItemStack.EMPTY : stack.copy();
        setChanged();
        if (level instanceof ServerLevel serverLevel) {
            BlockState state = getBlockState();
            serverLevel.sendBlockUpdated(worldPosition, state, state, 3);
            // Explicit sync: the vanilla block-update path does not reliably broadcast block entity data
            // when only the held item changes (notably when it becomes empty), which left the client renderer
            // showing the removed food forever.
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayersTrackingChunk(serverLevel,
                    new net.minecraft.world.level.ChunkPos(worldPosition),
                    new com.experiencedbutter.villagetransit.network.ShelfSyncPayload(worldPosition, held.copy()));
        }
    }

    /** Client-side only: applies the synced content without triggering server updates. */
    public void applyClientHeld(ItemStack stack) {
        held = stack == null ? ItemStack.EMPTY : stack.copy();
    }

    /** Consume one portion while preserving any surplus from an older or external save. */
    void consumePortion() {
        setHeld(held.getCount() > 1 ? held.copyWithCount(held.getCount() - 1) : ItemStack.EMPTY);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!held.isEmpty()) {
            tag.put("Held", held.save(registries));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        held = tag.contains("Held") ? ItemStack.parse(registries, tag.getCompound("Held")).orElse(ItemStack.EMPTY)
                : ItemStack.EMPTY;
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
