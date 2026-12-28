package com.experiencedbutter.villagetransit.train;

import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.Train;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Keeps per-carriage manifest data (travellers, shelf layout/contents, meal bonus/count, pending containers)
 * attached to the <em>carriage</em> rather than the train id + carriage index.
 *
 * <p>Create's own train edits and add-ons such as Steam 'n' Rails' train coupler (splitTrain / combineTrains)
 * rebuild trains with new ids and reorder carriage indices, while the {@link Carriage} objects themselves are
 * moved between trains. We remember which carriage instance carried which index, and whenever a train's
 * carriage list changes we move the saved entries to the carriage's new train and new index. A vanished train
 * that lost all of its carriages to other trains therefore keeps its travellers instead of being treated as
 * dismantled.</p>
 */
public final class TrainRecomposition {

    private static final Map<Carriage, UUID> CARRIAGE_IDS = new WeakHashMap<>();
    private static final Map<UUID, List<UUID>> LAYOUT = new HashMap<>();

    private record Successor(UUID trainId, int order) {
    }

    private TrainRecomposition() {
    }

    public static void reset() {
        CARRIAGE_IDS.clear();
        LAYOUT.clear();
    }

    private static final class Payload {
        final List<Map.Entry<TrainManifest.SeatKey, ItemStack>> seats = new ArrayList<>();
        final List<TrainManifest.SeatKey> layout = new ArrayList<>();
        final List<TrainManifest.SeatKey> shelfLayout = new ArrayList<>();
        final List<Map.Entry<TrainManifest.SeatKey, ItemStack>> shelves = new ArrayList<>();
        final List<Map.Entry<TrainManifest.SeatKey, Integer>> mealBonus = new ArrayList<>();
        final List<Map.Entry<TrainManifest.SeatKey, List<Integer>>> mealValues = new ArrayList<>();
        final List<Map.Entry<TrainManifest.SeatKey, Double>> seatTravelDistance = new ArrayList<>();
        final List<Map.Entry<TrainManifest.SeatKey, Integer>> mealCount = new ArrayList<>();
    }

    public static void reconcile(VillageTransitData data, Collection<Train> trains, boolean firstTick) {
        try {
            reconcileInternal(data, trains, firstTick);
        } catch (Throwable ignored) {
            // never let manifest bookkeeping break train tracking
        }
    }

    private static void reconcileInternal(VillageTransitData data, Collection<Train> trains, boolean firstTick) {
        Map<UUID, List<UUID>> current = LinkedHashMap.newLinkedHashMap(trains.size());
        Set<Carriage> currentCarriages = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Train train : trains) {
            current.put(train.id, carriageIds(train, currentCarriages));
        }
        CARRIAGE_IDS.keySet().retainAll(currentCarriages);
        if (firstTick) {
            LAYOUT.clear();
            LAYOUT.putAll(current);
            return;
        }
        if (current.equals(LAYOUT)) {
            return;
        }

        // Index the first owner in current train order, including during a transient overlap.
        Map<UUID, Successor> owners = HashMap.newHashMap(currentCarriages.size());
        int order = 0;
        for (Map.Entry<UUID, List<UUID>> entry : current.entrySet()) {
            Successor owner = new Successor(entry.getKey(), order++);
            for (UUID id : entry.getValue()) {
                owners.putIfAbsent(id, owner);
            }
        }

        Map<UUID, Payload> pool = new HashMap<>();
        for (Map.Entry<UUID, List<UUID>> entry : LAYOUT.entrySet()) {
            UUID oldTrainId = entry.getKey();
            List<UUID> oldList = entry.getValue();
            TrainManifest manifest = data.peekManifest(oldTrainId);
            if (manifest == null) {
                continue;
            }
            for (int i = 0; i < oldList.size(); i++) {
                UUID carriageId = oldList.get(i);
                if (!owners.containsKey(carriageId)) {
                    continue; // that carriage was really removed / dismantled: leave its entries for the penalty path
                }
                Payload payload = new Payload();
                extract(manifest, i, payload);
                pool.put(carriageId, payload);
                removeCarriage(manifest, i);
            }
        }

        for (Map.Entry<UUID, List<UUID>> entry : current.entrySet()) {
            UUID trainId = entry.getKey();
            List<UUID> ids = entry.getValue();
            TrainManifest target = null;
            for (int newIndex = 0; newIndex < ids.size(); newIndex++) {
                Payload payload = pool.get(ids.get(newIndex));
                if (payload == null) {
                    continue;
                }
                if (target == null) {
                    target = data.manifest(trainId);
                }
                merge(target, payload, newIndex);
            }
        }

        // Pending containers travel with the train: keep them on the same id, otherwise move to the successor
        // that owns the old front carriage (or any successor receiving one of its carriages).
        for (Map.Entry<UUID, List<UUID>> entry : LAYOUT.entrySet()) {
            UUID oldTrainId = entry.getKey();
            if (current.containsKey(oldTrainId)) {
                continue;
            }
            TrainManifest oldManifest = data.peekManifest(oldTrainId);
            if (oldManifest == null || oldManifest.pendingContainers().isEmpty()) {
                continue;
            }
            UUID targetId = containerTarget(entry.getValue(), owners);
            if (targetId != null) {
                data.manifest(targetId).pendingContainers().addAll(oldManifest.pendingContainers());
                oldManifest.pendingContainers().clear();
            }
        }

        // Vanished trains whose data was completely migrated are simply dropped (no dismantle penalty);
        // vanished trains that still hold entries (destroyed carriages) keep their manifest for the usual path.
        for (UUID oldTrainId : LAYOUT.keySet()) {
            if (current.containsKey(oldTrainId)) {
                continue;
            }
            TrainManifest manifest = data.peekManifest(oldTrainId);
            if (manifest != null && isEmpty(manifest)) {
                data.removeManifest(oldTrainId);
            }
        }

        data.setDirty();
        LAYOUT.clear();
        LAYOUT.putAll(current);
    }

    /** Reuse the previous snapshot on steady ticks; never modify it while collecting a new layout. */
    private static List<UUID> carriageIds(Train train, Set<Carriage> currentCarriages) {
        List<UUID> previous = LAYOUT.get(train.id);
        int size = train.carriages.size();
        List<UUID> ids = previous != null && previous.size() == size ? null : new ArrayList<>(size);
        int index = 0;
        for (Carriage carriage : train.carriages) {
            currentCarriages.add(carriage);
            UUID carriageId = CARRIAGE_IDS.get(carriage);
            if (carriageId == null) {
                carriageId = UUID.randomUUID();
                CARRIAGE_IDS.put(carriage, carriageId);
            }
            if (ids == null && !carriageId.equals(previous.get(index))) {
                ids = new ArrayList<>(size);
                for (int i = 0; i < index; i++) {
                    ids.add(previous.get(i));
                }
            }
            if (ids != null) {
                ids.add(carriageId);
            }
            index++;
        }
        return ids == null ? previous : ids;
    }

    /** Prefer the old front; otherwise the first current train wins, not the first surviving old carriage. */
    private static UUID containerTarget(List<UUID> oldList, Map<UUID, Successor> owners) {
        if (oldList.isEmpty()) {
            return null;
        }
        Successor front = owners.get(oldList.getFirst());
        if (front != null && front.trainId() != null) {
            return front.trainId();
        }
        Successor first = null;
        for (UUID id : oldList) {
            Successor owner = owners.get(id);
            if (owner != null && (first == null || owner.order() < first.order())) {
                first = owner;
            }
        }
        return first == null ? null : first.trainId();
    }

    private static boolean isEmpty(TrainManifest manifest) {
        return manifest.seats().isEmpty() && manifest.shelves().isEmpty() && manifest.layout().isEmpty()
                && manifest.shelfLayout().isEmpty()
                && manifest.mealBonus().isEmpty() && manifest.mealValues().isEmpty()
                && manifest.seatTravelDistance().isEmpty() && manifest.mealCount().isEmpty()
                && manifest.pendingContainers().isEmpty();
    }

    private static void extract(TrainManifest manifest, int carriageIndex, Payload payload) {
        for (Map.Entry<TrainManifest.SeatKey, ItemStack> entry : manifest.seats().entrySet()) {
            if (entry.getKey().carriage() == carriageIndex) {
                payload.seats.add(Map.entry(entry.getKey(), entry.getValue()));
            }
        }
        for (TrainManifest.SeatKey key : manifest.layout()) {
            if (key.carriage() == carriageIndex) {
                payload.layout.add(key);
            }
        }
        for (TrainManifest.SeatKey key : manifest.shelfLayout()) {
            if (key.carriage() == carriageIndex) {
                payload.shelfLayout.add(key);
            }
        }
        for (Map.Entry<TrainManifest.SeatKey, ItemStack> entry : manifest.shelves().entrySet()) {
            if (entry.getKey().carriage() == carriageIndex) {
                payload.shelves.add(Map.entry(entry.getKey(), entry.getValue()));
            }
        }
        for (Map.Entry<TrainManifest.SeatKey, Integer> entry : manifest.mealBonus().entrySet()) {
            if (entry.getKey().carriage() == carriageIndex) {
                payload.mealBonus.add(Map.entry(entry.getKey(), entry.getValue()));
            }
        }
        for (Map.Entry<TrainManifest.SeatKey, List<Integer>> entry : manifest.mealValues().entrySet()) {
            if (entry.getKey().carriage() == carriageIndex) {
                payload.mealValues.add(Map.entry(entry.getKey(), new ArrayList<>(entry.getValue())));
            }
        }
        for (Map.Entry<TrainManifest.SeatKey, Double> entry : manifest.seatTravelDistance().entrySet()) {
            if (entry.getKey().carriage() == carriageIndex) {
                payload.seatTravelDistance.add(Map.entry(entry.getKey(), entry.getValue()));
            }
        }
        for (Map.Entry<TrainManifest.SeatKey, Integer> entry : manifest.mealCount().entrySet()) {
            if (entry.getKey().carriage() == carriageIndex) {
                payload.mealCount.add(Map.entry(entry.getKey(), entry.getValue()));
            }
        }
    }

    private static void removeCarriage(TrainManifest manifest, int carriageIndex) {
        manifest.seats().keySet().removeIf(key -> key.carriage() == carriageIndex);
        manifest.layout().removeIf(key -> key.carriage() == carriageIndex);
        manifest.shelfLayout().removeIf(key -> key.carriage() == carriageIndex);
        manifest.shelves().keySet().removeIf(key -> key.carriage() == carriageIndex);
        manifest.mealBonus().keySet().removeIf(key -> key.carriage() == carriageIndex);
        manifest.mealValues().keySet().removeIf(key -> key.carriage() == carriageIndex);
        manifest.seatTravelDistance().keySet().removeIf(key -> key.carriage() == carriageIndex);
        manifest.mealCount().keySet().removeIf(key -> key.carriage() == carriageIndex);
    }

    private static void merge(TrainManifest target, Payload payload, int newCarriage) {
        for (Map.Entry<TrainManifest.SeatKey, ItemStack> entry : payload.seats) {
            target.seats().put(remap(entry.getKey(), newCarriage), entry.getValue());
        }
        for (TrainManifest.SeatKey key : payload.layout) {
            TrainManifest.SeatKey mapped = remap(key, newCarriage);
            if (!target.layout().contains(mapped)) {
                target.layout().add(mapped);
            }
        }
        for (TrainManifest.SeatKey key : payload.shelfLayout) {
            TrainManifest.SeatKey mapped = remap(key, newCarriage);
            if (!target.shelfLayout().contains(mapped)) {
                target.shelfLayout().add(mapped);
            }
        }
        for (Map.Entry<TrainManifest.SeatKey, ItemStack> entry : payload.shelves) {
            target.shelves().put(remap(entry.getKey(), newCarriage), entry.getValue());
        }
        for (Map.Entry<TrainManifest.SeatKey, Integer> entry : payload.mealBonus) {
            target.mealBonus().merge(remap(entry.getKey(), newCarriage), entry.getValue(), Integer::sum);
        }
        for (Map.Entry<TrainManifest.SeatKey, List<Integer>> entry : payload.mealValues) {
            target.mealValues().computeIfAbsent(remap(entry.getKey(), newCarriage), key -> new ArrayList<>())
                    .addAll(entry.getValue());
        }
        for (Map.Entry<TrainManifest.SeatKey, Double> entry : payload.seatTravelDistance) {
            target.seatTravelDistance().merge(remap(entry.getKey(), newCarriage), entry.getValue(), Double::sum);
        }
        for (Map.Entry<TrainManifest.SeatKey, Integer> entry : payload.mealCount) {
            target.mealCount().merge(remap(entry.getKey(), newCarriage), entry.getValue(), Integer::sum);
        }
    }

    private static TrainManifest.SeatKey remap(TrainManifest.SeatKey key, int newCarriage) {
        return new TrainManifest.SeatKey(newCarriage, key.local(), key.kind());
    }
}
