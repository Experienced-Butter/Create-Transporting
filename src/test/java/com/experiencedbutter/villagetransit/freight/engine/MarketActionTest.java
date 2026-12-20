package com.experiencedbutter.villagetransit.freight.engine;

import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.OrderLine;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarketActionTest {

    private static final TradeEntityRef VILLAGE = TradeEntityRef.village("village-1");
    private static final TradeEntityRef ORG = TradeEntityRef.organization("org-a");

    @Test
    void postOrderActionCarriesTheOrderPayload() {
        FreightSettings settings = FreightSettings.DEFAULTS;
        FreightOrder order = FreightOrder.villageDemand("order-7", VILLAGE, List.of(OrderLine.of("bread", 10)),
                Set.of("market/a"), Set.of("market"), 100L, 20L, 1000L, settings);
        PostOrderAction action = new PostOrderAction(VILLAGE, order);
        assertEquals("POST_ORDER", action.type());
        assertEquals(MarketAction.POST_ORDER, action.type());
        assertEquals("order-7", action.orderId());
        assertSame(order, action.order());
        assertEquals(VILLAGE, action.postedBy());
        assertEquals("POST_ORDER(order-7)", action.describe());
        assertThrows(NullPointerException.class, () -> new PostOrderAction(null, order));
        assertThrows(NullPointerException.class, () -> new PostOrderAction(VILLAGE, null));
    }

    @Test
    void acceptOrderActionNormalisesIdsAndCopiesWeightsDefensively() {
        Map<String, Integer> weights = new HashMap<>();
        weights.put("leader", 7000);
        weights.put("member", 3000);
        AcceptOrderAction action = new AcceptOrderAction(" order-1 ", " org-a ", weights);
        weights.put("late", 1);
        weights.clear();

        assertEquals("ACCEPT_ORDER", action.type());
        assertEquals("order-1", action.orderId());
        assertEquals("org-a", action.organizationId());
        assertEquals(Map.of("leader", 7000, "member", 3000), action.organizationWeightsBasisPoints());
        assertEquals("ACCEPT_ORDER(order-1)", action.describe());
        assertThrows(UnsupportedOperationException.class,
                () -> action.organizationWeightsBasisPoints().put("x", 1));

        assertThrows(NullPointerException.class, () -> new AcceptOrderAction(null, "org", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new AcceptOrderAction("  ", "org", Map.of()));
        assertThrows(NullPointerException.class, () -> new AcceptOrderAction("o", null, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new AcceptOrderAction("o", " ", Map.of()));
        assertThrows(NullPointerException.class, () -> new AcceptOrderAction("o", "org", null));
        assertThrows(IllegalArgumentException.class,
                () -> new AcceptOrderAction("o", "org", Map.of("leader", -1)));
        Map<String, Integer> nullKey = new HashMap<>();
        nullKey.put(null, 1);
        assertThrows(NullPointerException.class, () -> new AcceptOrderAction("o", "org", nullKey));
        Map<String, Integer> blankKey = new HashMap<>();
        blankKey.put("  ", 1);
        assertThrows(IllegalArgumentException.class, () -> new AcceptOrderAction("o", "org", blankKey));
        Map<String, Integer> nullValue = new HashMap<>();
        nullValue.put("leader", null);
        assertThrows(IllegalArgumentException.class, () -> new AcceptOrderAction("o", "org", nullValue));
    }

    @Test
    void cancelAndReissueActionsValidateAndExposePayload() {
        CancelOrderAction cancel = new CancelOrderAction(" order-2 ", ORG, "  不需要了 ");
        assertEquals("CANCEL_ORDER", cancel.type());
        assertEquals("order-2", cancel.orderId());
        assertEquals(ORG, cancel.requestedBy());
        assertEquals("不需要了", cancel.reason());
        assertEquals("", CancelOrderAction.of("order-2", ORG).reason());
        assertEquals("CANCEL_ORDER(order-2)", cancel.describe());
        assertThrows(NullPointerException.class, () -> new CancelOrderAction(null, ORG, ""));
        assertThrows(IllegalArgumentException.class, () -> new CancelOrderAction(" ", ORG, ""));
        assertThrows(NullPointerException.class, () -> new CancelOrderAction("o", null, ""));

        ReissueRequestAction reissue = new ReissueRequestAction("order-3", VILLAGE, " pkg-9 ");
        assertEquals("REISSUE_REQUEST", reissue.type());
        assertEquals("order-3", reissue.orderId());
        assertEquals("pkg-9", reissue.packageId());
        assertEquals("pkg-9", reissue.replacedPackageId().orElseThrow());
        ReissueRequestAction noPackage = ReissueRequestAction.of("order-3", VILLAGE);
        assertNull(noPackage.packageId());
        assertTrue(noPackage.replacedPackageId().isEmpty());
        assertNull(new ReissueRequestAction("order-3", VILLAGE, "   ").packageId());
        assertThrows(NullPointerException.class, () -> new ReissueRequestAction(null, VILLAGE, null));
        assertThrows(IllegalArgumentException.class, () -> new ReissueRequestAction("", VILLAGE, null));
        assertThrows(NullPointerException.class, () -> new ReissueRequestAction("o", null, null));
    }

    @Test
    void applyResultFactoriesValidateFailureReason() {
        ApplyResult ok = ApplyResult.applied();
        assertTrue(ok.success());
        assertFalse(ok.failed());
        assertEquals("", ok.reason());
        assertNull(ok.result());

        ApplyResult okWithValue = ApplyResult.applied("locked:org-a");
        assertTrue(okWithValue.success());
        assertEquals("locked:org-a", okWithValue.result());

        ApplyResult failed = ApplyResult.failed(" 余额不足 ");
        assertFalse(failed.success());
        assertTrue(failed.failed());
        assertEquals("余额不足", failed.reason());
        assertNull(failed.result());

        ApplyResult failedWithPayload = ApplyResult.failed("地址失效", "market/old");
        assertEquals("地址失效", failedWithPayload.reason());
        assertEquals("market/old", failedWithPayload.result());

        assertThrows(IllegalArgumentException.class, () -> ApplyResult.failed(null));
        assertThrows(IllegalArgumentException.class, () -> ApplyResult.failed(""));
        assertThrows(IllegalArgumentException.class, () -> ApplyResult.failed("   "));
        assertThrows(IllegalArgumentException.class, () -> ApplyResult.failed("  ", "payload"));
        assertThrows(IllegalArgumentException.class, () -> new ApplyResult(false, null, null));
        assertTrue(new ApplyResult(false, "x", null).failed());
    }

    @Test
    void actionStatusTerminalAndHandledFlags() {
        assertFalse(ActionStatus.PENDING.isTerminal());
        assertFalse(ActionStatus.PROCESSING.isTerminal());
        assertTrue(ActionStatus.APPLIED.isTerminal());
        assertTrue(ActionStatus.FAILED.isTerminal());
        assertTrue(ActionStatus.CANCELLED.isTerminal());
        assertTrue(ActionStatus.APPLIED.isHandled());
        assertTrue(ActionStatus.FAILED.isHandled());
        assertFalse(ActionStatus.CANCELLED.isHandled());
        assertFalse(ActionStatus.PENDING.isHandled());
        assertFalse(ActionStatus.PROCESSING.isHandled());
    }

    @Test
    void customActionTypesAreQueuedAndHandledLikeBuiltInOnes() {
        List<String> seen = new ArrayList<>();
        MarketCycleEngine engine = new MarketCycleEngine(FreightSettings.DEFAULTS, action -> {
            seen.add(action.describe());
            return ApplyResult.applied(action.type());
        });
        MarketAction custom = new MarketAction() {
            @Override
            public String type() {
                return "DELIVER_PACKAGE";
            }

            @Override
            public String orderId() {
                return "order-9";
            }
        };

        SubmissionReceipt receipt = engine.submit(custom);
        assertEquals("DELIVER_PACKAGE", receipt.type());
        assertEquals("order-9", receipt.orderId());
        assertEquals(ActionStatus.PENDING, receipt.status());
        assertEquals(1L, receipt.targetCycle());
        assertEquals(1200L, receipt.ticksUntilProcessing());
        assertTrue(seen.isEmpty());

        TickResult result = engine.tick(1200);
        assertEquals(1, result.applied());
        assertEquals(List.of("DELIVER_PACKAGE(order-9)"), seen);
        assertEquals("DELIVER_PACKAGE", engine.requireAction(receipt.actionId()).result());
    }
}
