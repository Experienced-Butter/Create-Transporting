package com.experiencedbutter.villagetransit.freight;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreightOrderTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 10_000L;
    private static final TradeEntityRef VILLAGE_A = TradeEntityRef.village("village-a");
    private static final TradeEntityRef VILLAGE_B = TradeEntityRef.village("village-b");
    private static final TradeEntityRef ORG_GOLD = TradeEntityRef.organization("org-gold");
    private static final TradeEntityRef ORG_BLUE = TradeEntityRef.organization("org-blue");
    private static final Map<String, Integer> WEIGHTS = Map.of("leader", 6000, "helper", 4000);

    @Test
    void villageDemandMustBeLockedBeforeDelivery() {
        FreightOrder order = FreightOrder.villageDemand("o-1", VILLAGE_A,
                List.of(OrderLine.of("minecraft:bread", 40)), Set.of("north/green"), Set.of("north"),
                480, 36, T0, S);
        assertEquals(OrderStatus.OPEN, order.status());
        assertTrue(order.seller().isEmpty());
        assertEquals(OrderPaymentMode.CASH_ON_DELIVERY, order.paymentMode());
        var rejected = order.applyDelivery("p-1", Map.of("minecraft:bread", 10), T0 + 1);
        assertFalse(rejected.accepted());
        assertEquals("order_not_active", rejected.reason());

        assertTrue(order.lockOrganization("org-gold", WEIGHTS));
        assertEquals(OrderStatus.LOCKED, order.status());
        assertEquals(TradeDirection.ORGANIZATION_TO_VILLAGE, order.direction().orElseThrow());
        assertEquals(WEIGHTS, order.weightSnapshotBasisPoints());
        assertEquals("org-gold", order.lockedOrganizationId().orElseThrow());
        // A second organization cannot steal the locked order.
        assertFalse(order.lockOrganization("org-blue", WEIGHTS));
    }

    @Test
    void partialDeliveriesAccumulateUntilWholeOrderCompletes() {
        FreightOrder order = lockedBreadOrder(40);
        var first = order.applyDelivery("p-1", Map.of("minecraft:bread", 15), T0 + 10);
        assertTrue(first.accepted());
        assertFalse(first.completed());
        assertEquals(OrderStatus.PARTIAL, order.status());
        assertEquals(15, first.consumed().get("minecraft:bread"));
        assertEquals(0.375, order.progress(), 1e-9);
        assertEquals(25, order.remainingByItem().get("minecraft:bread"));

        var second = order.applyDelivery("p-2", Map.of("minecraft:bread", 30), T0 + 20);
        assertTrue(second.accepted());
        assertTrue(second.completed());
        assertEquals(OrderStatus.COMPLETED, order.status());
        assertEquals(25, second.consumed().get("minecraft:bread"));
        assertEquals(5, second.excess().get("minecraft:bread"));

        var third = order.applyDelivery("p-3", Map.of("minecraft:bread", 20), T0 + 30);
        assertFalse(third.accepted());
        assertEquals("order_not_active", third.reason());
        assertEquals(OrderStatus.COMPLETED, order.status());
    }

    @Test
    void unrelatedAndExtraItemsAreReportedAsExcessAndNeverCount() {
        FreightOrder order = lockedBreadOrder(20);
        Map<String, Integer> contents = new LinkedHashMap<>();
        contents.put("minecraft:bread", 25);
        contents.put("minecraft:iron_ingot", 4);
        var result = order.applyDelivery("p-1", contents, T0 + 5);
        assertTrue(result.accepted());
        assertTrue(result.completed());
        assertEquals(20, result.consumed().get("minecraft:bread"));
        assertEquals(5, result.excess().get("minecraft:bread"));
        assertEquals(4, result.excess().get("minecraft:iron_ingot"));
        assertFalse(result.consumed().containsKey("minecraft:iron_ingot"));
    }

    @Test
    void orderWithNoMatchingItemsStaysPartialStateUnchanged() {
        FreightOrder order = lockedBreadOrder(20);
        var result = order.applyDelivery("p-1", Map.of("minecraft:iron_ingot", 3), T0 + 5);
        assertTrue(result.accepted());
        assertFalse(result.completed());
        assertEquals("no_matching_items", result.reason());
        assertEquals(OrderStatus.LOCKED, order.status());
        assertEquals(0.0, order.progress(), 1e-9);
        assertEquals(3, result.excess().get("minecraft:iron_ingot"));
    }

    @Test
    void multiLineOrderNeedsEveryLineSatisfied() {
        FreightOrder order = FreightOrder.villageDemand("o-multi", VILLAGE_A,
                List.of(OrderLine.of("minecraft:bread", 8), OrderLine.of("minecraft:apple", 4)),
                Set.of("north/green"), Set.of(), 300, 30, T0, S);
        order.lockOrganization("org-gold", WEIGHTS);
        var first = order.applyDelivery("p-1", Map.of("minecraft:bread", 8, "minecraft:apple", 2), T0 + 1);
        assertFalse(first.completed());
        assertEquals(OrderStatus.PARTIAL, order.status());
        var second = order.applyDelivery("p-2", Map.of("minecraft:apple", 2, "minecraft:bread", 5), T0 + 2);
        assertTrue(second.completed());
        assertEquals(5, second.excess().get("minecraft:bread"));
    }

    @Test
    void villageToVillageVirtualDeliveryCompletesOnceAndRejectsDuplicates() {
        FreightOrder order = FreightOrder.villageToVillage("o-vv", VILLAGE_B, VILLAGE_A,
                List.of(OrderLine.of("minecraft:bread", 20)), Set.of("east/sand"),
                Set.of("east"), 200, 40, T0, S);
        assertEquals(TradeDirection.VILLAGE_TO_VILLAGE, order.direction().orElseThrow());
        assertEquals(OrderStatus.LOCKED, order.status());
        var delivered = order.applyVirtualDelivery("p-virtual-1", T0 + 5);
        assertTrue(delivered.accepted());
        assertTrue(delivered.completed());
        assertEquals(20, delivered.consumed().get("minecraft:bread"));
        assertEquals(OrderStatus.COMPLETED, order.status());
        // Old/reissued duplicates arriving later never settle a second time.
        var duplicate = order.applyVirtualDelivery("p-virtual-2", T0 + 6);
        assertFalse(duplicate.accepted());
        assertEquals("order_not_active", duplicate.reason());
    }

    @Test
    void prepaidVillageToOrganizationClosesOnShipmentAndCannotBeClosedTwice() {
        FreightOrder order = FreightOrder.organizationPurchaseFromVillage("o-pre", ORG_GOLD, VILLAGE_A,
                List.of(OrderLine.of("minecraft:iron_axe", 4)), Set.of("north/blue"),
                Set.of("north"), 800, 40, T0, S);
        assertEquals(TradeDirection.VILLAGE_TO_ORGANIZATION, order.direction().orElseThrow());
        assertEquals(OrderPaymentMode.PREPAID, order.paymentMode());
        assertTrue(order.policy().orElseThrow().closesOnShip());
        assertTrue(order.closeOnShipment(T0 + 50));
        assertEquals(OrderStatus.COMPLETED, order.status());
        assertEquals(T0 + 50, order.shippedAtMillis().orElseThrow());
        assertFalse(order.closeOnShipment(T0 + 60));
    }

    @Test
    void organizationToOrganizationUsesCodAndSellerWeightSnapshot() {
        FreightOrder order = FreightOrder.organizationPurchaseFromOrganization("o-oo", ORG_BLUE, ORG_GOLD,
                List.of(OrderLine.of("minecraft:bread", 10)), Set.of("north/blue"),
                Set.of(), 120, 30, T0, WEIGHTS, S);
        assertEquals(TradeDirection.ORGANIZATION_TO_ORGANIZATION, order.direction().orElseThrow());
        assertEquals(OrderPaymentMode.CASH_ON_DELIVERY, order.paymentMode());
        assertEquals("org-gold", order.lockedOrganizationId().orElseThrow());
        assertEquals(WEIGHTS, order.weightSnapshotBasisPoints());
        assertFalse(order.closeOnShipment(T0 + 10)); // shipping never closes COD orders
        assertEquals(OrderStatus.LOCKED, order.status());
    }

    @Test
    void completionViaShipmentOnlyAppliesToPrepaidDirection() {
        FreightOrder cod = lockedBreadOrder(20);
        assertFalse(cod.closeOnShipment(T0 + 1));
        assertEquals(OrderStatus.LOCKED, cod.status());
    }

    @Test
    void duplicateLinesAndInvalidWeightsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> FreightOrder.villageDemand("bad", VILLAGE_A,
                List.of(OrderLine.of("bread", 2), OrderLine.of("bread", 3)),
                Set.of("north/a"), Set.of(), 100, 10, T0, S));
        FreightOrder order = FreightOrder.villageDemand("o-w", VILLAGE_A,
                List.of(OrderLine.of("bread", 2)), Set.of("north/a"), Set.of(), 100, 10, T0, S);
        assertThrows(IllegalArgumentException.class, () -> order.lockOrganization("org", Map.of("leader", 9000)));
        assertThrows(IllegalArgumentException.class, () -> order.lockOrganization("org", Map.of("leader", 10001)));
        assertFalse(order.lockOrganization(" ", Map.of("leader", 10000)));
    }

    @Test
    void cancelStopsFurtherDeliveries() {
        FreightOrder order = lockedBreadOrder(20);
        assertTrue(order.cancel(T0 + 1));
        assertFalse(order.cancel(T0 + 2));
        assertEquals(OrderStatus.CANCELLED, order.status());
        assertFalse(order.applyDelivery("p", Map.of("minecraft:bread", 1), T0 + 3).accepted());
    }

    private static FreightOrder lockedBreadOrder(int quantity) {
        FreightOrder order = FreightOrder.villageDemand("o-bread", VILLAGE_A,
                List.of(OrderLine.of("minecraft:bread", quantity)), Set.of("north/green"), Set.of("north"),
                12L * quantity, 36, T0, S);
        assertTrue(order.lockOrganization("org-gold", WEIGHTS));
        return order;
    }
}
