package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.aviation.DockBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Detection of valid binding targets: a Create train station (connected to track) or a docking connector. */
public final class DispenserTargets {

    private DispenserTargets() {
    }

    public static int classify(Level level, BlockPos pos) {
        if (level == null || pos == null) {
            return FoodDispenserBlockEntity.TARGET_NONE;
        }
        BlockEntity be = level.getBlockEntity(pos);
        // Same condition as Create's postbox target selection: a train station with a track edge point.
        if (be instanceof com.simibubi.create.content.trains.station.StationBlockEntity station && station.edgePoint != null) {
            return FoodDispenserBlockEntity.TARGET_STATION;
        }
        if (DockBridge.isConnector(be)) {
            return FoodDispenserBlockEntity.TARGET_CONNECTOR;
        }
        return FoodDispenserBlockEntity.TARGET_NONE;
    }

    public static boolean isValid(int type, Level level, BlockPos pos) {
        return type != FoodDispenserBlockEntity.TARGET_NONE && classify(level, pos) == type;
    }

    public static Vec3 exactPosition(BlockPos pos) {
        return Vec3.atCenterOf(pos);
    }
}