package com.experiencedbutter.villagetransit.village;

import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.LampRecord;
import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.VillageStationState;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A lamp needs both links before it lights up, and the village station has to be active.
 */
public class PlatformLampBlockEntity extends BlockEntity {

    private int tickCounter;
    private boolean lastRedstone;

    public PlatformLampBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PLATFORM_LAMP.get(), pos, state);
    }

    public static void serverTick(ServerLevel level, BlockPos pos, BlockState state, PlatformLampBlockEntity lamp) {
        // Redstone activation (rising edge): disembark all passengers of the physical structure docked at
        // the connector bound to this lamp.
        boolean powered = level.hasNeighborSignal(pos);
        if (powered != lamp.lastRedstone) {
            lamp.lastRedstone = powered;
            lamp.setChanged();
            if (powered) {
                triggerRedstoneDisembark(level, pos);
            }
        }
        if (++lamp.tickCounter < 20) {
            return;
        }
        lamp.tickCounter = 0;
        VillageTransitData data = VillageTransitData.get(level.getServer());
        LampRecord record = data.getLamp(GlobalPos.of(level.dimension(), pos));
        if (record == null) {
            return;
        }
        boolean lit = isLit(level, data, record);
        if (state.getValue(PlatformLampBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(PlatformLampBlock.LIT, lit), 3);
        }
    }

    public static boolean isLit(ServerLevel level, VillageTransitData data, LampRecord record) {
        if (!record.fullyLinked()) {
            return false;
        }
        VTConfig.Snapshot cfg = VTConfig.get();
        if (record.hasTradeStation()) {
            if (record.tradeStationPos.dimension().equals(level.dimension())
                    && level.isLoaded(record.tradeStationPos.pos())
                    && !(level.getBlockEntity(record.tradeStationPos.pos())
                    instanceof com.experiencedbutter.villagetransit.freight.market.MarketStationBlockEntity)) {
                return false;
            }
        } else {
            StationRecord village = data.get(record.village);
            if (village == null) {
                return false;
            }
            if (cfg.lampRequiresActiveStation && village.state != VillageStationState.ACTIVE) {
                return false;
            }
        }
        if (level.isLoaded(record.trainStationPos.pos())) {
            BlockEntity be = level.getBlockEntity(record.trainStationPos.pos());
            return be instanceof com.simibubi.create.content.trains.station.StationBlockEntity;
        }
        // Unloaded station blocks are trusted; the link is revalidated whenever they load.
        return true;
    }

    private static void triggerRedstoneDisembark(ServerLevel lampLevel, BlockPos lampPos) {
        try {
            VillageTransitData data = VillageTransitData.get(lampLevel.getServer());
            LampRecord record = data.getLamp(GlobalPos.of(lampLevel.dimension(), lampPos));
            if (record == null || !record.hasConnector()
                    || (!record.hasVillage() && !record.hasTradeStation())) {
                return;
            }
            ServerLevel connLevel = lampLevel.getServer().getLevel(record.connectorPos.dimension());
            if (connLevel == null || !connLevel.isLoaded(record.connectorPos.pos())) {
                return;
            }
            BlockEntity be = connLevel.getBlockEntity(record.connectorPos.pos());
            if (!com.experiencedbutter.villagetransit.aviation.DockBridge.isConnector(be)
                    || !com.experiencedbutter.villagetransit.aviation.DockBridge.isLocked(be)) {
                return;
            }
            java.util.UUID structureId = com.experiencedbutter.villagetransit.aviation.DockBridge
                    .dockedSubLevel(be).orElse(null);
            if (structureId == null) {
                return;
            }
            if (!com.experiencedbutter.villagetransit.aviation.AviationPassengerState
                    .allowsTransfer(data, structureId)) {
                return;
            }
            Object live = com.experiencedbutter.villagetransit.aviation.SubLevelIndex.find(connLevel, structureId);
            if (live == null) {
                return;
            }
            long now = lampLevel.getServer().overworld().getGameTime();
            int removed = com.experiencedbutter.villagetransit.aviation.AviationArrival.disembarkAll(connLevel, data,
                    record, structureId, live, now);
            if (VTConfig.get().logTransfers) {
                com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.info(
                        "[aviation] redstone at lamp {} -> disembarked {} passenger(s) from structure {}",
                        lampPos.toShortString(), removed, structureId.toString().substring(0, 8));
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("LastRedstone", lastRedstone);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        lastRedstone = tag.getBoolean("LastRedstone");
    }
}
