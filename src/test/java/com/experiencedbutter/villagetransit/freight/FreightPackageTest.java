package com.experiencedbutter.villagetransit.freight;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreightPackageTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 100_000L;

    @Test
    void villageToVillagePackageMustBeVirtual() {
        assertThrows(IllegalArgumentException.class, () -> FreightPackage.inBox("p", "o", "m/a", true,
                Map.of("bread", 1), T0));
        assertThrows(IllegalArgumentException.class, () -> FreightPackage.inBox("p", "o", "m/a", false,
                Map.of(), T0));
        FreightPackage virtual = FreightPackage.inBox("p", "o", "m/a", true, Map.of(), T0);
        assertTrue(virtual.virtual());
        assertTrue(virtual.contents().isEmpty());
    }

    @Test
    void timerOnlyStartsWhenPackageLeavesOriginBox() {
        FreightPackage pkg = FreightPackage.inBox("p", "o", "m/a", false, Map.of("bread", 20), T0);
        assertFalse(pkg.expireIfDue(T0 + S.packageTimeoutMillis() * 10));
        assertEquals(FreightPackage.State.IN_BOX, pkg.state());

        CarrierRef carrier = pkg.takeFromOrigin(CarrierRef.manualPlayer("alice"), T0 + 500, S);
        assertEquals("alice", carrier.actorId());
        assertEquals(FreightPackage.State.IN_TRANSIT, pkg.state());
        assertEquals(T0 + 500 + S.packageTimeoutMillis(), pkg.expiresAtMillis());
        assertFalse(pkg.expireIfDue(T0 + 500 + S.packageTimeoutMillis() - 1));
        assertTrue(pkg.expireIfDue(T0 + 500 + S.packageTimeoutMillis()));
        assertEquals(FreightPackage.State.EXPIRED, pkg.state());
    }

    @Test
    void firstCarrierSnapshotIsKeptAcrossTransfers() {
        FreightPackage pkg = FreightPackage.inBox("p", "o", "m/a", false, Map.of("bread", 1), T0);
        pkg.takeFromOrigin(CarrierRef.train("train-owner"), T0 + 1, S);
        assertEquals("train-owner", pkg.firstCarrier().orElseThrow().actorId());
        assertEquals(CarrierRef.Kind.TRAIN, pkg.firstCarrier().orElseThrow().kind());
        // Cannot take out of origin twice.
        assertThrows(IllegalStateException.class, () -> pkg.takeFromOrigin(CarrierRef.manualPlayer("bob"), T0 + 2, S));
    }

    @Test
    void deliveredPackageCannotExpireOrBeDeliveredAgain() {
        FreightPackage pkg = FreightPackage.inBox("p", "o", "m/a", false, Map.of("bread", 1), T0);
        pkg.takeFromOrigin(CarrierRef.manualPlayer("alice"), T0 + 1, S);
        assertTrue(pkg.markDelivered(T0 + 2));
        assertFalse(pkg.markDelivered(T0 + 3));
        assertFalse(pkg.expireIfDue(T0 + 999_999_999L));
        assertEquals(FreightPackage.State.DELIVERED, pkg.state());
    }

    @Test
    void newAndOldPackagesBothStayValidUntilRemainingOrderIsFilled() {
        FreightOrder order = FreightOrder.villageDemand("o", TradeEntityRef.village("v"),
                java.util.List.of(OrderLine.of("bread", 40)), java.util.Set.of("m/a"), java.util.Set.of(),
                480, 36, T0, S);
        order.lockOrganization("org", Map.of("leader", 10000));
        FreightPackage oldPkg = FreightPackage.inBox("old", "o", "m/a", false, Map.of("bread", 30), T0);
        FreightPackage newPkg = FreightPackage.inBox("new", "o", "m/a", false, Map.of("bread", 30), T0);
        oldPkg.takeFromOrigin(CarrierRef.manualPlayer("alice"), T0 + 1, S);
        newPkg.takeFromOrigin(CarrierRef.manualPlayer("bob"), T0 + 2, S);

        var first = order.applyDelivery(oldPkg.packageId(), oldPkg.contents(), T0 + 10);
        assertFalse(first.completed());
        var second = order.applyDelivery(newPkg.packageId(), newPkg.contents(), T0 + 20);
        assertTrue(second.completed());
        assertEquals(10, second.consumed().get("bread"));
        assertEquals(20, second.excess().get("bread"));
        assertEquals(OrderStatus.COMPLETED, order.status());
    }
}
