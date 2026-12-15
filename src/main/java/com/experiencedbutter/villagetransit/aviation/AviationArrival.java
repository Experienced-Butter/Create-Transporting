package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.LampRecord;
import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.economy.Rewards;
import com.experiencedbutter.villagetransit.passenger.PassengerData;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import com.experiencedbutter.villagetransit.train.SeatBoarding;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Boarding and alighting for a docked physical structure.
 *
 * <p>Seats come from the seat block-entity registry ({@link SableBridge#scanSeats}); the manifest is the source
 * of truth for who is on board. Alighting travellers are paid out by {@link AviationEconomy}.</p>
 */
public final class AviationArrival {

    private AviationArrival() {
    }

    public static void handle(ServerLevel level, VillageTransitData data, LampRecord lamp,
                              UUID structureId, Object subLevel, long now) {
        if (lamp == null || !lamp.hasVillage()) {
            return;
        }
        StationRecord village = data.get(lamp.village);
        if (village == null || village.state != com.experiencedbutter.villagetransit.data.VillageStationState.ACTIVE) {
            return;
        }
        if (!AviationPassengerState.allowsTransfer(data, structureId)) {
            return;
        }
        List<BlockPos> scanned = SableBridge.scanSeats(level, subLevel);
        if (scanned.isEmpty()) {
            if (VTConfig.get().logTransfers) {
                CreateVillageTransit.LOGGER.info("[aviation] docked structure {} has no passenger seats", shortId(structureId));
            }
            return;
        }
        List<TrainManifest.SeatKey> seats = toSeatKeys(scanned);
        TrainManifest manifest = data.manifest(structureId);

        int alighted = 0;
        List<PassengerData> gotOff = new ArrayList<>();
        for (Iterator<Map.Entry<TrainManifest.SeatKey, ItemStack>> it = manifest.seats().entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<TrainManifest.SeatKey, ItemStack> entry = it.next();
            if (entry.getKey().kind() != TrainManifest.SeatKey.KIND_SUB_LEVEL) {
                continue;
            }
            PassengerData passenger = Travellers.data(entry.getValue());
            if (passenger == null) {
                manifest.mealCount().remove(entry.getKey());
                it.remove();
                continue;
            }
            ItemStack aged = Travellers.ageOnBoard(entry.getValue());
            boolean patienceGone = aged == null;
            PassengerData after = patienceGone ? passenger.withPatience(0) : Travellers.data(aged);
            if (patienceGone || Rewards.wantsOff(after.purpose(), village, VTConfig.get())) {
                manifest.mealCount().remove(entry.getKey());
                it.remove();
                gotOff.add(after);
                alighted++;
            } else {
                entry.setValue(aged);
            }
        }

        if (!gotOff.isEmpty()) {
            AviationEconomy.settle(level.getServer(), data, subLevel, lamp.village, gotOff, now);
            AviationTrack.reset(structureId);
        }
        int boarded = SeatBoarding.board(manifest, seats, Set.of(), village);
        data.setDirty();
        if (VTConfig.get().logTransfers) {
            CreateVillageTransit.LOGGER.info("[aviation] transfer structure {} at {} -> alighted {} boarded {} onboard {} waiting {}",
                    shortId(structureId), lamp.village.pos(), alighted, boarded, manifest.size(), village.passengers.size());
        }
    }

    /**
     * Fills empty seats while a structure stays docked; arrivals alone would leave a seat placed after
     * docking empty until the next trip.
     */
    public static int boardWhileDocked(ServerLevel level, VillageTransitData data, LampRecord lamp,
                                       UUID structureId, Object subLevel) {
        if (lamp == null || !lamp.hasVillage()) {
            return 0;
        }
        StationRecord village = data.get(lamp.village);
        if (village == null || village.state != com.experiencedbutter.villagetransit.data.VillageStationState.ACTIVE) {
            return 0;
        }
        if (!AviationPassengerState.allowsTransfer(data, structureId)) {
            return 0;
        }
        List<BlockPos> scanned = SableBridge.scanSeats(level, subLevel);
        if (scanned.isEmpty()) {
            return 0;
        }
        List<TrainManifest.SeatKey> seats = toSeatKeys(scanned);
        TrainManifest manifest = data.manifest(structureId);
        int boarded = SeatBoarding.board(manifest, seats, Set.of(), village);
        if (boarded > 0) {
            data.setDirty();
            if (VTConfig.get().logTransfers) {
                CreateVillageTransit.LOGGER.info("[aviation] boarding while docked: +{} onboard {} waiting {}",
                        boarded, manifest.size(), village.passengers.size());
            }
        }
        return boarded;
    }

    private static List<TrainManifest.SeatKey> toSeatKeys(List<BlockPos> scanned) {
        List<TrainManifest.SeatKey> seats = new ArrayList<>(scanned.size());
        for (BlockPos pos : scanned) {
            seats.add(new TrainManifest.SeatKey(0, pos, TrainManifest.SeatKey.KIND_SUB_LEVEL));
        }
        return seats;
    }

    /** Finds the live sub-level object for an id (per-tick indexed lookup). */
    public static Object find(ServerLevel level, UUID structureId) {
        return SubLevelIndex.find(level, structureId);
    }

    private static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }
}
