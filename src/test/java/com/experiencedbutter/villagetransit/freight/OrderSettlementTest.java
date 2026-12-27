package com.experiencedbutter.villagetransit.freight;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderSettlementTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 20_000L;
    private static final TradeEntityRef V = TradeEntityRef.village("v");
    private static final TradeEntityRef V2 = TradeEntityRef.village("v2");
    private static final TradeEntityRef O1 = TradeEntityRef.organization("org1");
    private static final TradeEntityRef O2 = TradeEntityRef.organization("org2");

    @Test
    void villageToVillageInvalidBoxDoesNotSettle() {
        FreightOrder order = FreightOrder.villageToVillage("o", V, V2, List.of(OrderLine.of("bread", 2)),
                Set.of("m/a"), Set.of(), 100, 20, T0, S);
        order.applyVirtualDelivery("p", T0 + 1);
        assertFalse(OrderSettlement.onDeliveryCompleted(order, false).paid());
        assertEquals("village_box_invalid_destroy", OrderSettlement.onDeliveryCompleted(order, false).reason());
        var ok = OrderSettlement.onDeliveryCompleted(order, true);
        assertTrue(ok.paid());
        assertEquals(100, ok.goodsAmount());
        assertEquals(20, ok.freightAmount());
    }

    @Test
    void organizationBuyerPrepayOnlyVillageToOrganization() {
        FreightOrder prepaid = FreightOrder.organizationPurchaseFromVillage("o", O1, V,
                List.of(OrderLine.of("axe", 1)), Set.of("m/a"), Set.of(), 100, 20, T0, S);
        var pay = OrderSettlement.prepayment(prepaid);
        assertTrue(pay.paid());
        assertEquals(120, pay.total());
        assertTrue(prepaid.closeOnShipment(T0 + 5));
        var delivery = OrderSettlement.onDeliveryCompleted(prepaid, true);
        assertFalse(delivery.paid());
        assertEquals("prepaid_order_closed_on_ship", delivery.reason());

        FreightOrder cod = FreightOrder.villageDemand("o2", V, List.of(OrderLine.of("axe", 1)),
                Set.of("m/a"), Set.of(), 100, 20, T0, S);
        assertFalse(OrderSettlement.prepayment(cod).paid());
    }

    @Test
    void villageBuyerInvalidBoxNoSettlementDestroy() {
        FreightOrder order = FreightOrder.villageDemand("o", V, List.of(OrderLine.of("bread", 2)),
                Set.of("m/a"), Set.of(), 100, 20, T0, S);
        order.lockOrganization("org1", Map.of("leader", 10000));
        assertTrue(order.applyDelivery("p", Map.of("bread", 2), T0 + 1).completed());
        assertFalse(OrderSettlement.onDeliveryCompleted(order, false).paid());
        assertEquals("village_box_invalid_destroy", OrderSettlement.onDeliveryCompleted(order, false).reason());
        assertTrue(OrderSettlement.onDeliveryCompleted(order, true).paid());
    }

    @Test
    void organizationBuyerInvalidBoxStillPays() {
        FreightOrder order = FreightOrder.organizationPurchaseFromOrganization("o", O2, O1,
                List.of(OrderLine.of("bread", 2)), Set.of("m/a"), Set.of(), 100, 20, T0,
                Map.of("leader", 10000), S);
        assertTrue(order.applyDelivery("p", Map.of("bread", 2), T0 + 1).completed());
        var outcome = OrderSettlement.onDeliveryCompleted(order, false);
        assertTrue(outcome.paid());
        assertEquals(120, outcome.total());
        assertEquals("buyer_org_pays_invalid_box", outcome.reason());
    }

    @Test
    void partialOrderIsNotSettledEvenWithActiveBox() {
        FreightOrder order = FreightOrder.villageDemand("o", V, List.of(OrderLine.of("bread", 4)),
                Set.of("m/a"), Set.of(), 100, 20, T0, S);
        order.lockOrganization("org1", Map.of("leader", 10000));
        order.applyDelivery("p", Map.of("bread", 2), T0 + 1);
        assertFalse(OrderSettlement.onDeliveryCompleted(order, true).paid());
        assertEquals("order_not_completed", OrderSettlement.onDeliveryCompleted(order, true).reason());
    }
}
