package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import net.minecraft.core.GlobalPos;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Passenger mode of a physical structure ("载客状态" tool).
 *
 * <ul>
 *   <li>{@link Mode#NORMAL} — boarding and alighting work as usual.</li>
 *   <li>{@link Mode#PAUSED} — no boarding and no alighting, e.g. while building or rearranging the hold. The
 *       paused structure ids are stored in the world data, so a restart keeps the pause.</li>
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

    private AviationPassengerState() {
    }

    public static Mode mode(VillageTransitData data, UUID structureId) {
        if (structureId == null || data == null) {
            return Mode.NORMAL;
        }
        return data.pausedStructures().contains(structureId) ? Mode.PAUSED : Mode.NORMAL;
    }

    public static void pause(VillageTransitData data, UUID structureId) {
        if (data != null && structureId != null && data.pausedStructures().add(structureId)) {
            data.setDirty();
        }
    }

    public static void resume(VillageTransitData data, UUID structureId) {
        if (data != null && structureId != null && data.pausedStructures().remove(structureId)) {
            data.setDirty();
        }
    }

    public static boolean allowsTransfer(VillageTransitData data, UUID structureId) {
        return mode(data, structureId) == Mode.NORMAL;
    }

    /** Empties the structure and returns everyone to the nearest village; no penalty, no payout. */
    public static int clear(VillageTransitData data, UUID structureId) {
        TrainManifest manifest = data.peekManifest(structureId);
        if (manifest == null || manifest.isEmpty()) {
            resume(data, structureId);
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
        resume(data, structureId);
        data.setDirty();
        return moved;
    }

    /** Drops pause flags for structures that are neither live nor referenced by a manifest. */
    public static void retain(VillageTransitData data, Set<UUID> keep) {
        if (data.pausedStructures().retainAll(keep)) {
            data.setDirty();
        }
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
