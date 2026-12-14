package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.data.TrainManifest;
import net.minecraft.world.item.ItemStack;

/**
 * Traveller feeding: while a train is travelling, every 10 seconds each loaded shelf tries to feed one
 * traveller. The meal score is accumulated per seat in the manifest and paid out on arrival.
 */
public final class FoodFeeding {

    /** Traveller feeding period while travelling: 10 seconds. */
    public static final int FEED_INTERVAL_TICKS = 200;

    private FoodFeeding() {
    }

    /** @return number of portions that were served this round. */
    public static int feed(TrainManifest manifest) {
        if (manifest.shelves().isEmpty() || manifest.seats().isEmpty()) {
            return 0;
        }
        int served = 0;
        for (TrainManifest.SeatKey shelfKey : manifest.shelfLayout()) {
            ItemStack food = manifest.shelves().get(shelfKey);
            if (food == null || food.isEmpty()) {
                continue;
            }
            FoodProfile profile = FoodRegistry.profile(food);
            if (profile == null) {
                continue;
            }
            TrainManifest.SeatKey rider = pickRider(manifest, shelfKey);
            if (rider == null) {
                continue;
            }
            int score = FoodRules.mealScore(profile.nutrition(), profile.saturation(), profile.effects().size());
            manifest.mealBonus().merge(rider, score, Integer::sum);
            manifest.shelves().remove(shelfKey);
            ItemStack container = FoodEating.containerOf(profile);
            if (!container.isEmpty()) {
                manifest.pendingContainers().add(container);
            }
            served++;
        }
        return served;
    }

    private static TrainManifest.SeatKey pickRider(TrainManifest manifest, TrainManifest.SeatKey shelfKey) {
        TrainManifest.SeatKey fallback = null;
        for (TrainManifest.SeatKey seat : manifest.seats().keySet()) {
            if (seat.carriage() == shelfKey.carriage()) {
                return seat;
            }
            if (fallback == null) {
                fallback = seat;
            }
        }
        return fallback;
    }
}