package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.FreightSettings;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VillageOutboundQueueTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;

    private static VillageOutboundQueue queue(int capacity) {
        return new VillageOutboundQueue("village-a", capacity);
    }

    private static void offerAll(VillageOutboundQueue q, int fromInclusive, int toInclusive) {
        for (int i = fromInclusive; i <= toInclusive; i++) {
            assertTrue(q.offer("o" + i), "offer o" + i);
        }
    }

    private static List<String> orderIds(List<VillageOutboundQueue.QueuedPackage> packages) {
        List<String> ids = new ArrayList<>();
        for (VillageOutboundQueue.QueuedPackage pkg : packages) {
            ids.add(pkg.orderId());
        }
        return ids;
    }

    // ------------------------------------------------------------------ capacity

    @Test
    void defaultCapacityComesFromSettingsAndIs1024() {
        VillageOutboundQueue q = new VillageOutboundQueue("village-a", S);
        assertEquals(1024, S.villageOutboundQueueLimit());
        assertEquals(1024, q.capacity());
        assertEquals(1024, q.remainingCapacity());
        assertFalse(q.isAtCapacity());

        for (int i = 0; i < 1024; i++) {
            assertTrue(q.offer("bulk-" + i), "offer #" + i);
        }
        assertEquals(1024, q.queuedCount());
        assertEquals(1024, q.totalPending());
        assertTrue(q.isAtCapacity());
        assertEquals(0, q.remainingCapacity());
        assertFalse(q.offer("one-too-many"), "at capacity the queue must refuse new orders");
        assertEquals(1024, q.totalPending());
    }

    @Test
    void capacityCountsQueuedPlusBoxAndIsReleasedByTakeAndComplete() {
        VillageOutboundQueue q = queue(4);
        offerAll(q, 1, 4);
        assertTrue(q.isAtCapacity());
        assertFalse(q.offer("o5"));

        // Materializing moves one order from the queue to the box: still 4 pending -> still full.
        VillageOutboundQueue.QueuedPackage first = q.materializeNextToBox().orElseThrow();
        assertEquals("o1", first.orderId());
        assertEquals(3, q.queuedCount());
        assertEquals(1, q.boxPackage().isPresent() ? 1 : 0);
        assertEquals(4, q.totalPending());
        assertTrue(q.isAtCapacity());
        assertFalse(q.offer("o5"));

        // Manual pickup removes one parcel from the village: capacity is released and auto-refill keeps the box full.
        VillageOutboundQueue.QueuedPackage taken = q.takeFromBoxManually().orElseThrow();
        assertEquals("o1", taken.orderId());
        assertEquals("o2", q.boxPackage().orElseThrow().orderId());
        assertEquals(2, q.queuedCount());
        assertEquals(3, q.totalPending());
        assertEquals(1, q.remainingCapacity());
        assertFalse(q.isAtCapacity());
        assertTrue(q.offer("o5"));
        assertEquals(4, q.totalPending());
        assertTrue(q.isAtCapacity());
        assertFalse(q.offer("o6"));

        // Completing a queued order removes it and releases capacity again.
        assertTrue(q.complete("o3"));
        assertEquals(List.of("o4", "o5"), q.queuedOrderIds());
        assertEquals("o2", q.boxPackage().orElseThrow().orderId());
        assertEquals(1, q.remainingCapacity());
        assertTrue(q.offer("o6"));
        // Re-completing and re-offering a completed order are refused.
        assertFalse(q.complete("o3"));
        assertFalse(q.offer("o3"));
    }

    @Test
    void zeroCapacityQueueAcceptsNothingAndNegativeCapacityIsRejected() {
        VillageOutboundQueue q = queue(0);
        assertEquals(0, q.capacity());
        assertTrue(q.isAtCapacity());
        assertEquals(0, q.remainingCapacity());
        assertFalse(q.offer("o1"));
        assertTrue(q.materializeNextToBox().isEmpty());
        assertTrue(q.takeFromBoxManually().isEmpty());
        VillageOutboundQueue.TrainArrivalResult result = q.onTrainArrival(5);
        assertTrue(result.loaded().isEmpty());
        assertEquals(5, result.remainingSlots());
        assertTrue(result.boxAfter().isEmpty());
        assertEquals(0, result.queuedAfter());
        assertEquals(0, q.totalPending());

        assertThrows(IllegalArgumentException.class, () -> queue(-1));
        assertThrows(IllegalArgumentException.class, () -> new VillageOutboundQueue(" ", 10));
        assertThrows(NullPointerException.class, () -> new VillageOutboundQueue("v", (FreightSettings) null));
    }

    // ------------------------------------------------------------------ receiving box <= 1

    @Test
    void boxNeverHoldsMoreThanOnePackage() {
        VillageOutboundQueue q = queue(10);
        assertTrue(q.materializeNextToBox().isEmpty(), "empty queue yields no package");
        offerAll(q, 1, 3);
        VillageOutboundQueue.QueuedPackage pkg = q.materializeNextToBox().orElseThrow();
        assertEquals("o1", pkg.orderId());
        assertTrue(q.materializeNextToBox().isEmpty(), "box already occupied: must not create a second package");
        assertEquals(pkg, q.boxPackage().orElseThrow());
        assertEquals(2, q.queuedCount());
        assertEquals(3, q.totalPending());
        assertTrue(q.isPending("o1"));
        assertTrue(q.isPending("o2"));
        assertFalse(q.isPending("o4"));
    }

    @Test
    void manualTakeReturnsFifoAndAutoMaterializesNextOrder() {
        VillageOutboundQueue q = queue(10);
        offerAll(q, 1, 4);
        assertEquals("o1", q.materializeNextToBox().orElseThrow().orderId());

        Set<String> packageIds = new HashSet<>();

        VillageOutboundQueue.QueuedPackage p1 = q.takeFromBoxManually().orElseThrow();
        assertEquals("o1", p1.orderId());
        assertEquals("o2", q.boxPackage().orElseThrow().orderId());
        assertEquals(List.of("o3", "o4"), q.queuedOrderIds());
        assertEquals(3, q.totalPending());

        VillageOutboundQueue.QueuedPackage p2 = q.takeFromBoxManually().orElseThrow();
        assertEquals("o2", p2.orderId());
        assertEquals("o3", q.boxPackage().orElseThrow().orderId());
        assertEquals(List.of("o4"), q.queuedOrderIds());

        VillageOutboundQueue.QueuedPackage p3 = q.takeFromBoxManually().orElseThrow();
        assertEquals("o3", p3.orderId());
        assertEquals("o4", q.boxPackage().orElseThrow().orderId());
        assertTrue(q.queuedOrderIds().isEmpty());

        VillageOutboundQueue.QueuedPackage p4 = q.takeFromBoxManually().orElseThrow();
        assertEquals("o4", p4.orderId());
        assertTrue(q.boxPackage().isEmpty(), "queue is empty so the box stays empty");
        assertEquals(0, q.totalPending());
        assertTrue(q.takeFromBoxManually().isEmpty(), "taking from an empty box yields nothing");
        assertTrue(q.boxPackage().isEmpty());

        for (VillageOutboundQueue.QueuedPackage pkg : List.of(p1, p2, p3, p4)) {
            assertTrue(packageIds.add(pkg.packageId()), "package ids must be unique: " + pkg.packageId());
        }
    }

    // ------------------------------------------------------------------ train arrival

    @Test
    void trainArrivalLoadsSeveralOrdersFromQueueUpToFreeSlots() {
        VillageOutboundQueue q = queue(10);
        offerAll(q, 1, 5);
        VillageOutboundQueue.TrainArrivalResult result = q.onTrainArrival(3);

        assertEquals(List.of("o1", "o2", "o3"), orderIds(result.loaded()));
        assertEquals(0, result.loadedFromBox());
        assertEquals(3, result.loadedFromQueue());
        assertEquals(3, result.totalLoaded());
        assertEquals(0, result.remainingSlots(), "must never load more orders than free slots");
        // 2 orders remain: the next one is materialized into the box (<= 1) and one stays queued.
        assertEquals("o4", result.boxAfter().orElseThrow().orderId());
        assertEquals(1, result.queuedAfter());
        assertEquals(2, result.totalPending());
        assertEquals(result.boxAfter(), q.boxPackage());
        assertEquals(List.of("o5"), q.queuedOrderIds());
        assertEquals(2, q.totalPending());

        // Next arrival: box package first, then the last queued order; 8 slots remain free.
        VillageOutboundQueue.TrainArrivalResult second = q.onTrainArrival(10);
        assertEquals(List.of("o4", "o5"), orderIds(second.loaded()));
        assertEquals(1, second.loadedFromBox());
        assertEquals(1, second.loadedFromQueue());
        assertEquals(8, second.remainingSlots());
        assertTrue(second.boxAfter().isEmpty());
        assertEquals(0, second.queuedAfter());
        assertEquals(0, q.totalPending());

        Set<String> seen = new HashSet<>();
        for (VillageOutboundQueue.QueuedPackage pkg : result.loaded()) {
            assertTrue(seen.add(pkg.orderId()));
        }
        for (VillageOutboundQueue.QueuedPackage pkg : second.loaded()) {
            assertTrue(seen.add(pkg.orderId()), "order loaded twice: " + pkg.orderId());
        }
        assertEquals(Set.of("o1", "o2", "o3", "o4", "o5"), seen);
    }

    @Test
    void trainArrivalLoadsExistingBoxPackageFirstThenRefillsBox() {
        VillageOutboundQueue q = queue(10);
        offerAll(q, 1, 4);
        VillageOutboundQueue.QueuedPackage boxed = q.materializeNextToBox().orElseThrow();
        assertEquals("o1", boxed.orderId());

        VillageOutboundQueue.TrainArrivalResult result = q.onTrainArrival(2);
        // Box package is the oldest materialized parcel: loaded first, then one from the queue.
        assertEquals("o1", result.loaded().get(0).orderId());
        assertEquals(boxed.packageId(), result.loaded().get(0).packageId(), "box parcel is moved, not duplicated");
        assertEquals("o2", result.loaded().get(1).orderId());
        assertEquals(1, result.loadedFromBox());
        assertEquals(1, result.loadedFromQueue());
        assertEquals(0, result.remainingSlots());
        // Queue had [o3, o4] left: o3 goes to the box, o4 stays queued.
        assertEquals("o3", result.boxAfter().orElseThrow().orderId());
        assertEquals(1, result.queuedAfter());
        assertEquals(2, result.totalPending());
        assertEquals(List.of("o4"), q.queuedOrderIds());
        // No parcel appears both in loaded and pending.
        assertFalse(q.isPending("o1"));
        assertFalse(q.isPending("o2"));
        assertTrue(q.isPending("o3"));
        assertTrue(q.isPending("o4"));

        // Zero free slots: nothing loaded, box package stays in the box, queue untouched.
        VillageOutboundQueue.TrainArrivalResult zero = q.onTrainArrival(0);
        assertTrue(zero.loaded().isEmpty());
        assertEquals(0, zero.loadedFromBox());
        assertEquals(0, zero.loadedFromQueue());
        assertEquals(0, zero.remainingSlots());
        assertEquals("o3", zero.boxAfter().orElseThrow().orderId());
        assertEquals(1, zero.queuedAfter());
        assertEquals(2, q.totalPending());

        // One free slot: only the box package is loaded, box refills with o4.
        VillageOutboundQueue.TrainArrivalResult one = q.onTrainArrival(1);
        assertEquals(List.of("o3"), orderIds(one.loaded()));
        assertEquals(1, one.loadedFromBox());
        assertEquals(0, one.loadedFromQueue());
        assertEquals(0, one.remainingSlots());
        assertEquals("o4", one.boxAfter().orElseThrow().orderId());
        assertEquals(0, one.queuedAfter());
        assertEquals(1, q.totalPending());

        // Loading the last box parcel leaves the box empty.
        VillageOutboundQueue.TrainArrivalResult last = q.onTrainArrival(5);
        assertEquals(List.of("o4"), orderIds(last.loaded()));
        assertEquals(1, last.loadedFromBox());
        assertEquals(0, last.loadedFromQueue());
        assertEquals(4, last.remainingSlots());
        assertTrue(last.boxAfter().isEmpty());
        assertEquals(0, last.queuedAfter());
        assertEquals(0, q.totalPending());
    }

    @Test
    void trainArrivalHandlesEmptyQueueZeroSlotsAndMoreSlotsThanPending() {
        VillageOutboundQueue q = queue(10);
        // Everything empty.
        VillageOutboundQueue.TrainArrivalResult empty = q.onTrainArrival(4);
        assertTrue(empty.loaded().isEmpty());
        assertEquals(4, empty.remainingSlots());
        assertTrue(empty.boxAfter().isEmpty());
        assertEquals(0, empty.queuedAfter());
        assertEquals(0, empty.totalPending());

        // Zero slots with an empty box and a non-empty queue: nothing is loaded, but the box
        // is topped up with one waiting parcel (still <= 1, pending total unchanged).
        offerAll(q, 1, 2);
        VillageOutboundQueue.TrainArrivalResult zero = q.onTrainArrival(0);
        assertTrue(zero.loaded().isEmpty());
        assertEquals(0, zero.remainingSlots());
        assertEquals("o1", zero.boxAfter().orElseThrow().orderId());
        assertEquals(1, zero.queuedAfter());
        assertEquals(2, zero.totalPending());
        assertEquals(2, q.totalPending());

        // More slots than pending orders: loads box + queue, leaves the surplus slots free.
        VillageOutboundQueue.TrainArrivalResult plenty = q.onTrainArrival(10);
        assertEquals(List.of("o1", "o2"), orderIds(plenty.loaded()));
        assertEquals(1, plenty.loadedFromBox());
        assertEquals(1, plenty.loadedFromQueue());
        assertEquals(8, plenty.remainingSlots());
        assertTrue(plenty.boxAfter().isEmpty());
        assertEquals(0, plenty.queuedAfter());
        assertEquals(0, q.totalPending());
    }

    @Test
    void trainArrivalRejectsNegativeSlotsWithoutChangingState() {
        VillageOutboundQueue q = queue(10);
        offerAll(q, 1, 3);
        q.materializeNextToBox();
        assertThrows(IllegalArgumentException.class, () -> q.onTrainArrival(-1));
        assertEquals("o1", q.boxPackage().orElseThrow().orderId());
        assertEquals(List.of("o2", "o3"), q.queuedOrderIds());
        assertEquals(3, q.totalPending());
    }

    // ------------------------------------------------------------------ completion / clearing / duplicates

    @Test
    void completeRemovesQueuedOrBoxOrderAndRefillsBox() {
        VillageOutboundQueue q = queue(5);
        offerAll(q, 1, 3);
        q.materializeNextToBox();
        assertEquals("o1", q.boxPackage().orElseThrow().orderId());

        // Removing a queued order.
        assertTrue(q.complete("o2"));
        assertEquals(List.of("o3"), q.queuedOrderIds());
        assertEquals("o1", q.boxPackage().orElseThrow().orderId());
        assertEquals(2, q.totalPending());

        // Removing the box order refills the box from the queue.
        assertTrue(q.complete("o1"));
        assertEquals("o3", q.boxPackage().orElseThrow().orderId());
        assertEquals(0, q.queuedCount());
        assertEquals(1, q.totalPending());
        assertTrue(q.isCompleted("o1"));
        assertFalse(q.isPending("o1"));
        assertTrue(q.isCompleted(" o1 "));
        assertFalse(q.isCompleted("o4"));

        // Never-pending order: first completion records it (state change) and blocks re-offer.
        assertTrue(q.complete("o9"));
        assertFalse(q.complete("o9"));
        assertFalse(q.offer("o9"));
        assertFalse(q.offer("o1"));
        assertFalse(q.offer("o3"));

        // Clearing empties pending state but keeps completion records.
        q.clear();
        assertEquals(0, q.totalPending());
        assertTrue(q.boxPackage().isEmpty());
        assertEquals(3, q.completedCount());
        assertFalse(q.offer("o1"));
        assertTrue(q.offer("o10"));
        assertTrue(q.materializeNextToBox().isPresent());
    }

    @Test
    void completingAnOrderAlreadyLoadedByATrainOnlyRecordsCompletion() {
        VillageOutboundQueue q = queue(5);
        offerAll(q, 1, 2);
        VillageOutboundQueue.TrainArrivalResult result = q.onTrainArrival(1);
        assertEquals(List.of("o1"), orderIds(result.loaded()));
        assertEquals("o2", q.boxPackage().orElseThrow().orderId());

        assertTrue(q.complete("o1"));
        assertFalse(q.complete("o1"));
        assertFalse(q.offer("o1"));
        assertEquals("o2", q.boxPackage().orElseThrow().orderId());
        assertEquals(1, q.totalPending());
    }

    @Test
    void duplicatePendingOffersAndBlankIdsAreRejected() {
        VillageOutboundQueue q = queue(10);
        assertThrows(IllegalArgumentException.class, () -> q.offer(null));
        assertThrows(IllegalArgumentException.class, () -> q.offer("   "));
        assertThrows(IllegalArgumentException.class, () -> q.complete(null));
        assertThrows(IllegalArgumentException.class, () -> q.complete(" "));

        assertTrue(q.offer("o1"));
        assertFalse(q.offer("o1"), "duplicate in queue");
        assertFalse(q.offer(" o1 "), "trimmed duplicate in queue");
        offerAll(q, 2, 3);
        q.materializeNextToBox();
        assertFalse(q.offer("o1"), "duplicate of the package in the box");
        assertEquals(List.of("o2", "o3"), q.queuedOrderIds());
        assertEquals(3, q.totalPending());

        // Read-only snapshot cannot mutate the queue.
        List<String> snapshot = q.queuedOrderIds();
        assertThrows(UnsupportedOperationException.class, () -> snapshot.add("o99"));
        assertEquals(2, q.queuedCount());
        assertEquals(7, q.remainingCapacity());
    }
}
