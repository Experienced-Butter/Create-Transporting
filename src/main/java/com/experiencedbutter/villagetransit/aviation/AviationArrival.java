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
        List<java.util.List<Integer>> gotOffMeals = new ArrayList<>();
        for (Iterator<Map.Entry<TrainManifest.SeatKey, ItemStack>> it = manifest.seats().entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<TrainManifest.SeatKey, ItemStack> entry = it.next();
            if (entry.getKey().kind() != TrainManifest.SeatKey.KIND_SUB_LEVEL) {
                continue;
            }
            PassengerData passenger = Travellers.data(entry.getValue());
            if (passenger == null) {
                manifest.mealCount().remove(entry.getKey());
                manifest.mealBonus().remove(entry.getKey());
                manifest.mealValues().remove(entry.getKey());
                manifest.seatTravelDistance().remove(entry.getKey());
                it.remove();
                continue;
            }
            ItemStack aged = Travellers.ageOnBoard(entry.getValue());
            boolean patienceGone = aged == null;
            PassengerData after = patienceGone ? passenger.withPatience(0) : Travellers.data(aged);
            if (patienceGone || Rewards.wantsOff(after.purpose(), village, VTConfig.get())) {
                List<Integer> portions = manifest.mealValues().remove(entry.getKey());
                manifest.mealCount().remove(entry.getKey());
                manifest.mealBonus().remove(entry.getKey());
                manifest.seatTravelDistance().remove(entry.getKey());
                it.remove();
                gotOff.add(after);
                gotOffMeals.add(portions == null ? List.of() : portions);
                alighted++;
            } else {
                entry.setValue(aged);
            }
        }

        if (!gotOff.isEmpty()) {
            AviationEconomy.settle(level.getServer(), data, subLevel, lamp.village, gotOff, gotOffMeals, now);
            AviationTrack.reset(structureId);
        }
        // Drop meal data belonging to seats that no longer exist (e.g. when settle() returned early
        // because every removed traveller was within the free distance).
        manifest.mealBonus().keySet().removeIf(key -> !manifest.seats().containsKey(key));
        manifest.mealCount().keySet().removeIf(key -> !manifest.seats().containsKey(key));
        manifest.mealValues().keySet().removeIf(key -> !manifest.seats().containsKey(key));
        manifest.seatTravelDistance().keySet().removeIf(key -> !manifest.seats().containsKey(key));
        returnPendingContainers(level, structureId, manifest, lamp.village.pos().above());
        int boarded = lamp.boardingSuppressedUntilUndock ? 0 : SeatBoarding.board(manifest, seats, Set.of(), village);
        data.setDirty();
        if (VTConfig.get().logTransfers) {
            CreateVillageTransit.LOGGER.info("[aviation] transfer structure {} at {} -> alighted {} boarded {} onboard {} waiting {}",
                    shortId(structureId), lamp.village.pos(), alighted, boarded, manifest.size(), village.passengers.size());
        }
    }

    /**
     * Station action / redstone trigger: all NPC travellers on the docked structure get off at this station.
     * Travellers whose origin is this station go back to its waiting list without payout; everyone else is
     * settled through {@link AviationEconomy#settle} like a normal arrival. Player occupants stay seated.
     *
     * @return number of NPC travellers removed from the structure (0 = no-op)
     */
    public static int disembarkAll(ServerLevel level, VillageTransitData data, LampRecord lamp,
                                   UUID structureId, Object subLevel, long now) {
        if (level == null || data == null || lamp == null || !lamp.hasVillage() || structureId == null) {
            return 0;
        }
        StationRecord village = data.get(lamp.village);
        if (village == null
                || village.state != com.experiencedbutter.villagetransit.data.VillageStationState.ACTIVE) {
            return 0;
        }
        if (!AviationPassengerState.allowsTransfer(data, structureId)) {
            return 0;
        }
        // The lamp/redstone disembark action must keep the structure's seats untouched until the docking
        // connector actually unlocks, otherwise periodic docked boarding would immediately re-board them.
        if (lamp.hasConnector()) {
            if (!lamp.boardingSuppressedUntilUndock) {
                lamp.boardingSuppressedUntilUndock = true;
                data.setDirty();
                if (VTConfig.get().logTransfers) {
                    CreateVillageTransit.LOGGER.info(
                            "[aviation] boarding suspended for structure {} until its docking connector unlocks",
                            shortId(structureId));
                }
            }
        }
        TrainManifest manifest = data.peekManifest(structureId);
        if (manifest == null || manifest.seats().isEmpty()) {
            return 0;
        }
        int removed = 0;
        List<PassengerData> gotOff = new ArrayList<>();
        List<java.util.List<Integer>> gotOffMeals = new ArrayList<>();
        for (Iterator<Map.Entry<TrainManifest.SeatKey, ItemStack>> it = manifest.seats().entrySet().iterator();
             it.hasNext(); ) {
            Map.Entry<TrainManifest.SeatKey, ItemStack> entry = it.next();
            if (entry.getKey().kind() != TrainManifest.SeatKey.KIND_SUB_LEVEL) {
                continue;
            }
            ItemStack stack = entry.getValue();
            if (Travellers.isMarker(stack)) {
                continue; // player seat: never forced off
            }
            PassengerData passenger = Travellers.data(stack);
            if (passenger == null) {
                manifest.mealCount().remove(entry.getKey());
                manifest.mealBonus().remove(entry.getKey());
                manifest.mealValues().remove(entry.getKey());
                manifest.seatTravelDistance().remove(entry.getKey());
                it.remove();
                continue;
            }
            ItemStack aged = Travellers.ageOnBoard(stack);
            PassengerData after = aged == null ? passenger.withPatience(0) : Travellers.data(aged);
            List<Integer> portions = manifest.mealValues().remove(entry.getKey());
            manifest.seatTravelDistance().remove(entry.getKey());
            manifest.mealCount().remove(entry.getKey());
            manifest.mealBonus().remove(entry.getKey());
            it.remove();
            removed++;
            if (com.experiencedbutter.villagetransit.train.DisembarkRules.isOriginAtStation(passenger, lamp.village)) {
                // Just boarded here (or native to this station): step off and wait here again, no payout.
                village.passengers.add((aged != null ? aged : stack).copy());
            } else {
                gotOff.add(after != null ? after : passenger);
                gotOffMeals.add(portions == null ? List.of() : portions);
            }
        }
        if (!gotOff.isEmpty()) {
            AviationEconomy.settle(level.getServer(), data, subLevel, lamp.village, gotOff, gotOffMeals, now);
            AviationTrack.reset(structureId);
        }
        // Drop meal data belonging to seats that no longer exist (e.g. when settle() returned early
        // because every removed traveller was within the free distance).
        manifest.mealBonus().keySet().removeIf(key -> !manifest.seats().containsKey(key));
        manifest.mealCount().keySet().removeIf(key -> !manifest.seats().containsKey(key));
        manifest.mealValues().keySet().removeIf(key -> !manifest.seats().containsKey(key));
        manifest.seatTravelDistance().keySet().removeIf(key -> !manifest.seats().containsKey(key));
        returnPendingContainers(level, structureId, manifest, lamp.village.pos().above());
        data.setDirty();
        if (VTConfig.get().logTransfers) {
            CreateVillageTransit.LOGGER.info("[aviation] disembark-all structure {} at {} -> removed {} settled {} waiting {}",
                    shortId(structureId), lamp.village.pos(), removed, gotOff.size(), village.passengers.size());
        }
        return removed;
    }
    /** Returns containers owed by eaten meals to the structure's vaults, or drops them at the station. */
    private static void returnPendingContainers(ServerLevel level, UUID structureId, TrainManifest manifest,
                                                net.minecraft.core.BlockPos dropPos) {
        if (manifest.pendingContainers().isEmpty()) {
            return;
        }
        Iterator<ItemStack> it = manifest.pendingContainers().iterator();
        while (it.hasNext()) {
            ItemStack container = it.next();
            boolean stored = com.experiencedbutter.villagetransit.food.ContainerReturn.offer(level, structureId, container);
            if (!stored) {
                net.minecraft.world.level.block.Block.popResource(level, dropPos, container.copy());
            }
            com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                    "container: " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(container.getItem())
                            + (stored ? " -> structure storage" : " -> dropped at station"));
            it.remove();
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
        if (lamp.boardingSuppressedUntilUndock) {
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
