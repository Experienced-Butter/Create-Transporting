package com.experiencedbutter.villagetransit.passenger;

import com.experiencedbutter.villagetransit.aviation.SableBridge;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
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
 * <p>Register positions in {@link #BY_STRUCTURE} without scanning plot blocks, and sync the
 * current traveller's outfit from the manifest to the client renderer.</p>
 */
public class SeatBlockEntity extends BlockEntity {

    /** Structure this seat belongs to, resolved once at registration. */
    private UUID structureId;
    private TrainManifest.SeatKey cachedSeatKey;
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
        if (subLevel == null && level instanceof ServerLevel serverLevel) {
            // Blocks inside a plot are not resolvable through containment; fall back to the plot that
            // owns this chunk, which is how a seat placed after assembly joins the registry.
            subLevel = SableBridge.structureAt(serverLevel, worldPosition).orElse(null);
        }
        if (subLevel == null) {
            return;
        }
        structureId = SableBridge.uniqueId(subLevel).orElse(null);
        if (structureId != null) {
            BY_STRUCTURE.computeIfAbsent(structureId, key -> ConcurrentHashMap.newKeySet())
                    .add(worldPosition.immutable());
        }
    }

    public int outfit() {
        return outfit;
    }

    /** Reuse only the position key, never the manifest or its changing occupant. */
    private TrainManifest.SeatKey seatKey() {
        if (cachedSeatKey == null || !cachedSeatKey.local().equals(worldPosition)) {
            cachedSeatKey = new TrainManifest.SeatKey(0, worldPosition.immutable(), TrainManifest.SeatKey.KIND_SUB_LEVEL);
        }
        return cachedSeatKey;
    }

    /** Server side: refresh the appearance from the ledger so the client renderer knows what to draw. */
    public void refreshOutfit() {
        if (level == null || level.isClientSide || structureId == null) {
            return;
        }
        var data = VillageTransitData.get(level.getServer());
        var manifest = data.peekManifest(structureId);
        int next = 0;
        if (manifest != null) {
            var stack = manifest.seats().get(seatKey());
            PassengerData passenger = stack == null ? null : Travellers.data(stack);
            if (passenger != null) {
                next = passenger.purpose().ordinal() + 1;
            }
        }
        if (next != outfit) {
            outfit = next;
            setChanged();
            if (level instanceof ServerLevel serverLevel) {
                serverLevel.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Outfit", outfit);
        if (structureId != null) {
            tag.putUUID("Structure", structureId);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        outfit = tag.getInt("Outfit");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    public UUID structureId() {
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
        // Re-registration can leave this position in a previous structure's set as well.
        for (Set<BlockPos> seats : BY_STRUCTURE.values()) {
            seats.remove(worldPosition);
        }
        // Only a broken seat frees its traveller: setRemoved also runs on chunk unload, where the block
        // is still ours and the manifest must survive.
        if (level instanceof ServerLevel serverLevel
                && !(level.getBlockState(worldPosition).getBlock() instanceof PassengerSeatBlock)
                && structureId != null) {
            var data = VillageTransitData.get(serverLevel.getServer());
            var manifest = data.peekManifest(structureId);
            if (manifest != null) {
                manifest.seats().remove(seatKey());
                data.setDirty();
            }
        }
        super.setRemoved();
    }
}
