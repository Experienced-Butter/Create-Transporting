package com.experiencedbutter.villagetransit.passenger;

import com.experiencedbutter.villagetransit.aviation.SableBridge;
import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A marker block entity on every passenger seat.
 *
 * <p>Its only job is to answer "which seats are inside which physical structure" without ever reading
 * plot blocks (which crashed dedicated servers). Registration is O(1): ask Sable what contains this
 * block entity and add the position to {@link #BY_STRUCTURE}.</p>
 */
public class SeatBlockEntity extends BlockEntity {

    /** Structure this seat belongs to, resolved once at registration. */
    private java.util.UUID structureId;
    /** Appearance of the traveller sitting here: 0 = empty, 1 = travel, 2 = trade, 3 = relocate. */
    private int outfit;

    /** Structure id -> seat positions inside it. */
    public static final Map<UUID, Set<BlockPos>> BY_STRUCTURE = new ConcurrentHashMap<>();

    public SeatBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PASSENGER_SEAT.get(), pos, state);
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        register();
    }

    /** Called when the block entity is placed or its chunk loads. */
    public void register() {
        if (level == null || level.isClientSide) {
            return;
        }
        Object subLevel = SableBridge.containing(this).orElse(null);
        if (subLevel == null && level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            // Blocks inside a plot are not resolvable through containment; fall back to the plot that
            // owns this chunk, which is how a seat placed after assembly joins the registry.
            subLevel = SableBridge.structureAt(serverLevel, worldPosition).orElse(null);
        }
        if (subLevel == null) {
            return;
        }
        structureId = SableBridge.uniqueId(subLevel).orElse(null);
        SableBridge.uniqueId(subLevel).ifPresent(id ->
                BY_STRUCTURE.computeIfAbsent(id, key -> ConcurrentHashMap.newKeySet())
                        .add(worldPosition.immutable()));
    }

    public int outfit() {
        return outfit;
    }

    /** Server side: refresh the appearance from the ledger so the client renderer knows what to draw. */
    public void refreshOutfit() {
        if (level == null || level.isClientSide || structureId == null) {
            return;
        }
        var data = com.experiencedbutter.villagetransit.data.VillageTransitData.get(level.getServer());
        var manifest = data.peekManifest(structureId);
        int next = 0;
        if (manifest != null) {
            var stack = manifest.seats().get(new com.experiencedbutter.villagetransit.data.TrainManifest.SeatKey(
                    0, worldPosition, com.experiencedbutter.villagetransit.data.TrainManifest.SeatKey.KIND_SUB_LEVEL));
            if (stack != null) {
                var passenger = com.experiencedbutter.villagetransit.passenger.Travellers.data(stack);
                if (passenger != null) {
                    next = passenger.purpose().ordinal() + 1;
                }
            }
        }
        if (next != outfit) {
            outfit = next;
            setChanged();
            if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                serverLevel.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Outfit", outfit);
        if (structureId != null) {
            tag.putUUID("Structure", structureId);
        }
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        outfit = tag.getInt("Outfit");
    }

    @Override
    public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    public java.util.UUID structureId() {
        if (structureId == null) {
            register();
        }
        return structureId;
    }

    public static Set<BlockPos> seatsOf(UUID structureId) {
        return BY_STRUCTURE.getOrDefault(structureId, Set.of());
    }

    @Override
    public void setRemoved() {
        for (Set<BlockPos> seats : BY_STRUCTURE.values()) {
            seats.remove(worldPosition);
        }
        // Only a broken seat frees its traveller: setRemoved also runs on chunk unload, where the block
        // is still ours and the manifest must survive.
        if (level instanceof net.minecraft.server.level.ServerLevel serverLevel
                && !(level.getBlockState(worldPosition).getBlock() instanceof PassengerSeatBlock)
                && structureId != null) {
            var data = com.experiencedbutter.villagetransit.data.VillageTransitData.get(serverLevel.getServer());
            var manifest = data.peekManifest(structureId);
            if (manifest != null) {
                manifest.seats().remove(new com.experiencedbutter.villagetransit.data.TrainManifest.SeatKey(
                        0, worldPosition.immutable(),
                        com.experiencedbutter.villagetransit.data.TrainManifest.SeatKey.KIND_SUB_LEVEL));
                data.setDirty();
            }
            var sub = com.experiencedbutter.villagetransit.aviation.AviationArrival.find(serverLevel, structureId);
            if (sub != null) {
                com.experiencedbutter.villagetransit.aviation.SableBridge.toWorld(sub, worldPosition)
                        .ifPresent(world -> com.experiencedbutter.villagetransit.train.SeatNpcs
                                .clearSeat(serverLevel, world, worldPosition));
            }
        }
        super.setRemoved();
    }
}
