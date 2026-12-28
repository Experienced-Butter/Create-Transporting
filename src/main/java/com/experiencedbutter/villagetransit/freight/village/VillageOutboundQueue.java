package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.FreightSettings;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Origin-side outbound queue for village-to-village freight of one village
 * (v0.4-RULES 5.4). Pure model: packages and orders are plain id strings, no
 * Minecraft items are involved (village-to-village parcels are virtual
 * waybills).
 *
 * <h2>Capacity</h2>
 * <p>The capacity defaults to {@link FreightSettings#villageOutboundQueueLimit()}
 * (1024) and can be overridden in the constructor. Capacity counts
 * {@link #totalPending()} = queued orders + the (at most one) materialized
 * package in the receiving box. When {@code totalPending() >= capacity}:
 * {@link #offer(String)} refuses new orders (returns {@code false}),
 * {@link #isAtCapacity()} is true and auto-accepting callers should stop
 * generating/accepting village-to-village orders until the queue drops below
 * the limit. Taking a package out manually, a train loading packages or
 * {@link #complete(String)} release capacity again.</p>
 *
 * <h2>Receiving box invariant</h2>
 * <p>The receiving box holds <b>at most one</b> generated village-to-village
 * package waiting for manual pickup, at all times. Queued (not yet
 * materialized) orders are not in transit: they have no package, no 24h timer
 * and no carrier penalty. A package waiting in the box does not start the 24h
 * in-transit timer either; that starts when it leaves the box.</p>
 *
 * <h2>Operations</h2>
 * <ul>
 *   <li>{@link #offer(String)} enqueues an order id at the tail (FIFO). Refused
 *       when at capacity, when the id is already queued or in the box, or when
 *       the id was already completed. {@code offer} does not materialize; call
 *       {@link #materializeNextToBox()} when the box should be filled.</li>
 *   <li>{@link #materializeNextToBox()} pops the queue head into the box when
 *       the box is empty; returns empty when the box is already occupied or the
 *       queue is empty.</li>
 *   <li>{@link #takeFromBoxManually()} removes and returns the box package and
 *       immediately materializes the next queued order into the box (if any),
 *       keeping the box filled with exactly one waiting parcel.</li>
 *   <li>{@link #onTrainArrival(int)} models a train that has already unloaded /
 *       settled the other parcels it carried and now wants to load village-to-
 *       village parcels. Packing order:
 *       <ol>
 *         <li>if the box holds a package and slots are available, that package
 *             (the oldest materialized parcel) is loaded first;</li>
 *         <li>remaining slots are filled directly from the queue head, creating
 *             packages on the fly (several orders per arrival, FIFO, no more
 *             than {@code freeStorageSlots});</li>
 *         <li>afterwards, if the box is empty and the queue is still non-empty,
 *             the next order is materialized into the box so it still holds at
 *             most one (usually exactly one) parcel for manual pickup. If the
 *             box still holds its unshipped package it is left untouched.</li>
 *       </ol>
 *       The already materialized box package is never double-counted in the
 *       queue and never loaded twice. With {@code freeStorageSlots == 0}
 *       nothing is loaded; an occupied box stays as it is, an empty box gets
 *       one waiting parcel if the queue is non-empty (which keeps the box at
 *       ≤ 1 parcel and the pending total unchanged).</li>
 *   <li>{@link #complete(String)} records an order as finished and removes it
 *       from the queue or the box (refilling the box when the box parcel was
 *       removed); completed ids are refused by {@link #offer(String)} so a
 *       finished order can never re-enter the pipeline. {@link #clear()} empties
 *       the queue and the box (it does not record completions).</li>
 * </ul>
 *
 * <p>This class is not thread-safe; the integration layer calls it on the
 * server thread.</p>
 */
public final class VillageOutboundQueue {

    /** A generated village-to-village package (virtual waybill) with its bound order. */
    public record QueuedPackage(String packageId, String orderId) {
        public QueuedPackage {
            if (packageId == null || packageId.isBlank()) {
                throw new IllegalArgumentException("packageId must not be blank");
            }
            if (orderId == null || orderId.isBlank()) {
                throw new IllegalArgumentException("orderId must not be blank");
            }
            packageId = packageId.trim();
            orderId = orderId.trim();
        }
    }

    /**
     * Outcome of {@link #onTrainArrival(int)}.
     *
     * @param loaded          packages loaded by this arrival, in loading order
     *                        (box package first, then packages created from the queue)
     * @param loadedFromBox   number of packages taken from the existing box package (0 or 1)
     * @param loadedFromQueue number of packages created directly from the queue
     * @param remainingSlots  train storage slots left after loading
     * @param boxAfter        package left in the receiving box after the arrival (≤ 1)
     * @param queuedAfter     orders still waiting in the FIFO queue after the arrival
     */
    public record TrainArrivalResult(
            List<QueuedPackage> loaded,
            int loadedFromBox,
            int loadedFromQueue,
            int remainingSlots,
            Optional<QueuedPackage> boxAfter,
            int queuedAfter
    ) {
        public TrainArrivalResult {
            loaded = loaded == null ? List.of() : List.copyOf(loaded);
            if (loadedFromBox < 0 || loadedFromQueue < 0) {
                throw new IllegalArgumentException("loaded counters must be >= 0");
            }
            if (loaded.size() != loadedFromBox + loadedFromQueue) {
                throw new IllegalArgumentException("loaded size must equal loadedFromBox + loadedFromQueue");
            }
            if (remainingSlots < 0) {
                throw new IllegalArgumentException("remainingSlots must be >= 0");
            }
            Objects.requireNonNull(boxAfter, "boxAfter");
            if (queuedAfter < 0) {
                throw new IllegalArgumentException("queuedAfter must be >= 0");
            }
        }

        /** Total number of packages loaded by this arrival. */
        public int totalLoaded() {
            return loaded.size();
        }

        /** Queued orders plus the waiting box package after the arrival. */
        public int totalPending() {
            return queuedAfter + (boxAfter.isPresent() ? 1 : 0);
        }
    }

    private final String villageId;
    private final int capacity;
    private final Deque<String> queued = new ArrayDeque<>();
    /** All queued or materialized order ids, kept in sync for O(1) duplicate checks. */
    private final Set<String> pendingOrderIds = new HashSet<>();
    private final Set<String> completedOrderIds = new HashSet<>();
    private QueuedPackage boxPackage;
    private long packageSequence;

    /** Queue for {@code villageId} with capacity {@code settings.villageOutboundQueueLimit()}. */
    public VillageOutboundQueue(String villageId, FreightSettings settings) {
        this(villageId, Objects.requireNonNull(settings, "settings").villageOutboundQueueLimit());
    }

    /**
     * Queue for {@code villageId} with an explicit capacity override.
     *
     * @param capacity maximum {@link #totalPending()} (queued + box), {@code >= 0};
     *                 {@code 0} means the village can never hold anything
     */
    public VillageOutboundQueue(String villageId, int capacity) {
        if (villageId == null || villageId.isBlank()) {
            throw new IllegalArgumentException("villageId must not be blank");
        }
        if (capacity < 0) {
            throw new IllegalArgumentException("capacity must be >= 0");
        }
        this.villageId = villageId.trim();
        this.capacity = capacity;
    }

    public String villageId() {
        return villageId;
    }

    public int capacity() {
        return capacity;
    }

    // ------------------------------------------------------------------ mutations

    /**
     * Enqueues an order at the tail of the FIFO queue.
     *
     * @return {@code true} if enqueued; {@code false} when the village is at
     *         capacity, the id is already queued / in the box, or the id was
     *         already completed
     * @throws IllegalArgumentException if {@code orderId} is null or blank
     */
    public boolean offer(String orderId) {
        String id = requireOrderId(orderId);
        if (capacity == 0 || isAtCapacity()) {
            return false;
        }
        if (completedOrderIds.contains(id) || isPending(id)) {
            return false;
        }
        queued.addLast(id);
        pendingOrderIds.add(id);
        return true;
    }

    /**
     * Materializes the queue head into the receiving box when the box is empty.
     * Never creates a second box package.
     *
     * @return the newly materialized package, or empty when the box is already
     *         occupied or the queue is empty
     */
    public Optional<QueuedPackage> materializeNextToBox() {
        if (boxPackage != null || queued.isEmpty()) {
            return Optional.empty();
        }
        String orderId = queued.pollFirst();
        boxPackage = new QueuedPackage(nextPackageId(), orderId);
        return Optional.of(boxPackage);
    }

    /**
     * Manual pickup: removes and returns the package waiting in the box, then
     * automatically materializes the next queued order into the box (if any).
     *
     * @return the package that was taken, or empty when the box was empty
     */
    public Optional<QueuedPackage> takeFromBoxManually() {
        if (boxPackage == null) {
            return Optional.empty();
        }
        QueuedPackage taken = boxPackage;
        boxPackage = null;
        pendingOrderIds.remove(taken.orderId());
        materializeNextToBox();
        return Optional.of(taken);
    }

    /**
     * Handles a train arrival that still has {@code freeStorageSlots} free
     * storage slots after the train's own parcels and all other receiving-box
     * parcels were processed elsewhere.
     *
     * <p>Loads the existing box package first when a slot is available, then
     * loads directly from the queue up to the remaining slots. Afterwards the
     * box is topped up with the next queued order when it is empty and the
     * queue is non-empty, so the box always holds at most one package. A box
     * package that could not be loaded (no slots) stays in the box.</p>
     *
     * @param freeStorageSlots remaining storage slots of the train, {@code >= 0}
     * @return what was loaded, the remaining slots and the resulting queue/box state
     * @throws IllegalArgumentException if {@code freeStorageSlots < 0}
     */
    public TrainArrivalResult onTrainArrival(int freeStorageSlots) {
        if (freeStorageSlots < 0) {
            throw new IllegalArgumentException("freeStorageSlots must be >= 0");
        }
        List<QueuedPackage> loaded = new ArrayList<>(Math.min(freeStorageSlots, totalPending()));
        int fromBox = 0;
        int fromQueue = 0;
        int remaining = freeStorageSlots;
        if (boxPackage != null && remaining > 0) {
            loaded.add(boxPackage);
            pendingOrderIds.remove(boxPackage.orderId());
            boxPackage = null;
            fromBox = 1;
            remaining--;
        }
        while (remaining > 0 && !queued.isEmpty()) {
            String orderId = queued.pollFirst();
            pendingOrderIds.remove(orderId);
            loaded.add(new QueuedPackage(nextPackageId(), orderId));
            fromQueue++;
            remaining--;
        }
        if (boxPackage == null) {
            materializeNextToBox();
        }
        return new TrainArrivalResult(loaded, fromBox, fromQueue, remaining,
                Optional.ofNullable(boxPackage), queued.size());
    }

    /**
     * Marks an order as finished and removes its pending state so it can never
     * be materialized, loaded or re-offered again. If the order was the box
     * package, the box is refilled from the queue (when non-empty) to keep the
     * box topped up.
     *
     * @return {@code true} if this call changed state (removed a queued or box
     *         order, or recorded the completion for the first time); {@code false}
     *         when the order was already recorded as completed
     * @throws IllegalArgumentException if {@code orderId} is null or blank
     */
    public boolean complete(String orderId) {
        String id = requireOrderId(orderId);
        boolean changed = completedOrderIds.add(id);
        boolean removedFromBox = false;
        if (boxPackage != null && boxPackage.orderId().equals(id)) {
            boxPackage = null;
            pendingOrderIds.remove(id);
            removedFromBox = true;
            changed = true;
        }
        if (queued.remove(id)) {
            pendingOrderIds.remove(id);
            changed = true;
        }
        if (removedFromBox) {
            materializeNextToBox();
        }
        return changed;
    }

    /** Empties the queue and the box. Completion records are kept. */
    public void clear() {
        queued.clear();
        boxPackage = null;
        pendingOrderIds.clear();
    }

    // ------------------------------------------------------------------ read-only queries

    /** Orders waiting in the FIFO queue (not counting the box package). */
    public int queuedCount() {
        return queued.size();
    }

    /** Package currently waiting in the receiving box (at most one). */
    public Optional<QueuedPackage> boxPackage() {
        return Optional.ofNullable(boxPackage);
    }

    /** Queued orders plus the box package. */
    public int totalPending() {
        return queued.size() + (boxPackage != null ? 1 : 0);
    }

    /** True when {@link #totalPending()} reached the capacity (new offers are refused). */
    public boolean isAtCapacity() {
        return totalPending() >= capacity;
    }

    /** How many more orders fit before {@link #isAtCapacity()} becomes true. */
    public int remainingCapacity() {
        return Math.max(0, capacity - totalPending());
    }

    /** Completed order ids recorded via {@link #complete(String)}. */
    public int completedCount() {
        return completedOrderIds.size();
    }

    public boolean isCompleted(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return false;
        }
        return completedOrderIds.contains(orderId.trim());
    }

    /** True when the order is queued or currently in the box. */
    public boolean isPending(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return false;
        }
        return pendingOrderIds.contains(orderId.trim());
    }

    /** Snapshot of the queued order ids, head first. */
    public List<String> queuedOrderIds() {
        return List.copyOf(queued);
    }

    private String nextPackageId() {
        packageSequence++;
        return villageId + ":pkg:" + packageSequence;
    }

    private static String requireOrderId(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("orderId must not be blank");
        }
        return orderId.trim();
    }
}
