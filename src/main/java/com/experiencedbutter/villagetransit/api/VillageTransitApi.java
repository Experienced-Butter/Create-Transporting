package com.experiencedbutter.villagetransit.api;

import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;

import java.util.UUID;

/**
 * Public, read-mostly surface for addons.
 *
 * <p>Everything here is stable API: other mods may call these without depending on internals.
 * Addon authors should build against this class only; internal packages may change between minor
 * versions.</p>
 */
public final class VillageTransitApi {

    /** Addons listening to arrivals; called on the server thread after the payout is applied. */
    public interface ArrivalListener {
        void onArrival(ArrivalSummary summary);
    }

    private static final java.util.List<ArrivalListener> LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();

    private VillageTransitApi() {
    }

    public static void registerArrivalListener(ArrivalListener listener) {
        LISTENERS.add(listener);
    }

    public static void removeArrivalListener(ArrivalListener listener) {
        LISTENERS.remove(listener);
    }

    /** Internal: fans out one settlement to addons. */
    public static void fireArrival(ArrivalSummary summary) {
        for (ArrivalListener listener : LISTENERS) {
            try {
                listener.onArrival(summary);
            } catch (RuntimeException ignored) {
                // A broken addon must never break the payout path.
            }
        }
    }

    /** Village station state snapshot, or {@code null} when there is no station at that position. */
    public static Snapshot station(ServerLevel level, BlockPos pos) {
        VillageTransitData data = VillageTransitData.get(level.getServer());
        StationRecord record = data.get(GlobalPos.of(level.dimension(), pos));
        if (record == null) {
            return null;
        }
        return new Snapshot(record.state.name(), record.villagers, record.employed, record.beds,
                record.workstations, record.passengers.size(), record.villageId);
    }

    /** Current wallet balance in cents (1/10 of a coin). */
    public static long balance(ServerLevel level, UUID player) {
        return VillageTransitData.get(level.getServer()).balance(player);
    }

    /** Adds (or removes, with a negative amount) cents to a player's wallet; never goes below zero. */
    public static void addBalance(ServerLevel level, UUID player, long cents) {
        VillageTransitData.get(level.getServer()).addBalance(player, cents);
    }

    /** True when the aviation integration is loaded and usable. */
    public static boolean aviationAvailable() {
        return com.experiencedbutter.villagetransit.aviation.AviationCompat.available();
    }

    /** Immutable view of one village station. */
    public record Snapshot(String state, int villagers, int employed, int beds, int workstations,
                           int travellers, String villageId) {
    }
}
