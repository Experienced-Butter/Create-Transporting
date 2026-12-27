package com.experiencedbutter.villagetransit.freight.box;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReceivingBoxStorageTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 7_000_000L;
    private static final TradeEntityRef VILLAGE = TradeEntityRef.village("village-green");
    private static final BindingTarget VILLAGE_TARGET =
            BindingTarget.connected("station-v", VILLAGE, AddressRegistry.Mode.VILLAGE);

    private static ReceivingBox activeBox(AddressRegistry registry, int capacity) {
        ReceivingBox box = new ReceivingBox("box-1", capacity, T0);
        BoxResult result = box.bindMarket("North", "depot",
                stationId -> "station-v".equals(stationId) ? Optional.of(VILLAGE_TARGET) : Optional.empty(),
                "station-v", T0, S, registry);
        assertTrue(result.accepted(), result.reason());
        return box;
    }

    private static PackageSettlement counting(AtomicInteger calls) {
        return (packageId, orderId, virtual) -> {
            calls.incrementAndGet();
            return SettlementOutcome.success();
        };
    }

    @Test
    void matchedPackageSettlesOnceBeforeStoringAndAutoOutputs() {
        ReceivingBox box = activeBox(new AddressRegistry(), 18);
        List<String> settledCalls = new ArrayList<>();
        List<Boolean> virtualFlags = new ArrayList<>();
        PackageSettlement settlement = (packageId, orderId, virtual) -> {
            settledCalls.add(packageId + "|" + orderId);
            virtualFlags.add(virtual);
            return SettlementOutcome.success();
        };

        ReceiveResult result = box.receivePackage("pkg-1", "order-1", " North / DEPOT ", false, T0 + 100,
                settlement);
        assertTrue(result.accepted(), result.reason());
        assertEquals("", result.reason());
        assertEquals("pkg-1", result.packageId());
        assertTrue(result.matched());
        assertTrue(result.settlementAttempted());
        assertTrue(result.settled());
        assertEquals("", result.settlementFailure());
        assertEquals(1, result.usedSlots());
        assertEquals(17, result.remainingSlots());
        assertEquals(List.of("pkg-1|order-1"), settledCalls);
        assertEquals(List.of(false), virtualFlags);

        assertEquals(1, box.storedCount());
        assertEquals(1, box.matchedCount());
        assertEquals(0, box.mismatchedCount());
        assertFalse(box.isFull());
        StoredPackage stored = box.find("pkg-1").orElseThrow();
        assertEquals("pkg-1", stored.packageId());
        assertEquals("order-1", stored.orderId());
        assertEquals("North / DEPOT", stored.targetAddress());
        assertFalse(stored.virtual());
        assertTrue(stored.matched());
        assertTrue(stored.settled());
        assertFalse(stored.settlementFailed());
        assertEquals("", stored.settlementFailure());
        assertEquals(T0 + 100, stored.storedAtMillis());

        BoxSnapshot snapshot = box.snapshot();
        assertEquals("box-1", snapshot.boxId());
        assertEquals(BoxStatus.ACTIVE, snapshot.status());
        assertEquals("north/depot", snapshot.fullAddress());
        assertEquals(18, snapshot.capacity());
        assertEquals(1, snapshot.storedCount());
        assertEquals(1, snapshot.matchedCount());
        assertEquals(0, snapshot.mismatchedCount());

        List<StoredPackage> output = box.autoOutputMatched();
        assertEquals(1, output.size());
        assertEquals("pkg-1", output.get(0).packageId());
        assertTrue(output.get(0).settled());
        assertEquals(0, box.storedCount());
        assertEquals(1, settledCalls.size()); // auto-output never settles again
        assertTrue(box.autoOutputMatched().isEmpty());
        assertTrue(box.takeMatched().isEmpty());
    }

    @Test
    void defaultCapacityIsEighteenAndFullBoxRejectsWithoutSettling() {
        ReceivingBox box = activeBox(new AddressRegistry(), ReceivingBox.DEFAULT_CAPACITY);
        assertEquals(18, box.capacity());
        AtomicInteger calls = new AtomicInteger();
        PackageSettlement settlement = counting(calls);

        for (int i = 0; i < 18; i++) {
            ReceiveResult result = box.receivePackage("pkg-" + i, "order-" + i, "north/depot", false, T0 + i,
                    settlement);
            assertTrue(result.accepted(), "slot " + i + ": " + result.reason());
            assertEquals(i + 1, result.usedSlots());
            assertEquals(17 - i, result.remainingSlots());
        }
        assertTrue(box.isFull());
        assertEquals(18, box.storedCount());
        assertEquals(18, box.matchedCount());
        assertEquals(0, box.mismatchedCount());
        assertEquals(18, calls.get());

        // 19th package: rejected, no settlement callback, not stored, nothing swallowed by the box.
        ReceiveResult full = box.receivePackage("pkg-18", "order-18", "north/depot", false, T0 + 100, settlement);
        assertFalse(full.accepted());
        assertEquals("box_full", full.reason());
        assertFalse(full.matched());
        assertFalse(full.settlementAttempted());
        assertFalse(full.settled());
        assertEquals("", full.settlementFailure());
        assertEquals(18, full.usedSlots());
        assertEquals(0, full.remainingSlots());
        assertEquals(18, calls.get());
        assertEquals(18, box.storedCount());
        assertTrue(box.find("pkg-18").isEmpty());

        // Taking matched packages frees the slots again.
        assertEquals(18, box.autoOutputMatched().size());
        assertEquals(0, box.storedCount());
        assertEquals(0, box.matchedCount());
        assertFalse(box.isFull());
        ReceiveResult afterFree = box.receivePackage("pkg-18", "order-18", "north/depot", false, T0 + 101,
                settlement);
        assertTrue(afterFree.accepted());
        assertEquals(19, calls.get());
    }

    @Test
    void smallCapacityBoxFreesSlotOnlyWhenPackageRemoved() {
        ReceivingBox box = activeBox(new AddressRegistry(), 2);
        AtomicInteger calls = new AtomicInteger();
        PackageSettlement settlement = counting(calls);

        assertTrue(box.receivePackage("m1", "o1", "north/depot", false, T0 + 1, settlement).accepted());
        assertTrue(box.receivePackage("w1", "o2", "south/depot", false, T0 + 2, settlement).accepted());
        assertEquals(1, calls.get()); // only the matched package settled
        assertEquals(2, box.storedCount());
        assertTrue(box.isFull());

        ReceiveResult full = box.receivePackage("m2", "o3", "north/depot", false, T0 + 3, settlement);
        assertFalse(full.accepted());
        assertEquals("box_full", full.reason());
        assertFalse(full.settlementAttempted());
        assertEquals(1, calls.get());
        assertEquals(2, box.storedCount());
        assertTrue(box.find("m2").isEmpty());

        // auto-output frees only the matched slot; the mismatched package stays.
        List<StoredPackage> out = box.takeMatched();
        assertEquals(1, out.size());
        assertEquals("m1", out.get(0).packageId());
        assertEquals(1, box.storedCount());
        assertEquals(1, box.mismatchedCount());
        assertTrue(box.find("w1").isPresent());
        assertFalse(box.isFull());

        ReceiveResult again = box.receivePackage("m2", "o3", "north/depot", false, T0 + 4, settlement);
        assertTrue(again.accepted(), again.reason());
        assertTrue(again.settled());
        assertEquals(2, calls.get());
        assertEquals(2, again.usedSlots());
        assertEquals(0, again.remainingSlots());
    }

    @Test
    void duplicatePackageIdsAndInvalidArgumentsAreRejected() {
        ReceivingBox box = activeBox(new AddressRegistry(), 18);
        AtomicInteger calls = new AtomicInteger();
        PackageSettlement settlement = counting(calls);

        assertTrue(box.receivePackage("pkg-1", "order-1", "north/depot", false, T0 + 1, settlement).accepted());

        ReceiveResult duplicate = box.receivePackage("  pkg-1  ", "order-2", "north/depot", false, T0 + 2,
                settlement);
        assertFalse(duplicate.accepted());
        assertEquals("duplicate", duplicate.reason());
        assertFalse(duplicate.matched());
        assertFalse(duplicate.settlementAttempted());
        assertEquals(1, calls.get());
        assertEquals(1, box.storedCount());
        assertEquals(1, box.matchedCount());
        assertEquals("order-1", box.find("pkg-1").orElseThrow().orderId());

        assertEquals("blank_id",
                box.receivePackage(null, "order-3", "north/depot", false, T0 + 3, settlement).reason());
        assertEquals("blank_id",
                box.receivePackage("   ", "order-3", "north/depot", false, T0 + 3, settlement).reason());
        assertEquals("blank_order_id",
                box.receivePackage("pkg-2", null, "north/depot", false, T0 + 3, settlement).reason());
        assertEquals("blank_order_id",
                box.receivePackage("pkg-2", "  ", "north/depot", false, T0 + 3, settlement).reason());
        assertEquals("invalid_address",
                box.receivePackage("pkg-2", "order-3", null, false, T0 + 3, settlement).reason());
        assertEquals("invalid_address",
                box.receivePackage("pkg-2", "order-3", "   ", false, T0 + 3, settlement).reason());
        assertEquals("invalid_request",
                box.receivePackage("pkg-2", "order-3", "north/depot", false, T0 + 3, null).reason());

        assertEquals(1, calls.get());
        assertEquals(1, box.storedCount());
        assertTrue(box.find("pkg-2").isEmpty());
        assertTrue(box.find(" ").isEmpty());
        assertTrue(box.find(null).isEmpty());
        assertTrue(box.manualTake(null).isEmpty());
        assertFalse(box.removePackage(" "));
        assertFalse(box.removePackage("pkg-2"));
    }

    @Test
    void mismatchedPackagesAreRetainedWithoutSettlementAndNeverAutoOutput() {
        ReceivingBox box = activeBox(new AddressRegistry(), 18);
        AtomicInteger calls = new AtomicInteger();
        PackageSettlement settlement = counting(calls);

        ReceiveResult wrong = box.receivePackage("wrong-1", "order-1", "south/depot", false, T0 + 1, settlement);
        assertTrue(wrong.accepted());
        assertFalse(wrong.matched());
        assertFalse(wrong.settlementAttempted());
        assertFalse(wrong.settled());
        assertEquals("", wrong.settlementFailure());
        assertEquals(1, wrong.usedSlots());
        assertEquals(17, wrong.remainingSlots());

        // A malformed (non market/suffix) address is still stored as mismatched, never swallowed.
        ReceiveResult malformed = box.receivePackage("wrong-2", "order-2", "not-a-full-address", false, T0 + 2,
                settlement);
        assertTrue(malformed.accepted());
        assertFalse(malformed.matched());
        assertEquals(0, calls.get());
        assertEquals(2, box.storedCount());
        assertEquals(0, box.matchedCount());
        assertEquals(2, box.mismatchedCount());

        StoredPackage wrongStored = box.find("wrong-1").orElseThrow();
        assertFalse(wrongStored.matched());
        assertFalse(wrongStored.settled());
        assertFalse(wrongStored.settlementFailed());
        assertEquals("", wrongStored.settlementFailure());

        // Auto output leaves mismatched packages untouched.
        assertTrue(box.autoOutputMatched().isEmpty());
        assertTrue(box.takeMatched().isEmpty());
        assertEquals(2, box.storedCount());

        // A matched package is output while mismatched ones stay in their slots.
        assertTrue(box.receivePackage("matched-1", "order-3", "NORTH/DEPOT", false, T0 + 3, settlement).accepted());
        assertEquals(1, calls.get());
        List<StoredPackage> out = box.autoOutputMatched();
        assertEquals(1, out.size());
        assertEquals("matched-1", out.get(0).packageId());
        assertEquals(2, box.storedCount());
        assertEquals(2, box.mismatchedCount());
        assertEquals(List.of("wrong-1", "wrong-2"),
                box.storedPackages().stream().map(StoredPackage::packageId).toList());

        // Manual take removes a single misrouted package.
        StoredPackage taken = box.manualTake("wrong-1").orElseThrow();
        assertEquals("wrong-1", taken.packageId());
        assertTrue(box.find("wrong-1").isEmpty());
        assertFalse(box.removePackage("wrong-1"));
        assertTrue(box.removePackage("wrong-2"));
        assertEquals(0, box.storedCount());

        // extractMismatched hands all misrouted packages back.
        assertTrue(box.receivePackage("w3", "o4", "south/depot", false, T0 + 4, settlement).accepted());
        assertTrue(box.receivePackage("w4", "o5", "south/other", false, T0 + 5, settlement).accepted());
        List<StoredPackage> mismatched = box.extractMismatched();
        assertEquals(List.of("w3", "w4"), mismatched.stream().map(StoredPackage::packageId).toList());
        assertEquals(0, box.storedCount());
        assertEquals(1, calls.get());
    }

    @Test
    void matchedSettlementFailureStillStoresPackageWithReasonAndNoRetry() {
        ReceivingBox box = activeBox(new AddressRegistry(), 4);
        AtomicInteger calls = new AtomicInteger();

        // Callback rejects: the package is still stored with matched=true, settled=false, reason kept.
        ReceiveResult failed = box.receivePackage("pkg-1", "order-missing", "north/depot", false, T0 + 1,
                (packageId, orderId, virtual) -> {
                    calls.incrementAndGet();
                    return SettlementOutcome.failure("order_not_found");
                });
        assertTrue(failed.accepted(), failed.reason());
        assertTrue(failed.matched());
        assertTrue(failed.settlementAttempted());
        assertFalse(failed.settled());
        assertEquals("order_not_found", failed.settlementFailure());
        assertEquals(1, calls.get());
        assertEquals(1, failed.usedSlots());
        assertEquals(3, failed.remainingSlots());
        StoredPackage stored = box.find("pkg-1").orElseThrow();
        assertTrue(stored.matched());
        assertFalse(stored.settled());
        assertTrue(stored.settlementFailed());
        assertEquals("order_not_found", stored.settlementFailure());
        assertEquals("order-missing", stored.orderId());
        assertEquals(1, box.matchedCount());
        assertEquals(1, box.storedCount());

        // Callback throws: caught, package stored with settlement_error.
        ReceiveResult thrown = box.receivePackage("pkg-2", "order-2", "north/depot", false, T0 + 2,
                (packageId, orderId, virtual) -> {
                    calls.incrementAndGet();
                    throw new IllegalStateException("boom");
                });
        assertTrue(thrown.accepted(), thrown.reason());
        assertTrue(thrown.matched());
        assertTrue(thrown.settlementAttempted());
        assertFalse(thrown.settled());
        assertEquals("settlement_error", thrown.settlementFailure());
        assertEquals("settlement_error", box.find("pkg-2").orElseThrow().settlementFailure());

        // Callback returns null: treated as a failure, package still stored.
        ReceiveResult nullOutcome = box.receivePackage("pkg-3", "order-3", "north/depot", true, T0 + 3,
                (packageId, orderId, virtual) -> {
                    calls.incrementAndGet();
                    return null;
                });
        assertTrue(nullOutcome.accepted(), nullOutcome.reason());
        assertTrue(nullOutcome.matched());
        assertFalse(nullOutcome.settled());
        assertEquals("settlement_null_result", nullOutcome.settlementFailure());
        assertTrue(box.find("pkg-3").orElseThrow().virtual());
        assertEquals("settlement_null_result", box.find("pkg-3").orElseThrow().settlementFailure());

        // A blank failure reason from the callback is normalized, never lost.
        ReceiveResult blankReason = box.receivePackage("pkg-4", "order-4", "north/depot", false, T0 + 4,
                (packageId, orderId, virtual) -> {
                    calls.incrementAndGet();
                    return SettlementOutcome.failure("   ");
                });
        assertTrue(blankReason.accepted());
        assertFalse(blankReason.settled());
        assertEquals("settlement_rejected", blankReason.settlementFailure());
        assertEquals(4, calls.get());
        assertEquals(4, box.storedCount());
        assertTrue(box.isFull());

        // Matched packages can be auto-output (filter is by address match only),
        // carrying their settlement failure with them, and never settle a second time.
        List<StoredPackage> out = box.autoOutputMatched();
        assertEquals(4, out.size());
        for (StoredPackage pkg : out) {
            assertTrue(pkg.matched());
            assertFalse(pkg.settled());
            assertFalse(pkg.settlementFailure().isEmpty());
        }
        assertEquals("order_not_found", out.get(0).settlementFailure());
        assertEquals("settlement_error", out.get(1).settlementFailure());
        assertEquals("settlement_null_result", out.get(2).settlementFailure());
        assertEquals("settlement_rejected", out.get(3).settlementFailure());
        assertEquals(4, calls.get()); // no retry during auto-output
        assertEquals(0, box.storedCount());
        assertFalse(box.isFull());
    }

    @Test
    void virtualAndRealPackagesBothStoreAndForwardVirtualFlagToSettlement() {
        ReceivingBox box = activeBox(new AddressRegistry(), 18);
        List<String> seen = new ArrayList<>();
        PackageSettlement settlement = (packageId, orderId, virtual) -> {
            seen.add(packageId + ":" + virtual);
            return SettlementOutcome.success();
        };

        ReceiveResult virtualResult = box.receivePackage("virtual-1", "order-v", "north/depot", true, T0 + 1,
                settlement);
        assertTrue(virtualResult.accepted());
        assertTrue(virtualResult.matched());
        assertTrue(virtualResult.settled());
        assertTrue(box.find("virtual-1").orElseThrow().virtual());

        ReceiveResult realResult = box.receivePackage("real-1", "order-r", "north/depot", false, T0 + 2,
                settlement);
        assertTrue(realResult.accepted());
        assertTrue(realResult.settled());
        assertFalse(box.find("real-1").orElseThrow().virtual());

        assertEquals(List.of("virtual-1:true", "real-1:false"), seen);
        assertEquals(2, box.storedCount());

        // Mismatched virtual packages are stored as-is and never settled.
        ReceiveResult wrongVirtual = box.receivePackage("virtual-2", "order-v2", "south/depot", true, T0 + 3,
                settlement);
        assertTrue(wrongVirtual.accepted());
        assertFalse(wrongVirtual.matched());
        assertFalse(wrongVirtual.settlementAttempted());
        assertEquals(2, seen.size());
        assertTrue(box.find("virtual-2").orElseThrow().virtual());
        assertFalse(box.find("virtual-2").orElseThrow().matched());
    }

    @Test
    void suspendedAndQuarantinedBoxesBlockReceiveAndAutoOutput() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = activeBox(registry, 18);
        AtomicInteger calls = new AtomicInteger();
        PackageSettlement settlement = counting(calls);

        assertTrue(box.receivePackage("pkg-1", "order-1", "north/depot", false, T0 + 1, settlement).accepted());
        assertEquals(1, calls.get());

        // SUSPENDED: auto output paused, new packages rejected, stored packages kept.
        assertTrue(box.onStationDisconnected(T0 + 10, registry).accepted());
        assertTrue(box.autoOutputMatched().isEmpty());
        assertTrue(box.takeMatched().isEmpty());
        assertEquals(1, box.storedCount());
        assertTrue(box.find("pkg-1").isPresent());
        ReceiveResult suspended = box.receivePackage("pkg-2", "order-2", "north/depot", false, T0 + 20, settlement);
        assertFalse(suspended.accepted());
        assertEquals("box_suspended", suspended.reason());
        assertFalse(suspended.settlementAttempted());
        assertEquals(1, calls.get());
        assertEquals(1, box.storedCount());
        assertTrue(box.find("pkg-2").isEmpty());

        // After reconnect the stored matched package can be auto-output.
        assertTrue(box.onStationReconnected(T0 + 30, registry).accepted());
        List<StoredPackage> out = box.autoOutputMatched();
        assertEquals(1, out.size());
        assertEquals("pkg-1", out.get(0).packageId());
        assertEquals(1, calls.get());

        // QUARANTINE: receive and auto output blocked; contents stay available for drop/take.
        assertTrue(box.receivePackage("pkg-3", "order-3", "north/depot", false, T0 + 40, settlement).accepted());
        assertTrue(box.remove(T0 + 50, S, registry).accepted());
        assertEquals(BoxStatus.QUARANTINE, box.status());
        assertTrue(box.autoOutputMatched().isEmpty());
        assertEquals(1, box.storedCount());
        ReceiveResult quarantined = box.receivePackage("pkg-4", "order-4", "north/depot", false, T0 + 60,
                settlement);
        assertFalse(quarantined.accepted());
        assertEquals("invalid_state", quarantined.reason());
        assertFalse(quarantined.settlementAttempted());
        assertEquals(2, calls.get());
        List<StoredPackage> drained = box.takeAll();
        assertEquals(1, drained.size());
        assertEquals("pkg-3", drained.get(0).packageId());
        assertEquals(0, box.storedCount());
    }

    @Test
    void addressNormalizationMatchesCaseWhitespaceAndFullWidth() {
        assertEquals("north/green depot", BoxAddresses.normalize(" North / Green   Depot "));
        assertEquals("北境商会/green station", BoxAddresses.normalize("北境商会/ Green Station"));
        assertEquals("north/depot", BoxAddresses.normalize("ＮＯＲＴＨ/ＤＥＰＯＴ"));
        assertEquals("north/depot", BoxAddresses.normalize("north／depot"));
        assertEquals(Optional.of("north/depot"), BoxAddresses.tryNormalize("North/Depot"));
        assertTrue(BoxAddresses.tryNormalize("no-slash").isEmpty());
        assertTrue(BoxAddresses.tryNormalize("").isEmpty());
        assertTrue(BoxAddresses.tryNormalize(null).isEmpty());

        assertTrue(BoxAddresses.matches("north/DEPOT", "North/depot"));
        assertTrue(BoxAddresses.matches(" North / GREEN   DEPOT ", "north/green depot"));
        assertTrue(BoxAddresses.matches("ｎｏｒｔｈ/depot", "NORTH/DEPOT"));
        assertFalse(BoxAddresses.matches("south/depot", "north/depot"));
        assertFalse(BoxAddresses.matches("north/other", "north/depot"));
        assertFalse(BoxAddresses.matches("north", "north/depot"));
        assertFalse(BoxAddresses.matches("north/a/b", "north/a"));
        assertFalse(BoxAddresses.matches(null, "north/depot"));
        assertFalse(BoxAddresses.matches("north/depot", null));
        assertFalse(BoxAddresses.matches("", "north/depot"));

        assertThrows(IllegalArgumentException.class, () -> BoxAddresses.normalize(null));
        assertThrows(IllegalArgumentException.class, () -> BoxAddresses.normalize("north"));
        assertThrows(IllegalArgumentException.class, () -> BoxAddresses.normalize("/depot"));
        assertThrows(IllegalArgumentException.class, () -> BoxAddresses.normalize("north/"));
        assertThrows(IllegalArgumentException.class, () -> BoxAddresses.normalize("a/b/c"));
    }

    @Test
    void valueObjectsEnforceInvariantsAndSnapshotsAreReadOnly() {
        assertEquals("settlement_rejected", SettlementOutcome.failure("  ").reason());
        assertEquals("settlement_rejected", SettlementOutcome.failure(null).reason());
        assertEquals("", SettlementOutcome.success().reason());
        assertEquals("", new SettlementOutcome(true, "ignored").reason());
        assertEquals("order_not_found", SettlementOutcome.failure(" order_not_found ").reason());

        assertThrows(IllegalArgumentException.class,
                () -> new StoredPackage("p", "o", "m/a", false, false, true, "", T0));
        assertThrows(IllegalArgumentException.class,
                () -> new StoredPackage("p", "o", "m/a", false, true, false, "", T0));
        assertThrows(IllegalArgumentException.class,
                () -> new StoredPackage("p", "o", "m/a", false, false, false, "x", T0));
        assertThrows(IllegalArgumentException.class,
                () -> new StoredPackage("p", "o", "m/a", false, true, true, "x", T0));
        assertThrows(IllegalArgumentException.class,
                () -> new StoredPackage(" ", "o", "m/a", false, false, false, "", T0));
        StoredPackage failed = new StoredPackage(" p ", " o ", " m/a ", false, true, false, "order_not_found", T0);
        assertEquals("p", failed.packageId());
        assertEquals("o", failed.orderId());
        assertEquals("m/a", failed.targetAddress());
        assertTrue(failed.settlementFailed());
        assertFalse(new StoredPackage("p", "o", "m/a", true, true, true, "", T0).settlementFailed());
        assertFalse(new StoredPackage("p", "o", "m/a", false, false, false, "", T0).settlementFailed());

        assertThrows(IllegalArgumentException.class, () -> new ReceivingBox("  ", T0));
        assertThrows(IllegalArgumentException.class, () -> new ReceivingBox(null, T0));
        assertThrows(IllegalArgumentException.class, () -> new ReceivingBox("box", 0, T0));
        ReceivingBox box = new ReceivingBox(" box-1 ", 5, T0);
        assertEquals("box-1", box.boxId());
        assertEquals(5, box.capacity());
        assertEquals(18, ReceivingBox.DEFAULT_CAPACITY);

        AddressRegistry registry = new AddressRegistry();
        ReceivingBox active = activeBox(registry, 18);
        AtomicInteger calls = new AtomicInteger();
        assertTrue(active.receivePackage("p1", "o1", "north/depot", false, T0 + 1, counting(calls)).accepted());
        assertTrue(active.receivePackage("w1", "o2", "south/depot", false, T0 + 2, counting(calls)).accepted());
        List<StoredPackage> stored = active.storedPackages();
        List<StoredPackage> snapshotList = active.snapshot().storedPackages();
        assertThrows(UnsupportedOperationException.class, () -> stored.clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshotList.clear());
        assertEquals(2, active.snapshot().storedCount());
        assertEquals(1, active.snapshot().matchedCount());
        assertEquals(1, active.snapshot().mismatchedCount());
    }

    @Test
    void fullLifecycleFlow() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = new ReceivingBox("box-life", 18, T0);
        AtomicInteger calls = new AtomicInteger();
        List<String> settled = new ArrayList<>();
        PackageSettlement settlement = (packageId, orderId, virtual) -> {
            calls.incrementAndGet();
            settled.add(packageId);
            return SettlementOutcome.success();
        };

        // 1. Bind market + station.
        BoxResult bound = box.bindMarket("North", "depot",
                stationId -> "station-v".equals(stationId) ? Optional.of(VILLAGE_TARGET) : Optional.empty(),
                "station-v", T0, S, registry);
        assertTrue(bound.accepted(), bound.reason());
        assertEquals(BoxStatus.ACTIVE, box.status());

        // 2. Matched package arrives: settles once, then auto-output takes it.
        ReceiveResult first = box.receivePackage("m1", "o1", "north/depot", false, T0 + 10, settlement);
        assertTrue(first.accepted());
        assertTrue(first.settled());
        assertEquals(List.of("m1"), settled);
        List<StoredPackage> out = box.autoOutputMatched();
        assertEquals(1, out.size());
        assertEquals("m1", out.get(0).packageId());
        assertEquals(0, box.storedCount());

        // 3. Misrouted package stays stored without settlement.
        ReceiveResult misrouted = box.receivePackage("w1", "o2", "south/depot", false, T0 + 20, settlement);
        assertTrue(misrouted.accepted());
        assertFalse(misrouted.matched());
        assertEquals(1, box.storedCount());
        assertEquals(1, box.mismatchedCount());
        assertEquals(1, calls.get());

        // 4. Station disconnects: no new packages (and no settlement) while suspended.
        assertTrue(box.onStationDisconnected(T0 + 30, registry).accepted());
        ReceiveResult whileDown = box.receivePackage("m2", "o3", "north/depot", false, T0 + 40, settlement);
        assertFalse(whileDown.accepted());
        assertEquals("box_suspended", whileDown.reason());
        assertFalse(whileDown.settlementAttempted());
        assertEquals(1, calls.get());
        assertTrue(registry.find("north/depot").orElseThrow().state() == AddressRegistry.State.SUSPENDED);

        // 5. Station reconnects.
        assertTrue(box.onStationReconnected(T0 + 50, registry).accepted());
        assertEquals(BoxStatus.ACTIVE, box.status());

        // 6. Rename suffix: old address quarantined, new address active.
        BoxResult renamed = box.renameSuffix("new depot", T0 + 60, S, registry);
        assertTrue(renamed.accepted(), renamed.reason());
        assertEquals("north/new depot", box.fullAddress().orElseThrow());
        assertEquals(AddressRegistry.State.QUARANTINE, registry.find("north/depot").orElseThrow().state());
        assertEquals(AddressRegistry.State.ACTIVE, registry.find("north/new depot").orElseThrow().state());

        // 7. A package for the old address no longer matches and is not settled.
        ReceiveResult oldAddress = box.receivePackage("old-1", "o4", "north/depot", false, T0 + 70, settlement);
        assertTrue(oldAddress.accepted());
        assertFalse(oldAddress.matched());
        assertFalse(oldAddress.settlementAttempted());
        assertFalse(oldAddress.settled());
        assertEquals(1, calls.get());
        assertTrue(box.autoOutputMatched().isEmpty());
        assertEquals(2, box.mismatchedCount());
        assertEquals(2, box.storedCount());

        // 8. Another box cannot take the quarantined old address yet.
        ReceivingBox other = new ReceivingBox("box-other", 18, T0);
        BoxResult stolen = other.bindMarket("North", "depot", stationId -> Optional.of(VILLAGE_TARGET),
                "station-v", T0 + 80, S, registry);
        assertFalse(stolen.accepted());
        assertEquals("address_quarantine", stolen.reason());
        assertEquals(BoxStatus.UNBOUND, other.status());

        // 9. A package for the new address settles and is auto-output; mismatched ones remain.
        ReceiveResult newAddress = box.receivePackage("m3", "o5", " North / NEW   Depot ", false, T0 + 90,
                settlement);
        assertTrue(newAddress.accepted(), newAddress.reason());
        assertTrue(newAddress.matched());
        assertTrue(newAddress.settled());
        assertEquals(2, calls.get());
        List<StoredPackage> finalOut = box.autoOutputMatched();
        assertEquals(1, finalOut.size());
        assertEquals("m3", finalOut.get(0).packageId());
        assertEquals(2, box.storedCount());
        assertEquals(0, box.matchedCount());
        assertEquals(2, box.mismatchedCount());
        assertEquals(List.of("w1", "old-1"),
                box.storedPackages().stream().map(StoredPackage::packageId).toList());
        assertEquals(2, calls.get());
    }
}
