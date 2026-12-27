package com.experiencedbutter.villagetransit.data;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;

import java.util.UUID;

/**
 * A platform lamp links exactly one village station with exactly one Create train station.
 */
public final class LampRecord {

    /** Platform lamp work mode: exactly one of village station or trade station. */
    public enum Mode { NONE, VILLAGE, TRADE_STATION }

    public final BlockPos pos;
    public GlobalPos village;
    public GlobalPos trainStationPos;
    /** Optional docking connector binding (aviation path, v0.2). */
    public GlobalPos connectorPos;
    /** Optional organization trade station binding (v0.4 player receiving boxes). */
    public GlobalPos tradeStationPos;
    public UUID trainStationId;
    /** After the platform-lamp disembark action: while the docking connector stays locked, do not board new passengers. */
    public boolean boardingSuppressedUntilUndock;

    public LampRecord(BlockPos pos) {
        this.pos = pos;
    }

    public boolean hasVillage() {
        return village != null;
    }

    public boolean hasConnector() {
        return connectorPos != null;
    }

    public boolean hasTradeStation() {
        return tradeStationPos != null;
    }

    public Mode mode() {
        if (tradeStationPos != null) {
            return Mode.TRADE_STATION;
        }
        return village != null ? Mode.VILLAGE : Mode.NONE;
    }

    /** Binds the village-station mode and clears any trade-station binding (mutually exclusive). */
    public void bindVillage(GlobalPos pos) {
        village = pos;
        tradeStationPos = null;
        boardingSuppressedUntilUndock = false;
    }

    /** Binds the trade-station mode and clears any village-station binding (mutually exclusive). */
    public void bindTradeStation(GlobalPos pos) {
        tradeStationPos = pos;
        village = null;
        boardingSuppressedUntilUndock = false;
    }

    public boolean hasTrainStation() {
        return trainStationPos != null && trainStationId != null;
    }

    public boolean fullyLinked() {
        return (hasVillage() || hasTradeStation()) && hasTrainStation();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Pos", pos.asLong());
        if (village != null) {
            tag.putString("VillageDim", village.dimension().location().toString());
            tag.putLong("VillagePos", village.pos().asLong());
        }
        if (connectorPos != null) {
            tag.putString("ConnDim", connectorPos.dimension().location().toString());
            tag.putLong("ConnPos", connectorPos.pos().asLong());
        }
        if (trainStationPos != null) {
            tag.putString("StationDim", trainStationPos.dimension().location().toString());
            tag.putLong("StationPos", trainStationPos.pos().asLong());
        }
        if (tradeStationPos != null) {
            tag.putString("TradeStationDim", tradeStationPos.dimension().location().toString());
            tag.putLong("TradeStationPos", tradeStationPos.pos().asLong());
        }
        if (trainStationId != null) {
            tag.put("StationId", NbtUtils.createUUID(trainStationId));
        }
        if (boardingSuppressedUntilUndock) {
            tag.putBoolean("HoldBoarding", true);
        }
        return tag;
    }

    public static LampRecord load(CompoundTag tag) {
        LampRecord record = new LampRecord(BlockPos.of(tag.getLong("Pos")));
        if (tag.contains("VillageDim")) {
            var dim = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                    net.minecraft.resources.ResourceLocation.parse(tag.getString("VillageDim")));
            record.village = GlobalPos.of(dim, BlockPos.of(tag.getLong("VillagePos")));
        }
        if (tag.contains("StationDim")) {
            var dim = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                    net.minecraft.resources.ResourceLocation.parse(tag.getString("StationDim")));
            record.trainStationPos = GlobalPos.of(dim, BlockPos.of(tag.getLong("StationPos")));
        }
        // The connector slot is independent of the train station slot; reading it inside the StationDim
        // branch silently dropped the binding on every reload.
        if (tag.contains("ConnPos")) {
            var connDim = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                    net.minecraft.resources.ResourceLocation.parse(tag.getString("ConnDim")));
            record.connectorPos = GlobalPos.of(connDim, BlockPos.of(tag.getLong("ConnPos")));
        }
        if (tag.contains("StationId")) {
            record.trainStationId = NbtUtils.loadUUID(tag.get("StationId"));
        }
        if (tag.contains("TradeStationPos")) {
            var tradeDim = net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION,
                    net.minecraft.resources.ResourceLocation.parse(tag.getString("TradeStationDim")));
            record.tradeStationPos = GlobalPos.of(tradeDim, BlockPos.of(tag.getLong("TradeStationPos")));
        }
        // Legacy saves (before the lamp became village-OR-trade-station) could carry both
        // bindings at once. Prefer the village mode there so old village lamps keep working;
        // the player can re-bind a trade station explicitly (which clears the village slot).
        if (record.village != null && record.tradeStationPos != null) {
            record.tradeStationPos = null;
        }
        record.boardingSuppressedUntilUndock = tag.getBoolean("HoldBoarding");
        return record;
    }
}
