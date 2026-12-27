package com.experiencedbutter.villagetransit.freight;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VillageReissueTrackerTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 1_000_000L;
    private static final TradeEntityRef V1 = TradeEntityRef.village("v1");
    private static final TradeEntityRef V2 = TradeEntityRef.village("v2");

    @Test
    void firstTimeoutAutoReissuesOnceAndSecondFailurePenalizesOriginalFirstCarrier() {
        FreightOrder order = villageOrder(40L);
        FreightPackage first = FreightPackage.inBox("pkg-1", "o-vv", "m/dest", true, Map.of(), T0);
        first.takeFromOrigin(CarrierRef.manualPlayer("first-carrier"), T0 + 10, S);
        long firstDeadline = T0 + 10 + S.packageTimeoutMillis();
        assertTrue(first.expireIfDue(firstDeadline));

        VillageReissueTracker tracker = new VillageReissueTracker();
        var decision1 = tracker.onPackageExpired(order, first, firstDeadline, S);
        assertTrue(decision1.expired());
        assertTrue(decision1.reissue());
        assertFalse(decision1.penalize());
        assertEquals("first-carrier", decision1.originalCarrierId());
        assertEquals(1, tracker.reissuesUsed("o-vv"));

        // Reissued package is carried by someone else but fails too.
        FreightPackage second = FreightPackage.inBox("pkg-2", "o-vv", "m/dest", true, Map.of(), firstDeadline);
        second.takeFromOrigin(CarrierRef.train("train-owner"), firstDeadline + 5, S);
        long secondDeadline = firstDeadline + 5 + S.packageTimeoutMillis();
        assertTrue(second.expireIfDue(secondDeadline));
        var decision2 = tracker.onPackageExpired(order, second, secondDeadline, S);
        assertTrue(decision2.expired());
        assertFalse(decision2.reissue());
        assertTrue(decision2.penalize());
        assertEquals("first-carrier", decision2.originalCarrierId());
        assertEquals(80L, decision2.penalty().totalPenalty());
        assertEquals(80L, decision2.penalty().shares().get("first-carrier"));

        // A third failure never reissues or double-penalizes.
        var decision3 = tracker.onPackageExpired(order, second, secondDeadline + 1, S);
        assertFalse(decision3.expired());
        assertFalse(decision3.reissue());
    }

    @Test
    void completionBeforeTimeoutClearsNoPenalty() {
        FreightOrder order = villageOrder(30L);
        FreightPackage pkg = FreightPackage.inBox("p", "o-vv", "m/dest", true, Map.of(), T0);
        pkg.takeFromOrigin(CarrierRef.manualPlayer("alice"), T0 + 1, S);
        var delivered = order.applyVirtualDelivery("p", T0 + 50);
        assertTrue(delivered.completed());
        VillageReissueTracker tracker = new VillageReissueTracker();
        var decision = tracker.onPackageExpired(order, pkg, T0 + 1 + S.packageTimeoutMillis(), S);
        assertFalse(decision.reissue());
        assertFalse(decision.penalize());
        assertEquals("order_closed", decision.reason());
    }

    @Test
    void nonVillageDirectionIsIgnored() {
        FreightOrder orgOrder = FreightOrder.villageDemand("o-org", V1, List.of(OrderLine.of("bread", 2)),
                Set.of("m/a"), Set.of(), 100, 20, T0, S);
        orgOrder.lockOrganization("org", Map.of("leader", 10000));
        FreightPackage pkg = FreightPackage.inBox("p", "o-org", "m/a", false, Map.of("bread", 2), T0);
        pkg.takeFromOrigin(CarrierRef.manualPlayer("alice"), T0 + 1, S);
        pkg.expireIfDue(T0 + 1 + S.packageTimeoutMillis());
        var decision = new VillageReissueTracker().onPackageExpired(orgOrder, pkg,
                T0 + 1 + S.packageTimeoutMillis(), S);
        assertEquals("not_village_to_village", decision.reason());
        assertFalse(decision.reissue());
        assertFalse(decision.penalize());
    }

    @Test
    void structurePenaltySplitsDriverFirstAndOwnerSecond() {
        FreightOrder order = villageOrder(40L);
        FreightPackage first = FreightPackage.inBox("p1", "o-vv", "m/dest", true, Map.of(), T0);
        first.takeFromOrigin(CarrierRef.structure("owner", "driver"), T0 + 1, S);
        long deadline = T0 + 1 + S.packageTimeoutMillis();
        first.expireIfDue(deadline);
        VillageReissueTracker tracker = new VillageReissueTracker();
        assertTrue(tracker.onPackageExpired(order, first, deadline, S).reissue());

        FreightPackage second = FreightPackage.inBox("p2", "o-vv", "m/dest", true, Map.of(), deadline);
        second.takeFromOrigin(CarrierRef.structure("owner", "driver"), deadline + 1, S);
        long secondDeadline = deadline + 1 + S.packageTimeoutMillis();
        second.expireIfDue(secondDeadline);
        var decision = tracker.onPackageExpired(order, second, secondDeadline, S);
        assertTrue(decision.penalize());
        assertEquals(80L, decision.penalty().totalPenalty());
        assertEquals(64L, decision.penalty().shares().get("driver")); // 80% of 80
        assertEquals(16L, decision.penalty().shares().get("owner"));  // 20% of 80
    }

    private static FreightOrder villageOrder(long freight) {
        return FreightOrder.villageToVillage("o-vv", V2, V1,
                List.of(OrderLine.of("bread", 20)), Set.of("m/dest"), Set.of("m"),
                200L, freight, T0, S);
    }
}
