package com.experiencedbutter.villagetransit.train;

import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fills empty passenger seats from a village list, in seat order, skipping seats a player sits on.
 * Separated from {@link TrainTracker} so the rule can be exercised without a real train.
 */
public final class SeatBoarding {

    private SeatBoarding() {
    }

    /** @return how many travellers got on */
    public static int board(TrainManifest manifest, List<TrainManifest.SeatKey> seats,
                            Set<TrainManifest.SeatKey> playerSeats, StationRecord village) {
        List<ItemStack> waiting = village.passengers;
        if (waiting.isEmpty() || seats.isEmpty()) {
            return 0;
        }
        Map<TrainManifest.SeatKey, ItemStack> occupied = manifest.seats();
        Map<TrainManifest.SeatKey, Double> distances = manifest.seatTravelDistance();
        int boarded = 0;
        int consumed = 0;
        try {
            for (TrainManifest.SeatKey seat : seats) {
                if (seat == null || seat.local() == null || playerSeats.contains(seat) || occupied.containsKey(seat)) continue;
                while (consumed < waiting.size() && (waiting.get(consumed) == null || waiting.get(consumed).isEmpty())) consumed++;
                if (consumed == waiting.size()) break;
                ItemStack passenger = waiting.get(consumed);
                manifest.mealCount().remove(seat);
                manifest.mealBonus().remove(seat);
                manifest.mealValues().remove(seat);
                distances.put(seat, 0.0);
                occupied.put(seat, passenger);
                consumed++;
                boarded++;
                if (consumed == waiting.size()) break;
            }
        } finally {
            if (consumed == waiting.size()) waiting.clear();
            else if (consumed > 0) waiting.subList(0, consumed).clear();
        }
        return boarded;
    }
}
