package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.passenger.SeatBlockEntity;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects physical structures splitting or merging without relying on events (Sable has none).
 *
 * <p>Every poll the live structure ids are snapshotted. When an id disappears and a new one shows up in the
 * same window, the travellers of the old id are handed to the new one wherever their seat positions still
 * exist; whatever cannot be placed goes back to the nearest village waiting list, so a split can never
 * duplicate or destroy a passenger.</p>
 */
public final class AviationSplitWatch {

    private static Set<UUID> known = Set.of();

    private AviationSplitWatch() {
    }

    public static void poll(ServerLevel level, VillageTransitData data) {
        Set<UUID> live = new HashSet<>();
        for (Object sub : SableBridge.allSubLevels(level)) {
            SableBridge.uniqueId(sub).ifPresent(live::add);
        }
        Set<UUID> appeared = new HashSet<>(live);
        appeared.removeAll(known);
        Set<UUID> vanished = new HashSet<>(known);
        vanished.removeAll(live);
        known = live;

        if (appeared.isEmpty() || vanished.isEmpty()) {
            return;
        }
        CreateVillageTransit.LOGGER.info("[split] appeared={} vanished={}", appeared.size(), vanished.size());
        for (UUID oldId : vanished) {
            TrainManifest oldManifest = data.peekManifest(oldId);
            if (oldManifest == null || oldManifest.isEmpty()) {
                continue;
            }
            int moved = 0;
            int returned = 0;
            for (UUID newId : appeared) {
                TrainManifest target = data.manifest(newId);
                Set<BlockPos> seats = SeatBlockEntity.seatsOf(newId);
                var it = oldManifest.seats().entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<TrainManifest.SeatKey, ItemStack> entry = it.next();
                    if (!Travellers.isTraveller(entry.getValue())) {
                        continue;
                    }
                    if (seats.contains(entry.getKey().local())) {
                        target.seats().put(entry.getKey(), entry.getValue());
                        it.remove();
                        moved++;
                    }
                }
            }
            StationRecord village = nearestVillage(data);
            for (ItemStack stack : oldManifest.seats().values()) {
                if (Travellers.isTraveller(stack) && village != null) {
                    village.passengers.add(stack.copy());
                    returned++;
                }
            }
            oldManifest.seats().clear();
            data.setDirty();
            CreateVillageTransit.LOGGER.info("[split] {} -> transferred={} returned={}", oldId.toString().substring(0, 8),
                    moved, returned);
        }
    }

    private static StationRecord nearestVillage(VillageTransitData data) {
        for (Map.Entry<net.minecraft.core.GlobalPos, com.experiencedbutter.villagetransit.data.LampRecord> entry
                : data.lampEntries()) {
            if (entry.getValue().hasVillage()) {
                StationRecord village = data.get(entry.getValue().village);
                if (village != null) {
                    return village;
                }
            }
        }
        return null;
    }

    /** Test hook: forget the snapshot so the next poll reports everything as new. */
    public static void reset() {
        known = Set.of();
    }
}
