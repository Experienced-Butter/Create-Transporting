package com.experiencedbutter.villagetransit.freight.service;

import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.OrderLine;
import com.experiencedbutter.villagetransit.freight.OrderPaymentMode;
import com.experiencedbutter.villagetransit.freight.OrderStatus;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import com.experiencedbutter.villagetransit.freight.engine.AcceptOrderAction;
import com.experiencedbutter.villagetransit.freight.engine.ActionRecord;
import com.experiencedbutter.villagetransit.freight.engine.ActionStatus;
import com.experiencedbutter.villagetransit.freight.engine.ApplyResult;
import com.experiencedbutter.villagetransit.freight.engine.CancelOrderAction;
import com.experiencedbutter.villagetransit.freight.engine.MarketAction;
import com.experiencedbutter.villagetransit.freight.engine.MarketCycleEngine;
import com.experiencedbutter.villagetransit.freight.engine.PostOrderAction;
import com.experiencedbutter.villagetransit.freight.engine.ReissueRequestAction;
import com.experiencedbutter.villagetransit.freight.engine.SubmissionReceipt;
import com.experiencedbutter.villagetransit.freight.engine.TickResult;
import com.experiencedbutter.villagetransit.freight.state.FreightState;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreightActionHandlerTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 20_000L;
    private static final TradeEntityRef V1 = TradeEntityRef.village("v1");
    private static final TradeEntityRef V2 = TradeEntityRef.village("v2");
    private static final TradeEntityRef ORG_A = TradeEntityRef.organization("org-a");
    private static final TradeEntityRef ORG_B = TradeEntityRef.organization("org-b");
    private static final Map<String, Integer> GOOD_WEIGHTS = Map.of("leader", 10_000);
    private static final Set<String> ADDR = Set.of("market/a");

    // ------------------------------------------------------------------ helpers

    private static FreightSettings cycleTicks(long ticks) {
        FreightSettings d = FreightSettings.DEFAULTS;
        return new FreightSettings(d.nameCooldownMillis(), d.packageTimeoutMillis(), d.addressQuarantineMillis(),
                ticks, d.villageOutboundQueueLimit(), d.villageVillageAutoReissueLimit(),
                d.carrierPenaltyFreightMultiplier(), d.structureDriverPenaltyShare(), d.orderMaxLines(),
                d.maxUnitPrice(), d.maxOrderValue(), d.passengerBasicMultiplier(), d.passengerQualityMultiplier(),
                d.passengerTopMultiplier(), d.topCateringMinExpectedMeals(), d.topCateringMinCoverage(),
                d.topCateringMinTopRatio());
    }

    private static FreightOrder demand(String id) {
        return demandOf(id, 2);
    }

    private static FreightOrder demandOf(String id, int required) {
        return FreightOrder.villageDemand(id, V1, List.of(OrderLine.of("bread", required)), ADDR, Set.of(),
                100L, 20L, T0, S);
    }

    private static FreightOrder villageToVillage(String id) {
        return FreightOrder.villageToVillage(id, V1, V2, List.of(OrderLine.of("bread", 2)), ADDR, Set.of(),
                100L, 20L, T0, S);
    }

    private static FreightOrder villageToOrg(String id) {
        return FreightOrder.organizationPurchaseFromVillage(id, ORG_A, V1, List.of(OrderLine.of("bread", 2)),
                ADDR, Set.of(), 100L, 20L, T0, S);
    }

    private static FreightOrder orgToVillage(String id) {
        return orgToVillage(id, 2);
    }

    private static FreightOrder orgToVillage(String id, int required) {
        FreightOrder order = demandOf(id, required);
        assertTrue(order.lockOrganization(ORG_A.id(), GOOD_WEIGHTS));
        return order;
    }

    private static FreightOrder orgToOrg(String id) {
        return orgToOrg(id, 2);
    }

    private static FreightOrder orgToOrg(String id, int required) {
        return FreightOrder.organizationPurchaseFromOrganization(id, ORG_A, ORG_B,
                List.of(OrderLine.of("bread", required)), ADDR, Set.of(), 100L, 20L, T0, GOOD_WEIGHTS, S);
    }

    private static FreightOrder expired(String id) {
        return FreightOrder.restore(id, V1, null, List.of(OrderLine.of("bread", 2)), ADDR, Set.of(), 100L, 20L,
                OrderPaymentMode.CASH_ON_DELIVERY, T0, OrderStatus.EXPIRED, null, Map.of(), null, S);
    }

    private static PostOrderAction post(FreightOrder order) {
        return new PostOrderAction(V1, order);
    }

    private static AcceptOrderAction accept(String orderId, Map<String, Integer> weights) {
        return new AcceptOrderAction(orderId, ORG_A.id(), weights);
    }

    private static CancelOrderAction cancel(String orderId) {
        return new CancelOrderAction(orderId, V1, "test");
    }

    private static ReissueRequestAction reissue(String orderId) {
        return ReissueRequestAction.of(orderId, ORG_A);
    }

    // ------------------------------------------------------------------ construction

    @Test
    void constructorRejectsNullStateAndClockAndAcceptsNullCallback() {
        assertThrows(NullPointerException.class, () -> new FreightActionHandler(null));
        assertThrows(NullPointerException.class, () -> new FreightActionHandler(null, () -> { }));
        assertThrows(NullPointerException.class, () -> new FreightActionHandler(new FreightState(), null, () -> { }));
        assertThrows(NullPointerException.class,
                () -> new FreightActionHandler(new FreightState(), (LongSupplier) null, () -> { }));
        // A null onChanged callback is allowed and means "no notification".
        FreightActionHandler noCallback = new FreightActionHandler(new FreightState(), () -> T0, null);
        assertTrue(noCallback.apply(post(demand("o-1"))).success());
    }

    @Test
    void defaultConstructorsUseSystemClockAndNoOpCallback() {
        FreightState state = new FreightState();
        FreightActionHandler handler = new FreightActionHandler(state);
        assertSame(state, handler.state());
        assertTrue(handler.clock().getAsLong() > 0L);
        ApplyResult result = assertDoesNotThrow(() -> handler.apply(post(demand("o-1"))));
        assertTrue(result.success());
        assertTrue(state.order("o-1").isPresent());

        FreightState state2 = new FreightState();
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler withCallback = new FreightActionHandler(state2, changes::incrementAndGet);
        assertTrue(withCallback.apply(post(demand("o-2"))).success());
        assertEquals(1, changes.get());
    }

    // ------------------------------------------------------------------ POST_ORDER

    @Test
    void postOrderStoresOrderAndNotifiesOnce() {
        FreightState state = new FreightState();
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);
        FreightOrder order = demand("o-1");

        ApplyResult result = handler.apply(post(order));

        assertTrue(result.success());
        assertFalse(result.failed());
        assertEquals("", result.reason());
        assertEquals("o-1", result.result());
        assertSame(order, state.order("o-1").orElseThrow());
        assertEquals(1, state.orders().size());
        assertEquals(1, changes.get());
    }

    @Test
    void duplicatePostFailsWithoutReplacingExistingOrderOrNotifying() {
        FreightState state = new FreightState();
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);
        FreightOrder first = demand("o-1");
        assertTrue(handler.apply(post(first)).success());

        FreightOrder replacement = demandOf("o-1", 5);
        ApplyResult duplicate = handler.apply(post(replacement));

        assertFalse(duplicate.success());
        assertTrue(duplicate.failed());
        assertEquals(FreightActionHandler.REASON_DUPLICATE_ORDER, duplicate.reason());
        assertNull(duplicate.result());
        assertSame(first, state.order("o-1").orElseThrow());
        assertEquals(1, state.orders().size());
        assertEquals(1, changes.get());
    }

    @Test
    void postRejectsIdAlreadyPresentInStateBeforeSubmission() {
        FreightState state = new FreightState();
        FreightOrder existing = demand("o-existing");
        assertTrue(state.putOrder(existing));
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);

        ApplyResult result = handler.apply(post(demand("o-existing")));

        assertFalse(result.success());
        assertEquals(FreightActionHandler.REASON_DUPLICATE_ORDER, result.reason());
        assertSame(existing, state.order("o-existing").orElseThrow());
        assertEquals(0, changes.get());
    }

    // ------------------------------------------------------------------ ACCEPT_ORDER

    @Test
    void acceptLocksOpenDemandAndSnapshotsWeights() {
        FreightState state = new FreightState();
        assertTrue(state.putOrder(demand("o-1")));
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);
        Map<String, Integer> weights = new LinkedHashMap<>();
        weights.put("leader", 6_000);
        weights.put("deputy", 4_000);

        ApplyResult result = handler.apply(new AcceptOrderAction("o-1", "org-a", weights));
        weights.put("leader", 0); // mutating the caller's map afterwards must not affect the order

        assertTrue(result.success());
        assertEquals("o-1", result.result());
        FreightOrder order = state.order("o-1").orElseThrow();
        assertEquals(OrderStatus.LOCKED, order.status());
        assertEquals(Optional.of("org-a"), order.lockedOrganizationId());
        assertEquals(Optional.of(ORG_A), order.seller());
        assertEquals(Map.of("leader", 6_000, "deputy", 4_000), order.weightSnapshotBasisPoints());
        assertEquals(1, changes.get());
    }

    @Test
    void acceptUnknownOrderFailsWithOrderNotFound() {
        FreightState state = new FreightState();
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);

        ApplyResult result = handler.apply(accept("missing", GOOD_WEIGHTS));

        assertFalse(result.success());
        assertEquals(FreightActionHandler.REASON_ORDER_NOT_FOUND, result.reason());
        assertNull(result.result());
        assertEquals(0, changes.get());
        assertTrue(state.orders().isEmpty());
    }

    @Test
    void acceptAlreadyLockedOrderFailsWithAlreadyLocked() {
        FreightState state = new FreightState();
        assertTrue(state.putOrder(orgToVillage("o-locked")));       // locked organization, OPEN -> LOCKED
        assertTrue(state.putOrder(orgToOrg("o2o-locked")));         // factory-built locked org seller
        assertTrue(state.putOrder(villageToOrg("v2o-locked")));     // prepaid factory-built locked order
        FreightOrder completed = orgToOrg("o2o-done");
        assertTrue(completed.applyDelivery("p-done", Map.of("bread", 2), T0 + 1).completed());
        assertEquals(OrderStatus.COMPLETED, completed.status());
        assertTrue(state.putOrder(completed));
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);

        for (String id : List.of("o-locked", "o2o-locked", "v2o-locked", "o2o-done")) {
            ApplyResult result = handler.apply(accept(id, GOOD_WEIGHTS));
            assertFalse(result.success(), id);
            assertEquals(FreightActionHandler.REASON_ALREADY_LOCKED, result.reason(), id);
            assertNull(result.result(), id);
        }
        // Even invalid weights on an already locked order report already_locked.
        assertEquals(FreightActionHandler.REASON_ALREADY_LOCKED,
                handler.apply(accept("o-locked", Map.of("leader", 1))).reason());
        assertEquals(0, changes.get());
        assertEquals(OrderStatus.LOCKED, state.order("o-locked").orElseThrow().status());
        assertEquals(OrderStatus.COMPLETED, state.order("o2o-done").orElseThrow().status());
    }

    @Test
    void acceptNonOpenOrderFailsWithOrderNotOpen() {
        FreightState state = new FreightState();
        FreightOrder cancelled = demand("cancelled");
        assertTrue(cancelled.cancel(T0));
        assertTrue(state.putOrder(cancelled));
        assertTrue(state.putOrder(expired("expired")));
        // A village -> village order is LOCKED without a locked organization: a second accept is "not open".
        assertTrue(state.putOrder(villageToVillage("v2v")));
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);

        for (String id : List.of("cancelled", "expired", "v2v")) {
            ApplyResult result = handler.apply(accept(id, GOOD_WEIGHTS));
            assertFalse(result.success(), id);
            assertEquals(FreightActionHandler.REASON_ORDER_NOT_OPEN, result.reason(), id);
            assertNull(result.result(), id);
        }
        assertEquals(OrderStatus.CANCELLED, state.order("cancelled").orElseThrow().status());
        assertEquals(OrderStatus.EXPIRED, state.order("expired").orElseThrow().status());
        assertEquals(OrderStatus.LOCKED, state.order("v2v").orElseThrow().status());
        assertTrue(state.order("v2v").orElseThrow().lockedOrganizationId().isEmpty());
        assertEquals(0, changes.get());
    }

    @Test
    void acceptWithInvalidWeightsFailsWithoutThrowingOrMutating() {
        FreightState state = new FreightState();
        assertTrue(state.putOrder(demand("o-1")));
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);

        ApplyResult tooSmall = assertDoesNotThrow(() -> handler.apply(accept("o-1", Map.of("leader", 9_000))));
        assertFalse(tooSmall.success());
        assertEquals(FreightActionHandler.REASON_INVALID_WEIGHTS, tooSmall.reason());
        assertNull(tooSmall.result());

        ApplyResult tooLarge = assertDoesNotThrow(() -> handler.apply(accept("o-1", Map.of("leader", 10_001))));
        assertFalse(tooLarge.success());
        assertEquals(FreightActionHandler.REASON_INVALID_WEIGHTS, tooLarge.reason());

        ApplyResult empty = assertDoesNotThrow(() -> handler.apply(accept("o-1", Map.of())));
        assertFalse(empty.success());
        assertEquals(FreightActionHandler.REASON_INVALID_WEIGHTS, empty.reason());

        FreightOrder order = state.order("o-1").orElseThrow();
        assertEquals(OrderStatus.OPEN, order.status());
        assertTrue(order.seller().isEmpty());
        assertTrue(order.lockedOrganizationId().isEmpty());
        assertTrue(order.weightSnapshotBasisPoints().isEmpty());
        assertEquals(0, changes.get());

        // The same order can still be accepted afterwards with valid weights.
        assertTrue(handler.apply(accept("o-1", GOOD_WEIGHTS)).success());
        assertEquals(OrderStatus.LOCKED, order.status());
        assertEquals(1, changes.get());
    }

    // ------------------------------------------------------------------ CANCEL_ORDER

    @Test
    void cancelOpenOrLockedOrderSucceedsUsingInjectedClock() {
        FreightState state = new FreightState();
        assertTrue(state.putOrder(demand("open")));
        assertTrue(state.putOrder(orgToVillage("locked")));
        AtomicInteger changes = new AtomicInteger();
        AtomicInteger clockCalls = new AtomicInteger();
        LongSupplier clock = () -> {
            clockCalls.incrementAndGet();
            return T0;
        };
        FreightActionHandler handler = new FreightActionHandler(state, clock, changes::incrementAndGet);

        ApplyResult openResult = handler.apply(cancel("open"));
        assertTrue(openResult.success());
        assertEquals("open", openResult.result());
        assertEquals(OrderStatus.CANCELLED, state.order("open").orElseThrow().status());

        ApplyResult lockedResult = handler.apply(cancel("locked"));
        assertTrue(lockedResult.success());
        assertEquals("locked", lockedResult.result());
        assertEquals(OrderStatus.CANCELLED, state.order("locked").orElseThrow().status());

        assertEquals(2, changes.get());
        assertEquals(2, clockCalls.get());
    }

    @Test
    void cancelFailureReasonsDoNotMutateOrNotify() {
        FreightState state = new FreightState();
        FreightOrder cancelled = demand("cancelled");
        assertTrue(cancelled.cancel(T0));
        assertTrue(state.putOrder(cancelled));
        FreightOrder completed = orgToOrg("completed");
        assertTrue(completed.applyDelivery("p-1", Map.of("bread", 2), T0 + 1).completed());
        assertTrue(state.putOrder(completed));
        assertTrue(state.putOrder(expired("expired")));
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);

        ApplyResult missing = handler.apply(cancel("missing"));
        assertFalse(missing.success());
        assertEquals(FreightActionHandler.REASON_ORDER_NOT_FOUND, missing.reason());
        assertNull(missing.result());

        for (String id : List.of("cancelled", "completed", "expired")) {
            ApplyResult result = handler.apply(cancel(id));
            assertFalse(result.success(), id);
            assertEquals(FreightActionHandler.REASON_ALREADY_CLOSED, result.reason(), id);
            assertNull(result.result(), id);
        }
        assertEquals(OrderStatus.CANCELLED, state.order("cancelled").orElseThrow().status());
        assertEquals(OrderStatus.COMPLETED, state.order("completed").orElseThrow().status());
        assertEquals(OrderStatus.EXPIRED, state.order("expired").orElseThrow().status());
        assertEquals(0, changes.get());

        // Cancelling a completed order must not rewrite it to CANCELLED, and no further cancel on it succeeds.
        assertEquals(FreightActionHandler.REASON_ALREADY_CLOSED, handler.apply(cancel("completed")).reason());
    }

    // ------------------------------------------------------------------ REISSUE_REQUEST

    @Test
    void reissueRejectsUnknownAndClosedOrders() {
        FreightState state = new FreightState();
        FreightOrder cancelled = demand("cancelled");
        assertTrue(cancelled.cancel(T0));
        assertTrue(state.putOrder(cancelled));
        assertTrue(state.putOrder(expired("expired")));
        FreightOrder completed = orgToOrg("completed");
        assertTrue(completed.applyDelivery("p-1", Map.of("bread", 2), T0 + 1).completed());
        assertTrue(state.putOrder(completed));
        FreightOrder shipped = villageToOrg("shipped");
        assertTrue(shipped.closeOnShipment(T0 + 5));
        assertEquals(OrderStatus.COMPLETED, shipped.status());
        assertTrue(state.putOrder(shipped));
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);

        ApplyResult missing = handler.apply(reissue("missing"));
        assertFalse(missing.success());
        assertEquals(FreightActionHandler.REASON_ORDER_NOT_FOUND, missing.reason());

        for (String id : List.of("cancelled", "expired", "completed", "shipped")) {
            ApplyResult result = handler.apply(reissue(id));
            assertFalse(result.success(), id);
            assertEquals(FreightActionHandler.REASON_ORDER_CLOSED, result.reason(), id);
            assertNull(result.result(), id);
        }
        assertEquals(0, changes.get());
        assertTrue(state.packages().isEmpty());
    }

    @Test
    void reissueRejectsDirectionsWithoutManualReissue() {
        FreightState state = new FreightState();
        assertTrue(state.putOrder(demand("open-demand")));
        assertTrue(state.putOrder(villageToVillage("v2v")));
        FreightOrder partialV2v = villageToVillage("v2v-partial");
        assertTrue(partialV2v.applyDelivery("p-1", Map.of("bread", 1), T0 + 1).accepted());
        assertEquals(OrderStatus.PARTIAL, partialV2v.status());
        assertTrue(state.putOrder(partialV2v));
        assertTrue(state.putOrder(villageToOrg("v2o")));
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);

        for (String id : List.of("open-demand", "v2v", "v2v-partial", "v2o")) {
            ApplyResult result = handler.apply(reissue(id));
            assertFalse(result.success(), id);
            assertEquals(FreightActionHandler.REASON_MANUAL_REISSUE_NOT_ALLOWED, result.reason(), id);
            assertNull(result.result(), id);
        }
        assertEquals(OrderStatus.OPEN, state.order("open-demand").orElseThrow().status());
        assertEquals(OrderStatus.LOCKED, state.order("v2v").orElseThrow().status());
        assertEquals(OrderStatus.PARTIAL, state.order("v2v-partial").orElseThrow().status());
        assertEquals(OrderStatus.LOCKED, state.order("v2o").orElseThrow().status());
        assertEquals(0, changes.get());
        assertTrue(state.packages().isEmpty());
    }

    @Test
    void reissueAllowedForOrganizationDirectionsRecordsOnlyWithoutMaterializing() {
        FreightState state = new FreightState();
        assertTrue(state.putOrder(orgToVillage("o2v")));
        assertTrue(state.putOrder(orgToOrg("o2o")));
        FreightOrder partial = orgToOrg("o2o-partial", 4);
        assertTrue(partial.applyDelivery("p-old", Map.of("bread", 2), T0 + 1).accepted());
        assertEquals(OrderStatus.PARTIAL, partial.status());
        assertTrue(state.putOrder(partial));
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);

        ApplyResult o2v = handler.apply(reissue("o2v"));
        assertTrue(o2v.success());
        ReissueAcceptance acc = assertInstanceOf(ReissueAcceptance.class, o2v.result());
        assertEquals(FreightActionHandler.RESULT_REISSUE_ACCEPTED, acc.outcome());
        assertTrue(acc.accepted());
        assertEquals("o2v", acc.orderId());
        assertEquals("org-a", acc.requestedById());
        assertEquals("ORGANIZATION", acc.requestedByKind());
        assertNull(acc.replacedPackageId());
        assertTrue(acc.replacedPackage().isEmpty());
        assertFalse(acc.materialized());

        ApplyResult o2o = handler.apply(reissue("o2o"));
        assertTrue(o2o.success());
        ReissueAcceptance accO2o = assertInstanceOf(ReissueAcceptance.class, o2o.result());
        assertEquals("o2o", accO2o.orderId());
        assertFalse(accO2o.materialized());

        ApplyResult partialResult = handler.apply(new ReissueRequestAction("o2o-partial", ORG_A, " pkg-old "));
        assertTrue(partialResult.success());
        ReissueAcceptance accPartial = assertInstanceOf(ReissueAcceptance.class, partialResult.result());
        assertEquals("o2o-partial", accPartial.orderId());
        assertEquals("pkg-old", accPartial.replacedPackageId());
        assertEquals(Optional.of("pkg-old"), accPartial.replacedPackage());
        assertFalse(accPartial.materialized());

        // Record-only: nothing was materialized, no state was mutated and onChanged never fired.
        assertTrue(state.packages().isEmpty());
        assertEquals(OrderStatus.LOCKED, state.order("o2v").orElseThrow().status());
        assertEquals(OrderStatus.LOCKED, state.order("o2o").orElseThrow().status());
        assertEquals(OrderStatus.PARTIAL, partial.status());
        assertEquals(2, partial.lines().get(0).delivered());
        assertEquals(0, changes.get());
    }

    // ------------------------------------------------------------------ robustness

    @Test
    void nullUnknownAndForeignActionsFailWithoutThrowing() {
        FreightState state = new FreightState();
        assertTrue(state.putOrder(demand("o-1")));
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);

        ApplyResult nullAction = assertDoesNotThrow(() -> handler.apply(null));
        assertFalse(nullAction.success());
        assertEquals(FreightActionHandler.REASON_NULL_ACTION, nullAction.reason());

        MarketAction unknown = new MarketAction() {
            @Override
            public String type() {
                return "DELETE_EVERYTHING";
            }
        };
        assertEquals(FreightActionHandler.REASON_UNKNOWN_ACTION_TYPE, handler.apply(unknown).reason());

        MarketAction nullType = new MarketAction() {
            @Override
            public String type() {
                return null;
            }
        };
        assertEquals(FreightActionHandler.REASON_UNKNOWN_ACTION_TYPE, handler.apply(nullType).reason());

        for (String forgedType : List.of(MarketAction.POST_ORDER, MarketAction.ACCEPT_ORDER,
                MarketAction.CANCEL_ORDER, MarketAction.REISSUE_REQUEST)) {
            MarketAction foreign = new MarketAction() {
                @Override
                public String type() {
                    return forgedType;
                }

                @Override
                public String orderId() {
                    return "o-1";
                }
            };
            ApplyResult result = assertDoesNotThrow(() -> handler.apply(foreign));
            assertFalse(result.success(), forgedType);
            assertEquals(FreightActionHandler.REASON_INVALID_ACTION_PAYLOAD, result.reason(), forgedType);
        }

        MarketAction throwingType = new MarketAction() {
            @Override
            public String type() {
                throw new IllegalStateException("type exploded");
            }
        };
        ApplyResult error = assertDoesNotThrow(() -> handler.apply(throwingType));
        assertFalse(error.success());
        assertTrue(error.reason().startsWith(FreightActionHandler.REASON_HANDLER_ERROR_PREFIX), error.reason());
        assertTrue(error.reason().contains("IllegalStateException"), error.reason());

        assertEquals(OrderStatus.OPEN, state.order("o-1").orElseThrow().status());
        assertEquals(0, changes.get());
    }

    @Test
    void throwingClockIsContainedAsHandlerError() {
        FreightState state = new FreightState();
        assertTrue(state.putOrder(demand("o-1")));
        AtomicInteger changes = new AtomicInteger();
        LongSupplier brokenClock = () -> {
            throw new IllegalStateException("clock offline");
        };
        FreightActionHandler handler = new FreightActionHandler(state, brokenClock, changes::incrementAndGet);

        ApplyResult result = assertDoesNotThrow(() -> handler.apply(cancel("o-1")));

        assertFalse(result.success());
        assertTrue(result.reason().startsWith(FreightActionHandler.REASON_HANDLER_ERROR_PREFIX), result.reason());
        assertTrue(result.reason().contains("clock offline"), result.reason());
        assertEquals(OrderStatus.OPEN, state.order("o-1").orElseThrow().status());
        assertEquals(0, changes.get());
    }

    @Test
    void throwingChangeCallbackDoesNotFailAnAppliedMutation() {
        FreightState state = new FreightState();
        assertTrue(state.putOrder(demand("o-1")));
        assertTrue(state.putOrder(demand("o-2")));
        Runnable broken = () -> {
            throw new IllegalStateException("listener exploded");
        };
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, broken);

        ApplyResult posted = assertDoesNotThrow(() -> handler.apply(post(demand("o-3"))));
        assertTrue(posted.success());
        assertTrue(state.order("o-3").isPresent());

        ApplyResult accepted = assertDoesNotThrow(() -> handler.apply(accept("o-1", GOOD_WEIGHTS)));
        assertTrue(accepted.success());
        assertEquals(OrderStatus.LOCKED, state.order("o-1").orElseThrow().status());

        ApplyResult cancelled = assertDoesNotThrow(() -> handler.apply(cancel("o-2")));
        assertTrue(cancelled.success());
        assertEquals(OrderStatus.CANCELLED, state.order("o-2").orElseThrow().status());
    }

    // ------------------------------------------------------------------ engine integration

    @Test
    void engineAppliesPostAcceptCancelInNextCycleFifo() {
        FreightState state = new FreightState();
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler);
        engine.tick(1);
        FreightOrder order = demand("o-1");

        SubmissionReceipt post = engine.submit(post(order));
        SubmissionReceipt accept = engine.submit(accept("o-1", GOOD_WEIGHTS));
        SubmissionReceipt cancel = engine.submit(cancel("o-1"));

        for (SubmissionReceipt receipt : List.of(post, accept, cancel)) {
            assertTrue(receipt.pending());
            assertEquals(0L, receipt.submittedCycle());
            assertEquals(1L, receipt.targetCycle());
            assertEquals(10L, receipt.targetCycleStartTick());
            assertEquals(9L, receipt.ticksUntilProcessing());
            assertEquals(ActionStatus.PENDING, engine.status(receipt.actionId()).orElseThrow());
        }
        // Nothing is applied in the submission cycle.
        assertTrue(state.orders().isEmpty());
        assertEquals(0, changes.get());
        TickResult beforeBoundary = engine.tick(9);
        assertFalse(beforeBoundary.didWork());
        assertTrue(state.orders().isEmpty());
        assertEquals(3, engine.pendingCount());
        assertEquals(0, engine.dueCount());
        assertEquals(0, changes.get());

        TickResult boundary = engine.tick(10);

        assertTrue(boundary.advanced());
        assertEquals(1L, boundary.cycle());
        assertEquals(3, boundary.attempted());
        assertEquals(3, boundary.applied());
        assertEquals(0, boundary.failed());
        assertEquals(0, boundary.remainingDue());
        assertEquals(List.of(post.actionId(), accept.actionId(), cancel.actionId()),
                boundary.outcomes().stream().map(ActionRecord::actionId).toList());
        assertEquals(List.of(MarketAction.POST_ORDER, MarketAction.ACCEPT_ORDER, MarketAction.CANCEL_ORDER),
                boundary.outcomes().stream().map(ActionRecord::type).toList());
        for (ActionRecord record : boundary.outcomes()) {
            assertEquals(ActionStatus.APPLIED, record.status());
            assertEquals("已生效", record.message());
            assertEquals(10L, record.processedGameTick().longValue());
            assertEquals("o-1", record.result());
        }
        FreightOrder stored = state.order("o-1").orElseThrow();
        assertSame(order, stored);
        assertEquals(OrderStatus.CANCELLED, stored.status());
        assertEquals(Optional.of("org-a"), stored.lockedOrganizationId());
        assertEquals(GOOD_WEIGHTS, stored.weightSnapshotBasisPoints());
        assertEquals(3, changes.get());
        assertEquals(3, engine.drainCompletedResults().size());
        assertTrue(engine.drainCompletedResults().isEmpty());
    }

    @Test
    void failedActionsDoNotBlockLaterActionsInFollowingCycles() {
        FreightState state = new FreightState();
        AtomicInteger changes = new AtomicInteger();
        FreightActionHandler handler = new FreightActionHandler(state, () -> T0, changes::incrementAndGet);
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler);
        engine.tick(1);

        // Cycle 1 (tick 10): mixed success and failure in one FIFO batch.
        SubmissionReceipt s1 = engine.submit(post(demand("o-1")));
        SubmissionReceipt s2 = engine.submit(accept("o-1", Map.of("leader", 9_000)));
        SubmissionReceipt s3 = engine.submit(accept("missing", GOOD_WEIGHTS));
        SubmissionReceipt s4 = engine.submit(accept("o-1", GOOD_WEIGHTS));

        TickResult r1 = engine.tick(10);
        assertEquals(4, r1.attempted());
        assertEquals(2, r1.applied());
        assertEquals(2, r1.failed());
        assertEquals(ActionStatus.APPLIED, engine.status(s1.actionId()).orElseThrow());
        assertEquals(ActionStatus.FAILED, engine.status(s2.actionId()).orElseThrow());
        assertEquals(FreightActionHandler.REASON_INVALID_WEIGHTS, engine.requireAction(s2.actionId()).message());
        assertEquals(FreightActionHandler.REASON_INVALID_WEIGHTS, engine.requireAction(s2.actionId()).result());
        assertEquals(ActionStatus.FAILED, engine.status(s3.actionId()).orElseThrow());
        assertEquals(FreightActionHandler.REASON_ORDER_NOT_FOUND, engine.requireAction(s3.actionId()).message());
        assertEquals(ActionStatus.APPLIED, engine.status(s4.actionId()).orElseThrow());
        assertEquals(OrderStatus.LOCKED, state.order("o-1").orElseThrow().status());
        assertEquals(2, changes.get());

        // Cycle 2 (tick 20): duplicate POST and already-locked ACCEPT fail, CANCEL still succeeds.
        SubmissionReceipt s5 = engine.submit(post(demand("o-1")));
        SubmissionReceipt s6 = engine.submit(accept("o-1", GOOD_WEIGHTS));
        SubmissionReceipt s7 = engine.submit(cancel("o-1"));

        TickResult r2 = engine.tick(20);
        assertEquals(3, r2.attempted());
        assertEquals(1, r2.applied());
        assertEquals(2, r2.failed());
        assertEquals(FreightActionHandler.REASON_DUPLICATE_ORDER, engine.requireAction(s5.actionId()).message());
        assertEquals(ActionStatus.FAILED, engine.status(s5.actionId()).orElseThrow());
        assertEquals(FreightActionHandler.REASON_ALREADY_LOCKED, engine.requireAction(s6.actionId()).message());
        assertEquals(ActionStatus.FAILED, engine.status(s6.actionId()).orElseThrow());
        assertEquals(ActionStatus.APPLIED, engine.status(s7.actionId()).orElseThrow());
        assertEquals(OrderStatus.CANCELLED, state.order("o-1").orElseThrow().status());
        assertEquals(3, changes.get());

        // Cycle 3 (tick 30): cancelling again fails with already_closed; a new order still posts.
        SubmissionReceipt s8 = engine.submit(cancel("o-1"));
        SubmissionReceipt s9 = engine.submit(post(demand("o-2")));
        SubmissionReceipt s10 = engine.submit(reissue("o-2"));

        TickResult r3 = engine.tick(30);
        assertEquals(3, r3.attempted());
        assertEquals(1, r3.applied());
        assertEquals(2, r3.failed());
        assertEquals(FreightActionHandler.REASON_ALREADY_CLOSED, engine.requireAction(s8.actionId()).message());
        assertEquals(ActionStatus.APPLIED, engine.status(s9.actionId()).orElseThrow());
        assertEquals(FreightActionHandler.REASON_MANUAL_REISSUE_NOT_ALLOWED,
                engine.requireAction(s10.actionId()).message());
        assertEquals(OrderStatus.OPEN, state.order("o-2").orElseThrow().status());
        assertEquals(OrderStatus.CANCELLED, state.order("o-1").orElseThrow().status());
        assertEquals(4, changes.get());
        assertEquals(2, state.orders().size());
    }

    @Test
    void engineRecordsHandlerErrorAndContinuesWithNextActions() {
        FreightState state = new FreightState();
        assertTrue(state.putOrder(demand("o-1")));
        assertTrue(state.putOrder(demand("o-2")));
        AtomicInteger changes = new AtomicInteger();
        LongSupplier brokenClock = () -> {
            throw new IllegalStateException("clock offline");
        };
        FreightActionHandler handler = new FreightActionHandler(state, brokenClock, changes::incrementAndGet);
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler);
        engine.tick(0);

        SubmissionReceipt failing = engine.submit(cancel("o-1"));
        SubmissionReceipt succeeding = engine.submit(accept("o-2", GOOD_WEIGHTS));
        TickResult result = engine.tick(10);

        assertEquals(2, result.attempted());
        assertEquals(1, result.applied());
        assertEquals(1, result.failed());
        ActionRecord failure = engine.requireAction(failing.actionId());
        assertEquals(ActionStatus.FAILED, failure.status());
        assertTrue(failure.message().startsWith(FreightActionHandler.REASON_HANDLER_ERROR_PREFIX), failure.message());
        assertTrue(failure.message().contains("clock offline"), failure.message());
        assertEquals(OrderStatus.OPEN, state.order("o-1").orElseThrow().status());
        assertEquals(ActionStatus.APPLIED, engine.status(succeeding.actionId()).orElseThrow());
        assertEquals(OrderStatus.LOCKED, state.order("o-2").orElseThrow().status());
        assertEquals(1, changes.get());
    }
}
