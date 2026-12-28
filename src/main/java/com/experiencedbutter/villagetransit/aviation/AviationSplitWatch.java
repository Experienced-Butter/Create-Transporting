package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.LampRecord;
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
import java.util.WeakHashMap;

/**
 * Detects physical structures splitting or merging without relying on events (Sable has none).
 *
 * <p>Every poll the live structure ids are snapshotted together with their nameplate. When an id disappears
 * and new ones appear, the travellers of the old id are handed to the new structure wherever their seat
 * positions still exist, anything unplaceable returns to the nearest village, and the nameplate follows the
 * half chosen by {@code aeronautics.split.mainRule}. The other halves may inherit the name for a while.</p>
 */
public final class AviationSplitWatch {

    record Snapshot(String name, int seats, long firstSeen) {
    }

    // ServerLevel identity scopes both the server and the dimension. No value references the level.
    private static final Map<ServerLevel, Fleet> FLEETS = new WeakHashMap<>();

    static final class Fleet {
        private Map<UUID, Snapshot> known = Map.of();
        private boolean needsResync;
        final Map<UUID, Long> inherited = new HashMap<>(); // expiry in game ticks, not wall time

        void skip() {
            needsResync = true;
        }

        long firstSeen(UUID id, long now) {
            Snapshot previous = known.get(id);
            return previous == null ? now : previous.firstSeen();
        }

        Map<UUID, Snapshot> replace(Map<UUID, Snapshot> live) {
            // A gap (even one with an empty index) is not evidence of a split or merge.
            Map<UUID, Snapshot> previous = needsResync ? live : known;
            known = live;
            needsResync = false;
            return previous;
        }
    }

    private AviationSplitWatch() {
    }

    public static void poll(ServerLevel level, VillageTransitData data) {
        Fleet fleet = FLEETS.computeIfAbsent(level, ignored -> new Fleet());
        if (level.players().isEmpty()) {
            fleet.skip();
            return;
        }
        Map<UUID, Object> liveObjects = SubLevelIndex.byId(level);
        long nowTick = level.getGameTime();
        clearExpiredInheritance(fleet, liveObjects, nowTick);
        Map<UUID, Snapshot> live = new HashMap<>(liveObjects.size());
        for (Map.Entry<UUID, Object> entry : liveObjects.entrySet()) {
            live.put(entry.getKey(), new Snapshot(SableBridge.name(entry.getValue()).orElse(""),
                    SeatBlockEntity.seatsOf(entry.getKey()).size(), fleet.firstSeen(entry.getKey(), nowTick)));
        }

        // A stable fleet still needs fresh names and seat counts, but both ID differences are empty.
        Map<UUID, Snapshot> previous = fleet.replace(live);
        if (live.keySet().equals(previous.keySet())) {
            return;
        }

        Set<UUID> appeared = new HashSet<>(live.keySet());
        appeared.removeAll(previous.keySet());
        Set<UUID> vanished = new HashSet<>(previous.keySet());
        vanished.removeAll(live.keySet());
        if (!appeared.isEmpty() && !vanished.isEmpty()) {
            // A structure that moved to another dimension still owns its manifest and name.
            for (ServerLevel other : level.getServer().getAllLevels()) {
                if (other != level) {
                    vanished.removeAll(SubLevelIndex.byId(other).keySet());
                }
            }
        }

        if (appeared.isEmpty() || vanished.isEmpty()) {
            return;
        }
        CreateVillageTransit.LOGGER.info(appeared.size() == 1 && vanished.size() >= 2 ? "[merge] appeared={} vanished={}" : "[split] appeared={} vanished={}", appeared.size(), vanished.size());
        Map<UUID, Set<BlockPos>> seatsByStructure = new HashMap<>(appeared.size());
        for (UUID newId : appeared) {
            seatsByStructure.put(newId, SeatBlockEntity.seatsOf(newId));
        }
        UUID nameSource = vanished.stream().filter(id -> !previous.get(id).name().isBlank())
                .min(Comparator.<UUID>comparingLong(id -> previous.get(id).firstSeen()).thenComparing(UUID::toString))
                .orElse(null);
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
                        var key = entry.getKey();
                        if (key.kind() != TrainManifest.SeatKey.KIND_SUB_LEVEL || !Travellers.isTraveller(entry.getValue())) {
                            continue;
                        }
                        if (seats.contains(key.local()) && target.seats().putIfAbsent(key, entry.getValue()) == null) {
                            moveHistory(key, oldManifest.mealCount(), target.mealCount());
                            moveHistory(key, oldManifest.mealBonus(), target.mealBonus());
                            moveHistory(key, oldManifest.mealValues(), target.mealValues());
                            moveHistory(key, oldManifest.seatTravelDistance(), target.seatTravelDistance());
                            it.remove();
                            moved++;
                        }
                    }
                }
                GlobalPos reference = AviationSeats.returnReference(data, oldId, oldManifest);
                if (reference != null && reference.dimension().equals(level.dimension())) {
                    returned = AviationSeats.returnTravellers(data, oldManifest, reference);
                }
                if (moved > 0) {
                    data.setDirty();
                }
            }

            if (oldId.equals(nameSource)) {
                String oldName = previous.get(oldId).name();
                UUID main = chooseMain(level, appeared, live, data);
                SableBridge.setName(liveObjects.get(main), oldName);
                fleet.inherited.remove(main);
                int inherited = 0;
                long expiry = nowTick + VTConfig.get().aviationInheritNameMinutes * 1_200L;
                if (VTConfig.get().aviationInheritNameMinutes > 0) {
                    for (UUID other : appeared) {
                        if (!other.equals(main) && SableBridge.setName(liveObjects.get(other), oldName)) {
                            fleet.inherited.put(other, expiry);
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
    private static UUID chooseMain(ServerLevel level, Set<UUID> appeared, Map<UUID, Snapshot> live, VillageTransitData data) {
        List<UUID> candidates = new ArrayList<>(appeared);
        candidates.sort(Comparator.comparing(UUID::toString));
        for (String rule : VTConfig.get().aviationMainRule) {
            switch (rule.trim().toUpperCase()) {
                case "HAS_NAME" -> {
                    for (UUID id : candidates) {
                        if (!live.get(id).name().isBlank()) {
                            return id;
                        }
                    }
                }
                case "MORE_BLOCKS", "MORE_SEATS" -> {
                    int max = candidates.stream().mapToInt(id -> live.get(id).seats()).max().orElseThrow();
                    candidates.removeIf(id -> live.get(id).seats() < max);
                    if (candidates.size() == 1) {
                        return candidates.get(0);
                    }
                }
                case "HAS_CONNECTOR" -> {
                    for (UUID id : candidates) {
                        if (hasConnector(level, id, data)) {
                            return id;
                        }
                    }
                }
                default -> {
                    // KEEP_UUID / ORIGIN_ORDER fall through to the deterministic order below.
                }
            }
        }
        return candidates.get(0);
    }

    private static boolean hasConnector(ServerLevel level, UUID structureId, VillageTransitData data) {
        for (Map.Entry<GlobalPos, LampRecord> entry : data.lampEntries()) {
            GlobalPos connector = entry.getValue().connectorPos;
            if (connector != null && connector.dimension().equals(level.dimension()) && level.isLoaded(connector.pos())
                    && DockBridge.dockedSubLevel(level.getBlockEntity(connector.pos())).filter(structureId::equals).isPresent()) {
                return true;
            }
        }
        return false;
    }

    private static void clearExpiredInheritance(Fleet fleet, Map<UUID, Object> liveObjects, long now) {
        for (var iterator = fleet.inherited.entrySet().iterator(); iterator.hasNext(); ) {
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

    private static <T> void moveHistory(TrainManifest.SeatKey key, Map<TrainManifest.SeatKey, T> source,
                                        Map<TrainManifest.SeatKey, T> target) {
        T value = source.remove(key);
        if (value == null) {
            target.remove(key);
        } else {
            target.put(key, value);
        }
    }

    /** Test hook: forget the snapshot so the next poll reports everything as new. */
    public static void reset() {
        FLEETS.clear();
    }
}
