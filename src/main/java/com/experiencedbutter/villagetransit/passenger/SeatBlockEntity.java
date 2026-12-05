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
