package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import net.minecraft.core.GlobalPos;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Passenger mode of a physical structure ("载客状态" tool).
 *
 * <ul>
 *   <li>{@link Mode#NORMAL} — boarding and alighting work as usual.</li>
 *   <li>{@link Mode#PAUSED} — no boarding and no alighting, e.g. while building or rearranging the hold.</li>
 *   <li>{@link Mode#CLEARED} — one-shot: every traveller leaves without a penalty and returns to the nearest
 *       village waiting list; the structure then behaves as {@link Mode#NORMAL}.</li>
 * </ul>
 */
public final class AviationPassengerState {

    public enum Mode {
        NORMAL,
        PAUSED,
        CLEARED
    }

    private static final Map<UUID, Mode> MODES = new ConcurrentHashMap<>();

    private AviationPassengerState() {
    }

    public static Mode mode(UUID structureId) {
        return structureId == null ? Mode.NORMAL : MODES.getOrDefault(structureId, Mode.NORMAL);
    }

    public static void pause(UUID structureId) {
        MODES.put(structureId, Mode.PAUSED);
    }

    public static void resume(UUID structureId) {
        MODES.remove(structureId);
    }

    public static boolean allowsTransfer(UUID structureId) {
        return mode(structureId) == Mode.NORMAL;
    }

    /** Empties the structure and returns everyone to the nearest village; no penalty, no payout. */
    public static int clear(VillageTransitData data, UUID structureId) {
        TrainManifest manifest = data.peekManifest(structureId);
        if (manifest == null || manifest.isEmpty()) {
            return 0;
        }
        StationRecord village = nearestVillage(data);
        int moved = 0;
        for (var stack : manifest.seats().values()) {
            if (Travellers.isTraveller(stack) && village != null) {
                village.passengers.add(stack.copy());
                moved++;
            }
        }
        manifest.seats().clear();
        data.setDirty();
        MODES.remove(structureId);
        return moved;
    }

    private static StationRecord nearestVillage(VillageTransitData data) {
        for (Map.Entry<GlobalPos, com.experiencedbutter.villagetransit.data.LampRecord> entry : data.lampEntries()) {
            if (entry.getValue().hasVillage()) {
                StationRecord village = data.get(entry.getValue().village);
                if (village != null) {
                    return village;
                }
            }
        }
        return null;
    }
}
