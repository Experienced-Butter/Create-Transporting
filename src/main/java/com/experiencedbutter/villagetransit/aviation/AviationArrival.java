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
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * P3: boarding and alighting for a docked physical structure.
 *
 * <p>Seats live in the structure's plot, so the seat list comes from {@link SableBridge#scanSeats}.
 * Money is intentionally not touched here yet (P4 adds the aviation payout rules); this step only
 * moves travellers on and off and logs what happened so it can be verified in game.</p>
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
        if (!AviationPassengerState.allowsTransfer(structureId)) {
            return;
        }
        List<BlockPos> scanned = SableBridge.scanSeats(level, subLevel);
        if (scanned.isEmpty()) {
            if (VTConfig.get().logTransfers) {
                CreateVillageTransit.LOGGER.info("[aviation] docked structure {} has no passenger seats", shortId(structureId));
            }
            return;
        }
        List<TrainManifest.SeatKey> seats = new ArrayList<>(scanned.size());
        for (BlockPos pos : scanned) {
            seats.add(new TrainManifest.SeatKey(0, pos, TrainManifest.SeatKey.KIND_SUB_LEVEL));
        }
        TrainManifest manifest = data.manifest(structureId);

        int alighted = 0;
        java.util.List<PassengerData> gotOff = new java.util.ArrayList<>();
        for (Iterator<Map.Entry<TrainManifest.SeatKey, ItemStack>> it = manifest.seats().entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<TrainManifest.SeatKey, ItemStack> entry = it.next();
            if (entry.getKey().kind() != TrainManifest.SeatKey.KIND_SUB_LEVEL) {
                continue;
            }
            PassengerData passenger = Travellers.data(entry.getValue());
            if (passenger == null) {
                it.remove();
                continue;
            }
            ItemStack aged = Travellers.ageOnBoard(entry.getValue());
            boolean patienceGone = aged == null;
            PassengerData after = patienceGone ? passenger.withPatience(0) : Travellers.data(aged);
            if (patienceGone || Rewards.wantsOff(after.purpose(), village, VTConfig.get())) {
                it.remove();
                gotOff.add(after);
                alighted++;
            } else {
                entry.setValue(aged);
            }
        }

        if (!gotOff.isEmpty()) {
            boolean aircraft = AviationTrack.isAircraft(structureId, VTConfig.get().aircraftThreshold);
            CreateVillageTransit.LOGGER.info("[aviation] class={} clearance={} (threshold {})",
                    aircraft ? "aircraft" : "ground",
                    String.format("%.1f", AviationTrack.maxClearance(structureId)),
                    VTConfig.get().aircraftThreshold);
            AviationEconomy.settle(level.getServer(), data, subLevel, lamp.village, gotOff);
            AviationTrack.reset(structureId);
        }
        int boarded = SeatBoarding.board(manifest, seats, Set.of(), village);
        var world = SableBridge.worldNearPlayers(subLevel, BlockPos.ZERO, level).orElse(null);
        for (TrainManifest.SeatKey seat : seats) {
            ItemStack stack = manifest.seats().get(seat);
            var seatWorld = SableBridge.worldNearPlayers(subLevel, seat.local(), level).orElse(null);
            if (stack != null && Travellers.isTraveller(stack) && seatWorld != null) {
                com.experiencedbutter.villagetransit.train.SeatNpcs.spawnOnSeat(level, seatWorld,
                        structureId, seat.local(), Travellers.data(stack));
            }
        }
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
        if (!AviationPassengerState.allowsTransfer(structureId)) {
            return 0;
        }
        List<BlockPos> scanned = SableBridge.scanSeats(level, subLevel);
        if (scanned.isEmpty()) {
            return 0;
        }
        List<TrainManifest.SeatKey> seats = new ArrayList<>(scanned.size());
        for (BlockPos pos : scanned) {
            seats.add(new TrainManifest.SeatKey(0, pos, TrainManifest.SeatKey.KIND_SUB_LEVEL));
        }
        if (!AviationPassengerState.allowsTransfer(structureId)) {
            return 0;
        }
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
    /** Finds the live sub-level object for an id so its plot can be scanned. */
    public static Object find(ServerLevel level, UUID structureId) {
        for (Object sub : SableBridge.allSubLevels(level)) {
            if (SableBridge.uniqueId(sub).filter(structureId::equals).isPresent()) {
                return sub;
            }
        }
        return null;
    }

    private static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }

    @SuppressWarnings("unused")
    private static boolean isSeat(BlockState state) {
        return state.getBlock() instanceof com.experiencedbutter.villagetransit.passenger.PassengerSeatBlock;
    }
}
