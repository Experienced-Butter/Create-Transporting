package com.experiencedbutter.villagetransit.freight;

import com.experiencedbutter.villagetransit.freight.engine.ActionHandler;
import com.experiencedbutter.villagetransit.freight.engine.ApplyResult;
import com.experiencedbutter.villagetransit.freight.engine.MarketCycleEngine;
import com.experiencedbutter.villagetransit.freight.service.FreightPackageSettlementService;
import com.experiencedbutter.villagetransit.freight.service.PackageSettlementResult;
import com.experiencedbutter.villagetransit.freight.state.FreightState;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Settlement / extreme-scenario reliability checks beyond the happy-path suite. */
class FreightReliabilityTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 1_000L;
    private static final long NOW = 50_000L;
    private static final TradeEntityRef ORG_A = TradeEntityRef.organization("org-a");
    private static final TradeEntityRef ORG_B = TradeEntityRef.organization("org-b");
    private static final TradeEntityRef V1 = TradeEntityRef.village("v1");
    private static final TradeEntityRef V2 = TradeEntityRef.village("v2");
    private static final String ADDRESS = "market/box";
    private static final Map<String, Integer> WEIGHTS = Map.of("leader", 10_000);

    private static FreightPackageSettlementService service(FreightState state) {
        return new FreightPackageSettlementService(state, S, () -> NOW);
    }

    private static FreightOrder orgToOrg(FreightState state) {
        FreightOrder order = FreightOrder.organizationPurchaseFromOrganization("order-1", ORG_A, ORG_B,
                List.of(OrderLine.of("bread", 10)), Set.of(ADDRESS), Set.of("market"), 100L, 20L, T0, WEIGHTS, S);
        assertTrue(state.putOrder(order));
        return order;
    }

    private static void bindActiveBox(FreightState state) {
        AddressRegistry.Result result = state.addresses().bind("market", "box", ORG_B,
                AddressRegistry.Mode.ORGANIZATION, "station-1", T0, S);
        assertTrue(result.accepted(), result.reason());
    }

    @Test
    void settlingTheSamePackageTwicePaysAndConsumesProgressOnlyOnce() {
        FreightState state = new FreightState();
        bindActiveBox(state);
        FreightOrder order = orgToOrg(state);
        FreightPackageSettlementService svc = service(state);

        PackageSettlementResult first = svc.settlePackage("pkg-1", order.id(),
                Map.of("bread", 10), false, ADDRESS);
        assertTrue(first.settled());
        assertTrue(first.completed());
        assertTrue(first.payment().paid());
        assertEquals(120L, first.payment().total());
        assertEquals(10, order.lines().get(0).delivered());

        PackageSettlementResult duplicate = svc.settlePackage("pkg-1", order.id(),
                Map.of("bread", 10), false, ADDRESS);
        assertFalse(duplicate.settled());
        assertFalse(duplicate.completed());
        assertFalse(duplicate.payment().paid());
        assertNotEquals("", duplicate.reason());
        assertEquals(10, order.lines().get(0).delivered());
        assertEquals(OrderStatus.COMPLETED, order.status());
    }

    @Test
    void partialPackagesAccumulateAndCompleteOnceThenRejectExtraPackages() {
        FreightState state = new FreightState();
        bindActiveBox(state);
        FreightOrder order = orgToOrg(state);
        FreightPackageSettlementService svc = service(state);

        PackageSettlementResult partial = svc.settlePackage("pkg-a", order.id(),
                Map.of("bread", 6), false, ADDRESS);
        assertTrue(partial.settled());
        assertFalse(partial.completed());
        assertFalse(partial.payment().paid());
        assertEquals("order_not_completed", partial.payment().reason());

        PackageSettlementResult complete = svc.settlePackage("pkg-b", order.id(),
                Map.of("bread", 4), false, ADDRESS);
        assertTrue(complete.settled());
        assertTrue(complete.completed());
        assertTrue(complete.payment().paid());
        assertEquals(100L, complete.payment().goodsAmount());
        assertEquals(20L, complete.payment().freightAmount());

        PackageSettlementResult excess = svc.settlePackage("pkg-c", order.id(),
                Map.of("bread", 1), false, ADDRESS);
        assertFalse(excess.settled());
        assertFalse(excess.payment().paid());
    }

    @Test
    void cancelledOrderRejectsPackagesStillInTransitWithoutPaying() {
        FreightState state = new FreightState();
        FreightOrder order = FreightOrder.villageDemand("demand-1", V1,
                List.of(OrderLine.of("bread", 10)), Set.of(ADDRESS), Set.of("market"),
                100L, 20L, T0, S);
        assertTrue(order.lockOrganization(ORG_A.id(), WEIGHTS));
        assertTrue(state.putOrder(order));
        FreightPackageSettlementService svc = service(state);

        PackageSettlementResult partial = svc.settlePackage("pkg-1", order.id(),
                Map.of("bread", 5), false, ADDRESS);
        assertTrue(partial.settled());
        assertFalse(partial.completed());

        assertTrue(order.cancel(NOW));
        PackageSettlementResult afterCancel = svc.settlePackage("pkg-2", order.id(),
                Map.of("bread", 5), false, ADDRESS);
        assertFalse(afterCancel.settled());
        assertFalse(afterCancel.payment().paid());
        assertEquals(OrderStatus.CANCELLED, order.status());
        assertEquals(5, order.lines().get(0).delivered());
    }

    @Test
    void virtualWaybillCannotBeSettledTwiceEvenAfterCompletion() {
        FreightState state = new FreightState();
        FreightOrder order = FreightOrder.villageToVillage("vv-1", V1, V2,
                List.of(OrderLine.of("bread", 3)), Set.of(ADDRESS), Set.of("market"),
                60L, 10L, T0, S);
        assertTrue(state.putOrder(order));
        FreightPackageSettlementService svc = service(state);

        PackageSettlementResult first = svc.settlePackage("waybill-1", order.id(),
                Map.of(), true, ADDRESS);
        assertTrue(first.settled());
        assertTrue(first.completed());

        PackageSettlementResult again = svc.settlePackage("waybill-1", order.id(),
                Map.of(), true, ADDRESS);
        assertFalse(again.settled());
        assertFalse(again.payment().paid());
        assertEquals(OrderStatus.COMPLETED, order.status());
    }

    @Test
    void addressQuarantineExpiresAtExactDeadlineAndNotBefore() {
        FreightState state = new FreightState();
        AddressRegistry.Result bound = state.addresses().bind("market", "box", V1,
                AddressRegistry.Mode.VILLAGE, "station-1", T0, S);
        assertTrue(bound.accepted(), bound.reason());
        assertTrue(state.addresses().remove(ADDRESS, T0, S).accepted());
        long deadline = T0 + S.addressQuarantineMillis();
        assertEquals(0, state.addresses().purgeExpired(deadline - 1L));
        assertFalse(state.addresses().canReceive(ADDRESS));
        assertEquals(1, state.addresses().purgeExpired(deadline));
    }

    @Test
    void engineRejectsBackwardsClockTicks() {
        ActionHandler handler = action -> ApplyResult.applied(action.orderId());
        MarketCycleEngine engine = new MarketCycleEngine(S, handler, 8);
        engine.tick(100L);
        assertThrows(IllegalArgumentException.class, () -> engine.tick(99L));
        assertEquals(100L, engine.currentGameTick());
    }
}
