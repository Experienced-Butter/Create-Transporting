package com.experiencedbutter.villagetransit.train;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.LampRecord;
import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageStationState;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.food.FoodDispensing;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.GlobalStation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Set;

/**
 * Forced disembark of every NPC traveller on board a Create train at the station it is currently stopped at.
 * Used by the "Disembark Passengers" schedule action. Stations that are not linked to a village station are left
 * untouched (no reaction, passengers stay on board).
 */
public final class TrainDisembark {

    private TrainDisembark() {
    }

    /** @return number of NPC travellers that got off (0 = no-op) */
    public static int disembarkAll(Train train, ServerLevel level) {
        if (train == null || level == null) {
            return 0;
        }
        try {
            MinecraftServer server = level.getServer();
            if (server == null) {
                return 0;
            }
            VillageTransitData data = VillageTransitData.get(server);
            GlobalStation station = train.getCurrentStation();
            if (station == null) {
                if (VTConfig.get().logTransfers) {
                    CreateVillageTransit.LOGGER.info("[disembark] train {} has no current station - skipped", train.id);
                }
                return 0;
            }
            LampRecord lamp = data.findLampForStation(station.id);
            if (lamp == null || !lamp.hasVillage()) {
                if (VTConfig.get().logTransfers) {
                    CreateVillageTransit.LOGGER.info("[disembark] station {} is not linked to a village station - skipped",
                            station.id);
                }
                return 0;
            }
            StationRecord village = data.get(lamp.village);
            if (village == null || village.state != VillageStationState.ACTIVE) {
                return 0;
            }
            // Do not let the periodic stopped-train boarding immediately put passengers back while it waits here.
            TrainTracker.suppressBoardingAtCurrentStation(train);
            TrainManifest manifest = data.peekManifest(train.id);
            if (manifest == null || manifest.seats().isEmpty()) {
                return 0;
            }
            VTConfig.Snapshot cfg = VTConfig.get();
            long now = server.overworld().getGameTime();
            ArrivalPipeline.Outcome outcome = ArrivalPipeline.apply(data, village, lamp.village, manifest,
                    List.copyOf(manifest.layout()), Set.of(), train.owner, now, cfg, true, false);
            try {
                FoodDispensing.returnPendingContainers(manifest, TrainTracker.trainItemStorage(train), level,
                        lamp.village.pos().above());
            } catch (Throwable ignored) {
            }
            try {
                SeatNpcs.sync(train, manifest);
            } catch (Throwable ignored) {
            }
            data.setDirty();
            if (cfg.logTransfers) {
                CreateVillageTransit.LOGGER.info("[disembark] train {} at {} -> alighted {} stayed {} paid {}",
                        train.id, lamp.village.pos(), outcome.alighted(), outcome.stayed(), outcome.paid());
            }
            return outcome.alighted();
        } catch (Throwable throwable) {
            CreateVillageTransit.LOGGER.warn("[disembark] failed for train {}: {}", train.id, throwable.toString());
            return 0;
        }
    }
}