package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.LampRecord;
import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.passenger.SeatBlockEntity;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects physical structures splitting or merging without relying on events (Sable has none).
 *
 * <p>Every poll the live structure ids are snapshotted together with their nameplate. When an id disappears
 * and new ones appear, the travellers of the old id are handed to the new structure wherever their seat
 * positions still exist, anything unplaceable returns to the nearest village, and the nameplate follows the
 * half chosen by {@code aeronautics.split.mainRule}. The other halves may inherit the name for a while.</p>
 */
public final class AviationSplitWatch {

    private record Snapshot(String name, int seats) {
    }

    private static Map<UUID, Snapshot> known = Map.of();
    /** First tick each structure id was seen, used to keep the older name when two structures merge. */
    private static final Map<UUID, Long> FIRST_SEEN = new ConcurrentHashMap<>();
    /** Structure id -> epoch millis when an inherited name must be dropped again. */
    private static final Map<UUID, Long> INHERITED = new ConcurrentHashMap<>();

    private AviationSplitWatch() {
    }

    /** Set when a poll was skipped because no player was online; the next poll only rebuilds the baseline. */
    private static boolean needsResync;

    public static void poll(ServerLevel level, VillageTransitData data) {
        Map<UUID, Object> liveObjects = SubLevelIndex.byId(level);
        if (level.players().isEmpty()) {
            if (!liveObjects.isEmpty()) {
                needsResync = true;
            }
            return;
        }
        Map<UUID, Snapshot> live = new HashMap<>(liveObjects.size());
        for (Map.Entry<UUID, Object> entry : liveObjects.entrySet()) {
            live.put(entry.getKey(), new Snapshot(SableBridge.name(entry.getValue()).orElse(""),
                    SeatBlockEntity.seatsOf(entry.getKey()).size()));
        }
        long nowTick = level.getGameTime();
        clearExpiredInheritance(liveObjects, nowTick);

        if (needsResync) {
            // Structures may have loaded, unloaded or changed while nobody was looking; do not report a split/merge
            // across that gap, just re-baseline.
            needsResync = false;
            known = live;
            live.keySet().forEach(id -> FIRST_SEEN.putIfAbsent(id, nowTick));
            return;
        }

        // A stable fleet still needs fresh names and seat counts, but both ID differences are empty.
        if (live.keySet().equals(known.keySet())) {
            known = live;
            return;
        }

        Set<UUID> appeared = new HashSet<>(live.keySet());
        appeared.removeAll(known.keySet());
        Set<UUID> vanished = new HashSet<>(known.keySet());
        vanished.removeAll(live.keySet());
        Map<UUID, Snapshot> previous = known;
        known = live;
        for (UUID id : appeared) {
            FIRST_SEEN.putIfAbsent(id, nowTick);
        }
        for (UUID id : vanished) {
            FIRST_SEEN.remove(id);
        }

        if (appeared.isEmpty() || vanished.isEmpty()) {
            return;
        }
        CreateVillageTransit.LOGGER.info(appeared.size() == 1 && vanished.size() >= 2 ? "[merge] appeared={} vanished={}" : "[split] appeared={} vanished={}", appeared.size(), vanished.size());
        Map<UUID, Set<BlockPos>> seatsByStructure = new HashMap<>(appeared.size());
        for (UUID newId : appeared) {
            seatsByStructure.put(newId, SeatBlockEntity.seatsOf(newId));
        }
        for (UUID oldId : vanished) {
            TrainManifest oldManifest = data.peekManifest(oldId);
            int moved = 0;
            int returned = 0;
            if (oldManifest != null && !oldManifest.isEmpty()) {
                for (UUID newId : appeared) {
                    TrainManifest target = data.manifest(newId);
                    Set<BlockPos> seats = seatsByStructure.get(newId);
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
            }

            String oldName = previous.getOrDefault(oldId, new Snapshot("", 0)).name();
            UUID main = chooseMain(appeared, live, data);
            if (!oldName.isBlank() && main != null) {
                SableBridge.setName(liveObjects.get(main), oldName);
                int inherited = 0;
                long expiry = level.getGameTime() + VTConfig.get().aviationInheritNameMinutes * 1_200L;
                if (VTConfig.get().aviationInheritNameMinutes > 0) {
                    for (UUID other : appeared) {
                        if (!other.equals(main)) {
                            SableBridge.setName(liveObjects.get(other), oldName);
                            INHERITED.put(other, expiry);
                            inherited++;
                        }
                    }
                }
                CreateVillageTransit.LOGGER.info("[split] {} main={} name={} inherited={} inheritedFor={}min",
                        oldId.toString().substring(0, 8), main.toString().substring(0, 8), oldName, inherited,
                        VTConfig.get().aviationInheritNameMinutes);
            }
            CreateVillageTransit.LOGGER.info("[split] {} -> transferred={} returned={}", oldId.toString().substring(0, 8),
                    moved, returned);
        }
    }

    /**
     * Picks the half that keeps the identity, following {@code aeronautics.split.mainRule} in order:
     * a surviving uuid, then an existing nameplate, then more seats, then a bound connector, then order.
     */
    private static UUID chooseMain(Set<UUID> appeared, Map<UUID, Snapshot> live, VillageTransitData data) {
        List<UUID> candidates = new ArrayList<>(appeared);
        for (String rule : VTConfig.get().aviationMainRule) {
            switch (rule.trim().toUpperCase()) {
                case "HAS_NAME" -> {
                    for (UUID id : candidates) {
                        if (!live.getOrDefault(id, new Snapshot("", 0)).name().isBlank()) {
                            return id;
                        }
                    }
                }
                case "MORE_BLOCKS", "MORE_SEATS" -> {
                    return candidates.stream()
                            .max(Comparator.comparingInt(id -> live.getOrDefault(id, new Snapshot("", 0)).seats()))
                            .orElse(candidates.get(0));
                }
                case "HAS_CONNECTOR" -> {
                    for (UUID id : candidates) {
                        if (hasConnector(id, data)) {
                            return id;
                        }
                    }
                }
                default -> {
                    // KEEP_UUID / ORIGIN_ORDER fall through to the deterministic order below.
                }
            }
        }
        candidates.sort(Comparator.comparing(UUID::toString));
        return candidates.get(0);
    }

    private static boolean hasConnector(UUID structureId, VillageTransitData data) {
        for (Map.Entry<GlobalPos, LampRecord> entry : data.lampEntries()) {
            if (entry.getValue().hasConnector()) {
                return true;
            }
        }
        return false;
    }

    private static void clearExpiredInheritance(Map<UUID, Object> liveObjects, long now) {
        for (var iterator = INHERITED.entrySet().iterator(); iterator.hasNext(); ) {
            var entry = iterator.next();
            if (entry.getValue() > now) {
                continue;
            }
            Object sub = liveObjects.get(entry.getKey());
            if (sub != null) {
                SableBridge.setName(sub, "");
            }
            iterator.remove();
            CreateVillageTransit.LOGGER.info("[split] inherited name expired for {}",
                    entry.getKey().toString().substring(0, 8));
        }
    }

    private static StationRecord nearestVillage(VillageTransitData data) {
        for (Map.Entry<GlobalPos, LampRecord> entry : data.lampEntries()) {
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
        known = Map.of();
        INHERITED.clear();
    }
}
