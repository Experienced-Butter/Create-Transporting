package com.experiencedbutter.villagetransit.train;

import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.economy.Rewards;
import com.experiencedbutter.villagetransit.food.MealAllowance;
import com.experiencedbutter.villagetransit.passenger.PassengerData;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Alighting decisions and payouts for one arrival. Kept free of {@code Train} so it can be driven
 * from a command for integration checks.
 */
public final class ArrivalSettlement {

    public record Result(long total, int alighted, int stayed, Set<GlobalPos> origins) {
    }

    private ArrivalSettlement() {
    }

    public static Result settle(TrainManifest manifest, StationRecord village, GlobalPos villageKey,
                                long now, VTConfig.Snapshot cfg, VillageTransitData data) {
        return settle(manifest, village, villageKey, now, cfg, data, false);
    }

    /**
     * @param forceAll when true every NPC traveller gets off at this station (schedule "disembark passengers");
     *                 travellers whose origin is this station are put back on its waiting list and pay nothing.
     */
    public static Result settle(TrainManifest manifest, StationRecord village, GlobalPos villageKey,
                                long now, VTConfig.Snapshot cfg, VillageTransitData data, boolean forceAll) {
        long total = 0L;
        int alighted = 0;
        int stayed = 0;
        Set<GlobalPos> origins = new HashSet<>();

        for (Iterator<Map.Entry<TrainManifest.SeatKey, ItemStack>> iterator = manifest.seats().entrySet().iterator();
             iterator.hasNext(); ) {
            Map.Entry<TrainManifest.SeatKey, ItemStack> entry = iterator.next();
            if (Travellers.isMarker(entry.getValue())) {
                // A player is sitting here; the seat stays occupied.
                stayed++;
                continue;
            }
            PassengerData passenger = Travellers.data(entry.getValue());
            if (passenger == null) {
                manifest.mealCount().remove(entry.getKey());
                manifest.mealBonus().remove(entry.getKey());
                manifest.mealValues().remove(entry.getKey());
                manifest.seatTravelDistance().remove(entry.getKey());
                iterator.remove();
                continue;
            }
            ItemStack aged = Travellers.ageOnBoard(entry.getValue());
            boolean patienceLost = aged == null;
            PassengerData after = patienceLost ? passenger.withPatience(0) : Travellers.data(aged);
            if (forceAll && village != null && DisembarkRules.isOriginAtStation(passenger, villageKey)) {
                // Boarded at this very station (or native to it): just step off and wait here again.
                village.passengers.add((aged != null ? aged : entry.getValue()).copy());
                manifest.mealCount().remove(entry.getKey());
                manifest.mealBonus().remove(entry.getKey());
                manifest.mealValues().remove(entry.getKey());
                manifest.seatTravelDistance().remove(entry.getKey());
                iterator.remove();
                alighted++;
                continue;
            }
            boolean wantsOff = DisembarkRules.wantsOff(forceAll, patienceLost, Rewards.wantsOff(after.purpose(), village, cfg));
            if (!wantsOff) {
                if (cfg.logTransfers) {
                    com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.info(
                            "[stay] purpose={} patience={}->{} villageV={} unemployed={}",
                            after.purpose(), passenger.patience(), after.patience(), village.villagers,
                            String.format("%.2f", village.unemployedRatio()));
                }
                entry.setValue(aged);
                stayed++;
                continue;
            }
            if (cfg.logTransfers) {
                com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.info(
                        "[alight] purpose={} patience={}->{} villageV={} unemployed={} wantsOff={}",
                        after.purpose(), passenger.patience(), after.patience(), village.villagers,
                        String.format("%.2f", village.unemployedRatio()), wantsOff);
            }
            double distance = distanceBetween(passenger.origin(), villageKey, cfg);
            double routeDistance = manifest.seatTravelDistance().getOrDefault(entry.getKey(), 0.0);
            double mealDistance = Math.max(distance, routeDistance);
            java.util.List<Integer> mealPortions = manifest.mealValues().get(entry.getKey());
            int fullMeals = MealAllowance.fullMeals(mealDistance, VTConfig.cateringFullMealSpeed(),
                    VTConfig.foodFeedIntervalTicks());
            long mealPaid = distance > cfg.freeDistance ? MealAllowance.payout(mealPortions, mealDistance) : 0L;
            if (cfg.logTransfers && mealPortions != null && !mealPortions.isEmpty()) {
                int raw = 0;
                for (Integer portion : mealPortions) {
                    raw += portion == null ? 0 : portion;
                }
                com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.info(
                        "[meal] portions={} raw={} straightDistance={} routeDistance={} fullMeals={} overRatio={} paid={}",
                        mealPortions.size(), raw, String.format("%.1f", distance),
                        String.format("%.1f", routeDistance), fullMeals,
                        String.format("%.2f", VTConfig.cateringOverAllowanceRatio()), mealPaid);
            }
            // No income for short hops: coming back to (or near) the origin pays nothing.
            if (distance > cfg.freeDistance) {
                double routeFactor = data.currentRouteFactor(passenger.origin(), villageKey, now, cfg);
                total += Rewards.payout(after.purpose(), after.patience(), distance, routeFactor, cfg);
                total += mealPaid;
            }
            origins.add(passenger.origin());
            manifest.mealCount().remove(entry.getKey());
            manifest.mealBonus().remove(entry.getKey());
            manifest.mealValues().remove(entry.getKey());
            manifest.seatTravelDistance().remove(entry.getKey());
            iterator.remove();
            alighted++;
        }
        return new Result(total, alighted, stayed, origins);
    }

    public static double distanceBetween(GlobalPos from, GlobalPos to, VTConfig.Snapshot cfg) {
        if (from == null || to == null) {
            return 0.0;
        }
        if (!from.dimension().equals(to.dimension())) {
            return cfg.crossDimensionDistance;
        }
        return Math.sqrt(from.pos().distSqr(to.pos()));
    }
}
