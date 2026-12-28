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
        try {
            for (TrainManifest.SeatKey seat : seats) {
                if (playerSeats.contains(seat) || occupied.containsKey(seat)) {
                    continue;
                }
                ItemStack passenger = waiting.get(boarded);
                boarded++;
                occupied.put(seat, passenger);
                distances.put(seat, 0.0);
                if (boarded == waiting.size()) {
                    break;
                }
            }
        } finally {
            // Compact the ArrayList only once, including when a later seat fails mid-boarding.
            if (boarded == 1) {
                waiting.remove(0);
            } else if (boarded > 1 && boarded == waiting.size()) {
                waiting.clear();
            } else if (boarded > 1) {
                waiting.subList(0, boarded).clear();
            }
        }
        return boarded;
    }
}
