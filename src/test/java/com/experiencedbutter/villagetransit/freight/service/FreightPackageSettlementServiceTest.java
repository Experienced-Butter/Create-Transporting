package com.experiencedbutter.villagetransit.freight.service;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.DeliveryResult;
import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightPackage;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.OrderLine;
import com.experiencedbutter.villagetransit.freight.OrderPaymentMode;
import com.experiencedbutter.villagetransit.freight.OrderSettlement;
import com.experiencedbutter.villagetransit.freight.OrderStatus;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import com.experiencedbutter.villagetransit.freight.state.FreightState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreightPackageSettlementServiceTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 20_000L;
    private static final long NOW = 50_000L;
    private static final TradeEntityRef V1 = TradeEntityRef.village("v1");
    private static final TradeEntityRef V2 = TradeEntityRef.village("v2");
    private static final TradeEntityRef ORG_A = TradeEntityRef.organization("org-a");
    private static final TradeEntityRef ORG_B = TradeEntityRef.organization("org-b");
    private static final Map<String, Integer> WEIGHTS = Map.of("leader", 10_000);
    private static final String ADDRESS = "market/a";
    private static final Set<String> ADDR = Set.of(ADDRESS);

    private FreightState state;
    private FreightPackageSettlementService service;

    @BeforeEach
    void setUp() {
        state = new FreightState();
        service = new FreightPackageSettlementService(state, S, () -> NOW);
    }

    // ------------------------------------------------------------------ helpers

    private static FreightOrder villageToVillage(String id, int required) {
        return FreightOrder.villageToVillage(id, V1, V2, List.of(OrderLine.of("bread", required)), ADDR, Set.of(),
                100L, 20L, T0, S);
    }

    private FreightOrder lockedDemand(String id, int required) {
        FreightOrder order = FreightOrder.villageDemand(id, V1, List.of(OrderLine.of("bread", required)), ADDR,
                Set.of(), 100L, 20L, T0, S);
        assertTrue(order.lockOrganization(ORG_A.id(), WEIGHTS));
        assertTrue(state.putOrder(order));
        return order;
    }

    private FreightOrder organizationToOrganization(String id, int required) {
        FreightOrder order = FreightOrder.organizationPurchaseFromOrganization(id, ORG_A, ORG_B,
                List.of(OrderLine.of("bread", required)), ADDR, Set.of(), 100L, 20L, T0, WEIGHTS, S);
        assertTrue(state.putOrder(order));
        return order;
    }

    private FreightOrder villageToOrganization(String id, int required) {
        FreightOrder order = FreightOrder.organizationPurchaseFromVillage(id, ORG_A, V1,
                List.of(OrderLine.of("bread", required)), ADDR, Set.of(), 100L, 20L, T0, S);
        assertTrue(state.putOrder(order));
        return order;
    }

    private void bindAddress(String suffix, TradeEntityRef owner, AddressRegistry.Mode mode) {
        AddressRegistry.Result result = state.addresses().bind("market", suffix, owner, mode, "station-1", T0, S);
        assertTrue(result.accepted(), result.reason());
    }

    private void assertNotPaid(OrderSettlement.Outcome payment, String expectedReason) {
        assertFalse(payment.paid());
        assertEquals(0L, payment.goodsAmount());
        assertEquals(0L, payment.freightAmount());
        assertEquals(0L, payment.total());
        assertEquals(expectedReason, payment.reason());
    }

    // ------------------------------------------------------------------ construction

    @Test
    void constructorValidatesArgumentsAndExposesStateAndSettings() {
        assertThrows(NullPointerException.class, () -> new FreightPackageSettlementService(null, S));
        assertThrows(NullPointerException.class, () -> new FreightPackageSettlementService(state, null));
        assertThrows(NullPointerException.class, () -> new FreightPackageSettlementService(null, S, () -> NOW));
        assertThrows(NullPointerException.class, () -> new FreightPackageSettlementService(state, null, () -> NOW));
        assertThrows(NullPointerException.class,
                () -> new FreightPackageSettlementService(state, S, (LongSupplier) null));

        assertSame(state, service.state());
        assertSame(S, service.settings());
        FreightPackageSettlementService twoArg = new FreightPackageSettlementService(state, S);
        assertSame(state, twoArg.state());
        assertSame(S, twoArg.settings());
    }

    // ------------------------------------------------------------------ order lookup / id validation

    @Test
    void unknownOrderReturnsOrderNotFound() {
        PackageSettlementResult real = service.settlePackage("pkg-1", "missing", Map.of("bread", 1), false, ADDRESS);
        assertFalse(real.settled());
        assertEquals(FreightPackageSettlementService.REASON_ORDER_NOT_FOUND, real.reason());
        assertNull(real.orderStatus());
        assertFalse(real.completed());
        assertFalse(real.paymentDue());
        assertNotPaid(real.payment(), FreightPackageSettlementService.REASON_ORDER_NOT_FOUND);
        assertTrue(real.deliveryResult().isEmpty());
        assertEquals("pkg-1", real.packageId());
        assertEquals("missing", real.orderId());

        PackageSettlementResult virtual = service.settlePackage("pkg-2", "missing", Map.of(), true, ADDRESS);
        assertFalse(virtual.settled());
        assertEquals(FreightPackageSettlementService.REASON_ORDER_NOT_FOUND, virtual.reason());
        assertNull(virtual.orderStatus());

        PackageSettlementResult nullOrder = service.settlePackage("pkg-3", null, Map.of("bread", 1), false, ADDRESS);
        assertFalse(nullOrder.settled());
        assertEquals(FreightPackageSettlementService.REASON_ORDER_NOT_FOUND, nullOrder.reason());
        assertEquals("", nullOrder.orderId());

        PackageSettlementResult blankOrder = service.settlePackage("pkg-4", "   ", Map.of("bread", 1), false,
                ADDRESS);
        assertFalse(blankOrder.settled());
        assertEquals(FreightPackageSettlementService.REASON_ORDER_NOT_FOUND, blankOrder.reason());

        assertTrue(state.orders().isEmpty());
    }

    @Test
    void blankPackageIdIsRejectedWithoutMutatingOrder() {
        FreightOrder order = lockedDemand("o-1", 2);

        for (String badId : new String[] {null, "", "   "}) {
            PackageSettlementResult real = service.settlePackage(badId, "o-1", Map.of("bread", 2), false, ADDRESS);
            assertFalse(real.settled());
            assertEquals(FreightPackageSettlementService.REASON_INVALID_PACKAGE, real.reason());
            assertEquals(OrderStatus.LOCKED, real.orderStatus());
            assertFalse(real.completed());
            assertNotPaid(real.payment(), FreightPackageSettlementService.REASON_INVALID_PACKAGE);
            assertTrue(real.deliveryResult().isEmpty());

            PackageSettlementResult virtual = service.settlePackage(badId, "o-1", Map.of(), true, ADDRESS);
            assertFalse(virtual.settled());
            assertEquals(FreightPackageSettlementService.REASON_INVALID_PACKAGE, virtual.reason());
        }
        assertEquals(OrderStatus.LOCKED, order.status());
        assertEquals(0, order.lines().get(0).delivered());
    }

    // ------------------------------------------------------------------ virtual village -> village

    @Test
    void virtualDeliveryCompletesAndPaysWhenDestinationAddressIsActive() {
        FreightOrder order = FreightOrder.villageToVillage("v2v", V1, V2,
                List.of(OrderLine.of("bread", 2), OrderLine.of("iron", 1)), ADDR, Set.of(), 100L, 20L, T0, S);
        assertTrue(state.putOrder(order));
        bindAddress("a", V1, AddressRegistry.Mode.VILLAGE);

        // Contents are meaningless for a virtual waybill; the address lookup is normalized.
        PackageSettlementResult result = service.settlePackage("pkg-1", "v2v", Map.of("bread", 99), true,
                "Market/A");

        assertTrue(result.settled());
        assertEquals("", result.reason());
        assertTrue(result.completed());
        assertTrue(result.paymentDue());
        assertEquals(OrderStatus.COMPLETED, result.orderStatus());
        assertEquals(OrderStatus.COMPLETED, order.status());
        assertTrue(order.allSatisfied());
        assertEquals(OrderSettlement.Outcome.class, result.payment().getClass());
        assertTrue(result.payment().paid());
        assertEquals(100L, result.payment().goodsAmount());
        assertEquals(20L, result.payment().freightAmount());
        assertEquals(120L, result.payment().total());
        assertEquals("virtual_order_completed", result.payment().reason());

        DeliveryResult delivery = result.deliveryResult().orElseThrow();
        assertTrue(delivery.accepted());
        assertEquals("", delivery.reason());
        assertEquals("v2v", delivery.orderId());
        assertEquals("pkg-1", delivery.packageId());
        assertEquals(Map.of("bread", 2, "iron", 1), delivery.consumed());
        assertTrue(delivery.excess().isEmpty());
        assertTrue(delivery.completed());
        assertEquals(OrderStatus.COMPLETED, delivery.status());
        assertEquals(NOW, delivery.settledAtMillis());
    }

    @Test
    void virtualDeliveryWithoutActiveAddressCompletesWithoutPayment() {
        // (a) address never bound
        FreightOrder neverBound = villageToVillage("v2v-never", 2);
        assertTrue(state.putOrder(neverBound));
        PackageSettlementResult r1 = service.settlePackage("pkg-1", "v2v-never", Map.of(), true, ADDRESS);
        assertTrue(r1.settled());
        assertTrue(r1.completed());
        assertEquals(OrderStatus.COMPLETED, neverBound.status());
        assertFalse(r1.paymentDue());
        assertNotPaid(r1.payment(), "village_box_invalid_destroy");
        assertEquals(NOW, r1.deliveryResult().orElseThrow().settledAtMillis());

        // (b) address bound for another suffix then suspended
        FreightOrder suspended = villageToVillage("v2v-suspended", 2);
        assertTrue(state.putOrder(suspended));
        bindAddress("b", V1, AddressRegistry.Mode.VILLAGE);
        assertTrue(state.addresses().suspend("market/b", T0 + 10).accepted());
        PackageSettlementResult r2 = service.settlePackage("pkg-2", "v2v-suspended", Map.of(), true, "market/b");
        assertTrue(r2.settled());
        assertTrue(r2.completed());
        assertFalse(r2.paymentDue());
        assertNotPaid(r2.payment(), "village_box_invalid_destroy");

        // (c) address removed (quarantined, not yet purged)
        FreightOrder quarantined = villageToVillage("v2v-quarantine", 2);
        assertTrue(state.putOrder(quarantined));
        bindAddress("c", V1, AddressRegistry.Mode.VILLAGE);
        assertTrue(state.addresses().remove("market/c", T0 + 20, S).accepted());
        assertEquals(AddressRegistry.State.QUARANTINE, state.addresses().find("market/c").orElseThrow().state());
        PackageSettlementResult r3 = service.settlePackage("pkg-3", "v2v-quarantine", Map.of(), true, "market/c");
        assertTrue(r3.settled());
        assertTrue(r3.completed());
        assertNotPaid(r3.payment(), "village_box_invalid_destroy");
    }

    @Test
    void virtualDeliveryOnNonVirtualDirectionIsRejected() {
        FreightOrder o2v = lockedDemand("o2v", 2);
        PackageSettlementResult result = service.settlePackage("pkg-1", "o2v", Map.of(), true, ADDRESS);

        assertFalse(result.settled());
        assertEquals("not_virtual_direction", result.reason());
        assertEquals(OrderStatus.LOCKED, result.orderStatus());
        assertFalse(result.completed());
        assertFalse(result.paymentDue());
        assertNotPaid(result.payment(), "not_virtual_direction");
        DeliveryResult delivery = result.deliveryResult().orElseThrow();
        assertFalse(delivery.accepted());
        assertEquals("not_virtual_direction", delivery.reason());
        assertEquals(OrderStatus.LOCKED, o2v.status());
        assertEquals(0, o2v.lines().get(0).delivered());

        FreightOrder o2o = organizationToOrganization("o2o", 2);
        PackageSettlementResult result2 = service.settlePackage("pkg-2", "o2o", Map.of(), true, ADDRESS);
        assertFalse(result2.settled());
        assertEquals("not_virtual_direction", result2.reason());
        assertEquals(OrderStatus.LOCKED, o2o.status());
    }

    // ------------------------------------------------------------------ real (cash on delivery) deliveries

    @Test
    void partialThenCompletingRealDeliveryPaysCashOnDelivery() {
        FreightOrder order = lockedDemand("o-1", 4);
        bindAddress("a", V1, AddressRegistry.Mode.VILLAGE);

        PackageSettlementResult first = service.settlePackage("pkg-1", "o-1", Map.of("bread", 2), false, ADDRESS);
        assertTrue(first.settled());
        assertEquals("", first.reason());
        assertFalse(first.completed());
        assertFalse(first.paymentDue());
        assertEquals(OrderStatus.PARTIAL, first.orderStatus());
        assertEquals(OrderStatus.PARTIAL, order.status());
        assertNotPaid(first.payment(), "order_not_completed");
        DeliveryResult d1 = first.deliveryResult().orElseThrow();
        assertTrue(d1.accepted());
        assertEquals(Map.of("bread", 2), d1.consumed());
        assertTrue(d1.excess().isEmpty());
        assertFalse(d1.completed());
        assertEquals(OrderStatus.PARTIAL, d1.status());
        assertEquals(NOW, d1.settledAtMillis());
        assertEquals(2, order.lines().get(0).delivered());

        PackageSettlementResult second = service.settlePackage("pkg-2", "o-1", Map.of("bread", 2), false, ADDRESS);
        assertTrue(second.settled());
        assertTrue(second.completed());
        assertTrue(second.paymentDue());
        assertEquals(OrderStatus.COMPLETED, second.orderStatus());
        assertEquals(OrderStatus.COMPLETED, order.status());
        assertTrue(second.payment().paid());
        assertEquals(100L, second.payment().goodsAmount());
        assertEquals(20L, second.payment().freightAmount());
        assertEquals(120L, second.payment().total());
        assertEquals("cash_on_delivery", second.payment().reason());
        assertEquals(Map.of("bread", 2), second.deliveryResult().orElseThrow().consumed());

        // An old package replayed after completion is rejected and can never settle twice.
        PackageSettlementResult replay = service.settlePackage("pkg-1", "o-1", Map.of("bread", 2), false, ADDRESS);
        assertFalse(replay.settled());
        assertEquals("order_not_active", replay.reason());
        assertEquals(OrderStatus.COMPLETED, replay.orderStatus());
        assertFalse(replay.completed());
        assertNotPaid(replay.payment(), "order_not_active");
        assertEquals(OrderStatus.COMPLETED, order.status());
        assertEquals(4, order.lines().get(0).delivered());
    }

    @Test
    void realDeliveryWithExcessConsumesOnlyTheRemainingRequirement() {
        FreightOrder order = lockedDemand("o-1", 2);
        bindAddress("a", V1, AddressRegistry.Mode.VILLAGE);

        PackageSettlementResult result = service.settlePackage("pkg-1", "o-1", Map.of("bread", 5), false, ADDRESS);

        assertTrue(result.settled());
        assertTrue(result.completed());
        assertTrue(result.payment().paid());
        assertEquals("cash_on_delivery", result.payment().reason());
        DeliveryResult delivery = result.deliveryResult().orElseThrow();
        assertEquals(Map.of("bread", 2), delivery.consumed());
        assertEquals(Map.of("bread", 3), delivery.excess());
        assertEquals(2, order.lines().get(0).delivered());
    }

    @Test
    void realDeliveryWithNoMatchingItemsIsAcceptedButNotCompleted() {
        FreightOrder order = lockedDemand("o-1", 2);
        bindAddress("a", V1, AddressRegistry.Mode.VILLAGE);

        PackageSettlementResult result = service.settlePackage("pkg-1", "o-1", Map.of("stick", 1), false, ADDRESS);

        assertTrue(result.settled());
        assertFalse(result.completed());
        assertEquals(OrderStatus.LOCKED, result.orderStatus());
        assertEquals(OrderStatus.LOCKED, order.status());
        assertFalse(result.paymentDue());
        assertNotPaid(result.payment(), "order_not_completed");
        DeliveryResult delivery = result.deliveryResult().orElseThrow();
        assertTrue(delivery.accepted());
        assertEquals("no_matching_items", delivery.reason());
        assertTrue(delivery.consumed().isEmpty());
        assertEquals(Map.of("stick", 1), delivery.excess());
        assertFalse(delivery.completed());
        assertEquals(0, order.lines().get(0).delivered());
    }

    @Test
    void realDeliveryRejectionsLeaveTheOrderUntouched() {
        FreightOrder locked = lockedDemand("o-locked", 2);

        PackageSettlementResult empty = service.settlePackage("pkg-1", "o-locked", Map.of(), false, ADDRESS);
        assertFalse(empty.settled());
        assertEquals("empty_package", empty.reason());
        assertEquals(OrderStatus.LOCKED, empty.orderStatus());
        assertFalse(empty.completed());
        assertNotPaid(empty.payment(), "empty_package");
        assertEquals("empty_package", empty.deliveryResult().orElseThrow().reason());

        PackageSettlementResult nullContents = service.settlePackage("pkg-2", "o-locked", null, false, ADDRESS);
        assertFalse(nullContents.settled());
        assertEquals("empty_package", nullContents.reason());

        PackageSettlementResult negative = service.settlePackage("pkg-3", "o-locked", Map.of("bread", -1), false,
                ADDRESS);
        assertFalse(negative.settled());
        assertEquals("invalid_contents", negative.reason());

        PackageSettlementResult blankItem = service.settlePackage("pkg-4", "o-locked", Map.of("  ", 1), false,
                ADDRESS);
        assertFalse(blankItem.settled());
        assertEquals("invalid_contents", blankItem.reason());

        assertEquals(OrderStatus.LOCKED, locked.status());
        assertEquals(0, locked.lines().get(0).delivered());

        // An OPEN village demand has no seller yet and cannot receive real deliveries.
        FreightOrder open = FreightOrder.villageDemand("o-open", V1, List.of(OrderLine.of("bread", 2)), ADDR,
                Set.of(), 100L, 20L, T0, S);
        assertTrue(state.putOrder(open));
        PackageSettlementResult notActive = service.settlePackage("pkg-5", "o-open", Map.of("bread", 2), false,
                ADDRESS);
        assertFalse(notActive.settled());
        assertEquals("order_not_active", notActive.reason());
        assertEquals(OrderStatus.OPEN, notActive.orderStatus());
        assertEquals(OrderStatus.OPEN, open.status());
        assertEquals(0, open.lines().get(0).delivered());

        // Cancelled / expired orders reject both real and virtual deliveries.
        FreightOrder cancelled = lockedDemand("o-cancelled", 2);
        assertTrue(cancelled.cancel(T0 + 1));
        PackageSettlementResult realOnCancelled = service.settlePackage("pkg-6", "o-cancelled", Map.of("bread", 2),
                false, ADDRESS);
        assertFalse(realOnCancelled.settled());
        assertEquals("order_not_active", realOnCancelled.reason());
        assertEquals(OrderStatus.CANCELLED, realOnCancelled.orderStatus());

        FreightOrder v2vCancelled = villageToVillage("v2v-cancelled", 2);
        assertTrue(v2vCancelled.cancel(T0 + 1));
        assertTrue(state.putOrder(v2vCancelled));
        PackageSettlementResult virtualOnCancelled = service.settlePackage("pkg-7", "v2v-cancelled", Map.of(), true,
                ADDRESS);
        assertFalse(virtualOnCancelled.settled());
        assertEquals("order_not_active", virtualOnCancelled.reason());
        assertEquals(OrderStatus.CANCELLED, virtualOnCancelled.orderStatus());

        FreightOrder expired = FreightOrder.restore("v2v-expired", V1, V2, List.of(OrderLine.of("bread", 2)), ADDR,
                Set.of(), 100L, 20L, OrderPaymentMode.CASH_ON_DELIVERY, T0, OrderStatus.EXPIRED, null, Map.of(),
                null, S);
        assertTrue(state.putOrder(expired));
        PackageSettlementResult virtualOnExpired = service.settlePackage("pkg-8", "v2v-expired", Map.of(), true,
                ADDRESS);
        assertFalse(virtualOnExpired.settled());
        assertEquals("order_not_active", virtualOnExpired.reason());
        assertEquals(OrderStatus.EXPIRED, virtualOnExpired.orderStatus());
    }

    // ------------------------------------------------------------------ other directions

    @Test
    void organizationToOrganizationPaysEvenWithInactiveAddress() {
        FreightOrder order = organizationToOrganization("o2o", 2);

        PackageSettlementResult result = service.settlePackage("pkg-1", "o2o", Map.of("bread", 2), false,
                "market/not-bound");

        assertTrue(result.settled());
        assertTrue(result.completed());
        assertTrue(result.paymentDue());
        assertTrue(result.payment().paid());
        assertEquals("buyer_org_pays_invalid_box", result.payment().reason());
        assertEquals(120L, result.payment().total());
        assertEquals(OrderStatus.COMPLETED, order.status());
    }

    @Test
    void organizationToOrganizationUsesCashOnDeliveryWithActiveAddress() {
        FreightOrder order = organizationToOrganization("o2o", 2);
        bindAddress("org", ORG_A, AddressRegistry.Mode.ORGANIZATION);

        PackageSettlementResult result = service.settlePackage("pkg-1", "o2o", Map.of("bread", 2), false,
                "market/org");

        assertTrue(result.settled());
        assertTrue(result.completed());
        assertTrue(result.payment().paid());
        assertEquals("cash_on_delivery", result.payment().reason());
        assertEquals(100L, result.payment().goodsAmount());
        assertEquals(20L, result.payment().freightAmount());
        assertEquals(OrderStatus.COMPLETED, order.status());
    }

    @Test
    void organizationToVillageWithInactiveVillageBoxCompletesWithoutPayment() {
        FreightOrder order = lockedDemand("o2v", 2);

        PackageSettlementResult result = service.settlePackage("pkg-1", "o2v", Map.of("bread", 2), false, ADDRESS);

        assertTrue(result.settled());
        assertTrue(result.completed());
        assertFalse(result.paymentDue());
        assertNotPaid(result.payment(), "village_box_invalid_destroy");
        assertEquals(OrderStatus.COMPLETED, order.status());
    }

    @Test
    void prepaidVillageToOrganizationDeliverySurfacesPrepaidMatrixOutcome() {
        FreightOrder order = villageToOrganization("v2o", 2);

        PackageSettlementResult result = service.settlePackage("pkg-1", "v2o", Map.of("bread", 2), false, ADDRESS);

        assertTrue(result.settled());
        assertTrue(result.completed());
        assertEquals(OrderStatus.COMPLETED, order.status());
        assertFalse(result.paymentDue());
        assertNotPaid(result.payment(), "prepaid_order_closed_on_ship");
    }

    // ------------------------------------------------------------------ package overloads / clock

    @Test
    void settlePackageOverloadUsesPackageFieldsAndInjectedClock() {
        FreightOrder v2v = villageToVillage("v2v", 2);
        assertTrue(state.putOrder(v2v));
        bindAddress("a", V1, AddressRegistry.Mode.VILLAGE);
        FreightPackage virtualPkg = FreightPackage.inBox("pkg-v", "v2v", ADDRESS, true, Map.of(), T0);

        PackageSettlementResult virtualResult = service.settlePackage(virtualPkg);

        assertTrue(virtualResult.settled());
        assertTrue(virtualResult.completed());
        assertTrue(virtualResult.payment().paid());
        assertEquals("virtual_order_completed", virtualResult.payment().reason());
        assertEquals(NOW, virtualResult.deliveryResult().orElseThrow().settledAtMillis());
        assertEquals("pkg-v", virtualResult.packageId());

        FreightOrder locked = lockedDemand("o-real", 2);
        FreightPackage realPkg = FreightPackage.inBox("pkg-r", "o-real", ADDRESS, false, Map.of("bread", 2), T0);

        PackageSettlementResult realResult = service.settlePackage(realPkg);

        assertTrue(realResult.settled());
        assertTrue(realResult.completed());
        assertTrue(realResult.payment().paid());
        assertEquals("cash_on_delivery", realResult.payment().reason());
        assertEquals(NOW, realResult.deliveryResult().orElseThrow().settledAtMillis());
        assertEquals(OrderStatus.COMPLETED, locked.status());

        assertThrows(NullPointerException.class, () -> service.settlePackage((FreightPackage) null));
    }

    @Test
    void defaultConstructorUsesWallClockForDeliveryTimestamp() {
        FreightPackageSettlementService wallClockService = new FreightPackageSettlementService(state, S);
        FreightOrder order = villageToVillage("v2v", 2);
        assertTrue(state.putOrder(order));
        bindAddress("a", V1, AddressRegistry.Mode.VILLAGE);

        long before = System.currentTimeMillis();
        PackageSettlementResult result = wallClockService.settlePackage("pkg-1", "v2v", Map.of(), true, ADDRESS);
        long after = System.currentTimeMillis();

        assertTrue(result.settled());
        long settledAt = result.deliveryResult().orElseThrow().settledAtMillis();
        assertTrue(settledAt >= before && settledAt <= after, "settledAtMillis=" + settledAt);
    }
}
