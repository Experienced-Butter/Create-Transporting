package com.experiencedbutter.villagetransit.freight.engine;

import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.OrderLine;
import com.experiencedbutter.villagetransit.freight.OrderStatus;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarketCycleEngineTest {

    private static final TradeEntityRef VILLAGE = TradeEntityRef.village("village-1");
    private static final TradeEntityRef ORG_A = TradeEntityRef.organization("org-a");
    private static final TradeEntityRef ORG_B = TradeEntityRef.organization("org-b");
    private static final long T0 = 1000L;

    /** Copy of {@link FreightSettings#DEFAULTS} with a short cycle so tests stay readable. */
    private static FreightSettings cycleTicks(long ticks) {
        FreightSettings d = FreightSettings.DEFAULTS;
        return new FreightSettings(d.nameCooldownMillis(), d.packageTimeoutMillis(), d.addressQuarantineMillis(),
                ticks, d.villageOutboundQueueLimit(), d.villageVillageAutoReissueLimit(),
                d.carrierPenaltyFreightMultiplier(), d.structureDriverPenaltyShare(), d.orderMaxLines(),
                d.maxUnitPrice(), d.maxOrderValue(), d.passengerBasicMultiplier(), d.passengerQualityMultiplier(),
                d.passengerTopMultiplier(), d.topCateringMinExpectedMeals(), d.topCateringMinCoverage(),
                d.topCateringMinTopRatio());
    }

    private static CancelOrderAction action(String orderId) {
        return new CancelOrderAction(orderId, VILLAGE, "test");
    }

    private static AcceptOrderAction accept(String orderId, String organizationId) {
        return new AcceptOrderAction(orderId, organizationId, Map.of("leader", 10_000));
    }

    /** Records every handler call in order and reports success with the order id as result. */
    private static final class RecordingHandler implements ActionHandler {
        final List<MarketAction> calls = new ArrayList<>();
        final List<String> orderIds = new ArrayList<>();

        @Override
        public ApplyResult apply(MarketAction action) {
            calls.add(action);
            orderIds.add(action.orderId());
            return ApplyResult.applied(action.orderId());
        }
    }

    // ------------------------------------------------------------------ cycle timing

    @Test
    void submittedActionWaitsForNextCycleAndReturnsPendingFeedback() {
        RecordingHandler handler = new RecordingHandler();
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 8);
        engine.tick(3);

        SubmissionReceipt receipt = engine.submit(action("o-1"));
        assertEquals("act-1", receipt.actionId());
        assertEquals(1L, receipt.sequence());
        assertEquals("CANCEL_ORDER", receipt.type());
        assertEquals("o-1", receipt.orderId());
        assertEquals(ActionStatus.PENDING, receipt.status());
        assertTrue(receipt.pending());
        assertEquals("等待处理", receipt.message());
        assertEquals(3L, receipt.submittedGameTick());
        assertEquals(0L, receipt.submittedCycle());
        assertEquals(1L, receipt.targetCycle());
        assertEquals(10L, receipt.targetCycleStartTick());
        assertEquals(7L, receipt.ticksUntilProcessing());
        assertEquals(ActionStatus.PENDING, receipt.action().status());
        assertEquals("等待处理", receipt.action().message());
        assertNull(receipt.action().processedGameTick());
        assertEquals(Optional.of(ActionStatus.PENDING), engine.status("act-1"));
        assertTrue(handler.calls.isEmpty());

        // Every remaining tick of the submission cycle (4..9) leaves the action untouched.
        for (long tick = 4L; tick < 10L; tick++) {
            TickResult result = engine.tick(tick);
            assertTrue(result.advanced());
            assertEquals(0L, result.cycle());
            assertEquals(0, result.attempted());
            assertEquals(0, result.applied());
            assertFalse(result.didWork());
            assertTrue(result.outcomes().isEmpty());
            assertTrue(handler.calls.isEmpty());
            assertEquals(Optional.of(ActionStatus.PENDING), engine.status("act-1"));
            assertEquals(10L - tick, engine.ticksUntilNextCycle());
            assertEquals(10L - tick, engine.ticksUntilProcessing("act-1").orElseThrow());
            assertEquals(1L, engine.nextCycle());
        }

        // First tick of cycle 1 runs it.
        TickResult boundary = engine.tick(10);
        assertTrue(boundary.advanced());
        assertTrue(boundary.didWork());
        assertEquals(1L, boundary.cycle());
        assertEquals(1, boundary.attempted());
        assertEquals(1, boundary.applied());
        assertEquals(0, boundary.failed());
        assertEquals(0, boundary.remainingDue());
        assertEquals(1, boundary.outcomes().size());
        assertEquals("act-1", boundary.outcomes().get(0).actionId());
        assertEquals(1, handler.calls.size());
        assertEquals("o-1", handler.calls.get(0).orderId());

        ActionRecord record = engine.requireAction("act-1");
        assertEquals(ActionStatus.APPLIED, record.status());
        assertEquals("已生效", record.message());
        assertEquals(10L, record.processedGameTick().longValue());
        assertEquals("o-1", record.result());
        assertEquals(Optional.of(ActionStatus.APPLIED), engine.status("act-1"));
        assertTrue(engine.ticksUntilProcessing("act-1").isEmpty());
        assertTrue(engine.pendingActions().isEmpty());
    }

    @Test
    void default1200TickCycleHoldsUntilBoundaryAndAttributesBoundarySubmissions() {
        FreightSettings defaults = FreightSettings.DEFAULTS;
        assertEquals(1200L, defaults.orderCycleTicks());
        RecordingHandler handler = new RecordingHandler();
        MarketCycleEngine engine = new MarketCycleEngine(defaults, handler);

        assertEquals(1200L, engine.cycleTicks());
        assertEquals(MarketCycleEngine.DEFAULT_MAX_ACTIONS_PER_TICK, engine.maxActionsPerTick());
        assertEquals(0L, engine.currentGameTick());
        assertEquals(0L, engine.currentCycle());
        assertEquals(1L, engine.nextCycle());
        assertEquals(1200L, engine.ticksUntilNextCycle());
        assertEquals(0.0d, engine.cycleProgress(), 1e-12);

        // Submitted at tick 0 -> cycle 1.
        SubmissionReceipt early = engine.submit(action("o-early"));
        assertEquals(0L, early.submittedCycle());
        assertEquals(1L, early.targetCycle());
        assertEquals(1200L, early.targetCycleStartTick());
        assertEquals(1200L, early.ticksUntilProcessing());

        TickResult beforeBoundary = engine.tick(1199);
        assertEquals(0, beforeBoundary.attempted());
        assertTrue(handler.calls.isEmpty());
        assertEquals(1L, engine.ticksUntilNextCycle());
        assertEquals(1199.0d / 1200.0d, engine.cycleProgress(), 1e-12);
        assertEquals(Optional.of(ActionStatus.PENDING), engine.status(early.actionId()));

        // Submitted on the last tick of cycle 0 -> still cycle 1, countdown 1.
        SubmissionReceipt late = engine.submit(action("o-late"));
        assertEquals(0L, late.submittedCycle());
        assertEquals(1L, late.targetCycle());
        assertEquals(1199L, late.submittedGameTick());
        assertEquals(1L, late.ticksUntilProcessing());

        TickResult atBoundary = engine.tick(1200);
        assertEquals(2, atBoundary.attempted());
        assertEquals(2, atBoundary.applied());
        assertEquals(List.of("o-early", "o-late"), handler.orderIds);
        assertEquals(Optional.of(ActionStatus.APPLIED), engine.status(early.actionId()));
        assertEquals(Optional.of(ActionStatus.APPLIED), engine.status(late.actionId()));
        assertEquals(1200L, engine.requireAction(early.actionId()).processedGameTick().longValue());
        assertEquals(1L, engine.currentCycle());
        assertEquals(2L, engine.nextCycle());
        assertEquals(1200L, engine.ticksUntilNextCycle());

        // Submitted at tick 1200, after cycle 1 already started -> cycle 2 (tick 2400).
        SubmissionReceipt duringCycle1 = engine.submit(action("o-cycle1"));
        assertEquals(1L, duringCycle1.submittedCycle());
        assertEquals(2L, duringCycle1.targetCycle());
        assertEquals(2400L, duringCycle1.targetCycleStartTick());
        assertEquals(1200L, duringCycle1.ticksUntilProcessing());

        TickResult stillCycle1 = engine.tick(2399);
        assertEquals(0, stillCycle1.attempted());
        assertEquals(2, handler.calls.size());
        assertEquals(Optional.of(ActionStatus.PENDING), engine.status(duringCycle1.actionId()));

        TickResult cycle2 = engine.tick(2400);
        assertEquals(1, cycle2.applied());
        assertEquals(List.of("o-early", "o-late", "o-cycle1"), handler.orderIds);
        assertEquals(2L, cycle2.cycle());
    }

    @Test
    void midCycleSubmissionDuringRunningCycleTargetsTheFollowingCycle() {
        RecordingHandler handler = new RecordingHandler();
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 4);
        engine.tick(10); // cycle 1 starts, queue is empty
        engine.tick(13);

        SubmissionReceipt mid = engine.submit(action("o-mid"));
        assertEquals(1L, mid.submittedCycle());
        assertEquals(2L, mid.targetCycle());
        assertEquals(20L, mid.targetCycleStartTick());
        assertEquals(7L, mid.ticksUntilProcessing());

        // The rest of cycle 1 — the cycle currently in progress — never runs it.
        for (long tick = 14L; tick <= 19L; tick++) {
            assertEquals(0, engine.tick(tick).attempted());
        }
        assertTrue(handler.calls.isEmpty());
        assertEquals(2L, engine.nextCycle());
        assertEquals(1L, engine.ticksUntilNextCycle());

        TickResult atStartOfCycle2 = engine.tick(20);
        assertEquals(1, atStartOfCycle2.applied());
        assertEquals(2L, atStartOfCycle2.cycle());
        assertEquals(List.of("o-mid"), handler.orderIds);
        assertEquals(20L, engine.requireAction(mid.actionId()).processedGameTick().longValue());
    }

    @Test
    void cycleQueueIsLockedAtCycleStartAndBacklogDrainsBeforeNewerActions() {
        RecordingHandler handler = new RecordingHandler();
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 2);
        // Three actions target cycle 1.
        engine.submit(action("old-1"));
        engine.submit(action("old-2"));
        engine.submit(action("old-3"));

        TickResult start = engine.tick(10);
        assertEquals(2, start.applied());
        assertEquals(1, start.remainingDue());
        assertEquals(List.of("old-1", "old-2"), handler.orderIds);

        // Submitted while cycle 1 is running (with old-3 still backlogged): targets cycle 2.
        SubmissionReceipt newA = engine.submit(action("new-1"));
        SubmissionReceipt newB = engine.submit(action("new-2"));
        assertEquals(2L, newA.targetCycle());
        assertEquals(2L, newB.targetCycle());
        assertEquals(0L, engine.ticksUntilProcessing("act-3").orElseThrow());
        assertTrue(engine.isDue("act-3"));

        // Tick 11 finishes the old backlog first; the new actions are not due yet.
        TickResult drain = engine.tick(11);
        assertEquals(1, drain.attempted());
        assertEquals(1, drain.applied());
        assertEquals(0, drain.remainingDue());
        assertEquals(List.of("old-1", "old-2", "old-3"), handler.orderIds);
        assertEquals(Optional.of(ActionStatus.PENDING), engine.status(newA.actionId()));
        assertEquals(Optional.of(ActionStatus.PENDING), engine.status(newB.actionId()));

        for (long tick = 12L; tick <= 19L; tick++) {
            assertEquals(0, engine.tick(tick).attempted());
        }
        assertEquals(3, handler.calls.size()); // still only the 3 old actions were applied

        TickResult cycle2Start = engine.tick(20);
        assertEquals(2, cycle2Start.applied());
        assertEquals(List.of("old-1", "old-2", "old-3", "new-1", "new-2"), handler.orderIds);
    }

    // ------------------------------------------------------------------ sharding / idempotency

    @Test
    void shardsTwentyActionsAtThreePerTickInFifoOrder() {
        RecordingHandler handler = new RecordingHandler();
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 3);
        List<String> expected = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            String orderId = "o-" + i;
            expected.add(orderId);
            engine.submit(action(orderId));
        }

        int[] perTick = {3, 3, 3, 3, 3, 3, 2, 0};
        int appliedSoFar = 0;
        for (int i = 0; i < perTick.length; i++) {
            long tick = 10L + i;
            int callsBefore = handler.calls.size();
            TickResult result = engine.tick(tick);
            assertEquals(tick, result.gameTick());
            assertEquals(1L, result.cycle());
            assertEquals(3, result.budget());
            assertEquals(perTick[i], result.attempted());
            assertEquals(perTick[i], result.applied());
            assertEquals(0, result.failed());
            assertTrue(result.applied() <= 3, "tick budget must never be exceeded");
            assertEquals(perTick[i], handler.calls.size() - callsBefore);
            assertEquals(20 - appliedSoFar - perTick[i], result.remainingDue());
            appliedSoFar += perTick[i];
        }
        assertEquals(20, appliedSoFar);
        assertEquals(expected, handler.orderIds);
        assertEquals(20, engine.drainCompletedResults().size());
        assertTrue(engine.pendingActions().isEmpty());
        assertEquals(0, engine.dueCount());

        List<ActionRecord> all = engine.allActions();
        assertEquals(20, all.size());
        for (int i = 0; i < 20; i++) {
            ActionRecord record = all.get(i);
            assertEquals(i + 1L, record.sequence());
            assertEquals("o-" + (i + 1), record.orderId());
            assertEquals(ActionStatus.APPLIED, record.status());
            assertEquals("已生效", record.message());
            assertEquals(10L + (i / 3), record.processedGameTick().longValue());
            assertEquals("o-" + (i + 1), record.result());
        }
    }

    @Test
    void repeatedTickAtSameGameTickNeverReappliesOrRefundsBudget() {
        RecordingHandler handler = new RecordingHandler();
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 3);
        for (int i = 1; i <= 10; i++) {
            engine.submit(action("o-" + i));
        }

        TickResult first = engine.tick(10);
        assertTrue(first.advanced());
        assertEquals(3, first.applied());
        assertEquals(7, first.remainingDue());

        for (int repeat = 0; repeat < 5; repeat++) {
            TickResult again = engine.tick(10);
            assertFalse(again.advanced());
            assertEquals(0, again.attempted());
            assertEquals(0, again.applied());
            assertEquals(7, again.remainingDue());
            assertTrue(again.outcomes().isEmpty());
        }
        assertEquals(3, handler.calls.size());

        TickResult next = engine.tick(11);
        assertEquals(3, next.applied());
        assertEquals(4, next.remainingDue());
        assertEquals(6, handler.calls.size());
        assertEquals(0, engine.tick(11).attempted());

        engine.tick(12);
        engine.tick(13);
        assertEquals(10, handler.calls.size());
        assertEquals(10, new HashSet<>(handler.orderIds).size(), "each action applied exactly once");
        assertTrue(engine.tick(14).outcomes().isEmpty());
        assertEquals(10, handler.calls.size());
    }

    @Test
    void clockJumpAppliesOnlyOneTickBudgetThenContinuesBacklogOnFollowingTicks() {
        RecordingHandler handler = new RecordingHandler();
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 3);
        for (int i = 1; i <= 10; i++) {
            engine.submit(action("o-" + i));
        }

        // Jump from tick 0 straight to tick 5000 (cycle 500): one call is one tick of budget.
        TickResult jump = engine.tick(5000);
        assertEquals(500L, jump.cycle());
        assertEquals(3, jump.applied());
        assertEquals(7, jump.remainingDue());
        assertEquals(7, engine.pendingCount());
        assertEquals(7, engine.dueCount());

        TickResult next = engine.tick(5001);
        assertEquals(3, next.applied());
        assertEquals(4, next.remainingDue());
        TickResult third = engine.tick(5002);
        assertEquals(3, third.applied());
        assertEquals(1, third.remainingDue());
        TickResult fourth = engine.tick(5003);
        assertEquals(1, fourth.applied());
        assertEquals(0, fourth.remainingDue());
        assertEquals(10, handler.calls.size());
    }

    @Test
    void defaultShardBudgetIsEightAndBudgetOfOneSpreadsOneActionPerTick() {
        RecordingHandler defaultHandler = new RecordingHandler();
        MarketCycleEngine defaultEngine = new MarketCycleEngine(FreightSettings.DEFAULTS, defaultHandler);
        assertEquals(8, defaultEngine.maxActionsPerTick());
        for (int i = 1; i <= 10; i++) {
            defaultEngine.submit(action("o-" + i));
        }
        TickResult first = defaultEngine.tick(1200);
        assertEquals(8, first.applied());
        assertEquals(2, first.remainingDue());
        TickResult second = defaultEngine.tick(1201);
        assertEquals(2, second.applied());
        assertEquals(0, second.remainingDue());
        assertEquals(10, defaultHandler.calls.size());

        RecordingHandler singleHandler = new RecordingHandler();
        MarketCycleEngine singleEngine = new MarketCycleEngine(cycleTicks(10), singleHandler, 1);
        singleEngine.submit(action("s-1"));
        singleEngine.submit(action("s-2"));
        singleEngine.submit(action("s-3"));
        assertEquals(1, singleEngine.tick(10).applied());
        assertEquals(1, singleEngine.tick(11).applied());
        assertEquals(1, singleEngine.tick(12).applied());
        assertEquals(0, singleEngine.tick(13).attempted());
        assertEquals(List.of("s-1", "s-2", "s-3"), singleHandler.orderIds);
    }

    // ------------------------------------------------------------------ cancellation

    @Test
    void cancelPendingActionIsNeverAppliedAndEmitsCancelledReceipt() {
        RecordingHandler handler = new RecordingHandler();
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 8);
        SubmissionReceipt a1 = engine.submit(action("o-1"));
        SubmissionReceipt a2 = engine.submit(action("o-2"));
        SubmissionReceipt a3 = engine.submit(action("o-3"));
        assertEquals(3, engine.pendingActions().size());

        CancelOutcome outcome = engine.cancelPending(a2.actionId());
        assertTrue(outcome.cancelled());
        assertTrue(outcome.found());
        assertEquals(a2.actionId(), outcome.actionId());
        assertEquals("", outcome.reason());
        assertEquals(ActionStatus.CANCELLED, outcome.status());
        assertEquals("已取消", outcome.message());
        assertEquals(ActionStatus.CANCELLED, outcome.action().status());
        assertEquals("已取消", outcome.action().message());
        assertNull(outcome.action().processedGameTick());
        assertTrue(outcome.action().processedTick().isEmpty());

        assertEquals(Optional.of(ActionStatus.CANCELLED), engine.status(a2.actionId()));
        assertEquals(List.of(a1.actionId(), a3.actionId()),
                engine.pendingActions().stream().map(ActionRecord::actionId).toList());
        assertEquals(2, engine.pendingCount());

        // Cancellation is already a terminal receipt.
        List<ActionRecord> cancelReceipts = engine.drainCompletedResults();
        assertEquals(1, cancelReceipts.size());
        assertEquals(a2.actionId(), cancelReceipts.get(0).actionId());
        assertEquals(ActionStatus.CANCELLED, cancelReceipts.get(0).status());

        TickResult result = engine.tick(10);
        assertEquals(2, result.attempted());
        assertEquals(2, result.applied());
        assertEquals(List.of("o-1", "o-3"), handler.orderIds);
        assertTrue(handler.calls.stream().noneMatch(call -> "o-2".equals(call.orderId())));
        assertEquals(ActionStatus.CANCELLED, engine.requireAction(a2.actionId()).status());
        assertNull(engine.requireAction(a2.actionId()).processedGameTick());
        assertEquals(3, engine.allActions().size());
        assertEquals(List.of("act-1", "act-2", "act-3"),
                engine.allActions().stream().map(ActionRecord::actionId).toList());
    }

    @Test
    void cancelPendingRejectsUnknownTerminalAndProcessingActions() {
        MarketCycleEngine[] holder = new MarketCycleEngine[1];
        List<CancelOutcome> duringProcessing = new ArrayList<>();
        ActionHandler handler = action -> {
            if ("reentrant".equals(action.orderId())) {
                duringProcessing.add(holder[0].cancelPending("act-4"));
            }
            if ("fail-1".equals(action.orderId())) {
                return ApplyResult.failed("订单已取消");
            }
            return ApplyResult.applied("ok");
        };
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 8);
        holder[0] = engine;

        SubmissionReceipt applied = engine.submit(action("ok-1"));
        SubmissionReceipt failed = engine.submit(action("fail-1"));
        engine.tick(10);
        assertEquals(ActionStatus.APPLIED, engine.status(applied.actionId()).orElseThrow());
        assertEquals(ActionStatus.FAILED, engine.status(failed.actionId()).orElseThrow());

        // Unknown id.
        CancelOutcome notFound = engine.cancelPending("act-999");
        assertFalse(notFound.cancelled());
        assertEquals("not_found", notFound.reason());
        assertFalse(notFound.found());
        assertNull(notFound.status());
        assertNull(notFound.action());
        assertEquals("未找到该操作", notFound.message());

        // Already APPLIED.
        CancelOutcome onApplied = engine.cancelPending(applied.actionId());
        assertFalse(onApplied.cancelled());
        assertEquals("already_applied", onApplied.reason());
        assertEquals(ActionStatus.APPLIED, onApplied.status());
        assertTrue(onApplied.found());
        assertEquals(applied.actionId(), onApplied.action().actionId());
        assertEquals("操作已生效，无法取消", onApplied.message());
        assertEquals(ActionStatus.APPLIED, engine.status(applied.actionId()).orElseThrow());

        // Already FAILED.
        CancelOutcome onFailed = engine.cancelPending(failed.actionId());
        assertFalse(onFailed.cancelled());
        assertEquals("already_failed", onFailed.reason());
        assertEquals(ActionStatus.FAILED, onFailed.status());
        assertEquals("操作已失败，无法取消", onFailed.message());
        assertEquals(ActionStatus.FAILED, engine.status(failed.actionId()).orElseThrow());

        // PENDING -> CANCELLED, and a second cancel is rejected.
        SubmissionReceipt twice = engine.submit(action("cancel-me"));
        assertEquals("act-3", twice.actionId());
        CancelOutcome first = engine.cancelPending(twice.actionId());
        assertTrue(first.cancelled());
        assertEquals(ActionStatus.CANCELLED, first.status());
        assertEquals("已取消", first.message());
        CancelOutcome second = engine.cancelPending(twice.actionId());
        assertFalse(second.cancelled());
        assertEquals("already_cancelled", second.reason());
        assertEquals(ActionStatus.CANCELLED, second.status());
        assertEquals("操作已取消，无需重复取消", second.message());

        // Cancelling the action the handler is currently applying is rejected.
        SubmissionReceipt reentrant = engine.submit(action("reentrant"));
        assertEquals("act-4", reentrant.actionId());
        TickResult result = engine.tick(20);
        assertEquals(1, result.applied());
        assertEquals(1, duringProcessing.size());
        CancelOutcome during = duringProcessing.get(0);
        assertFalse(during.cancelled());
        assertEquals("already_processing", during.reason());
        assertEquals(ActionStatus.PROCESSING, during.status());
        assertEquals("操作正在处理中，无法取消", during.message());
        assertEquals(ActionStatus.APPLIED, engine.status(reentrant.actionId()).orElseThrow());
    }

    // ------------------------------------------------------------------ handler outcomes / conflicts

    @Test
    void handlerFailureKeepsReasonAndQueueContinues() {
        ActionHandler handler = action -> switch (action.orderId()) {
            case "o-2" -> ApplyResult.failed("余额不足", 42L);
            case "o-3" -> ApplyResult.failed("地址失效");
            default -> ApplyResult.applied("done-" + action.orderId());
        };
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 8);
        engine.submit(action("o-1"));
        SubmissionReceipt second = engine.submit(action("o-2"));
        SubmissionReceipt third = engine.submit(action("o-3"));
        engine.submit(action("o-4"));

        TickResult result = engine.tick(10);
        assertEquals(4, result.attempted());
        assertEquals(2, result.applied());
        assertEquals(2, result.failed());
        assertEquals(0, result.remainingDue());

        ActionRecord rec2 = engine.requireAction(second.actionId());
        assertEquals(ActionStatus.FAILED, rec2.status());
        assertEquals("余额不足", rec2.message());
        assertEquals(Optional.of("余额不足"), rec2.failureReason());
        assertEquals(42L, ((Number) rec2.result()).longValue());
        assertEquals(10L, rec2.processedGameTick().longValue());

        ActionRecord rec3 = engine.requireAction(third.actionId());
        assertEquals(ActionStatus.FAILED, rec3.status());
        assertEquals("地址失效", rec3.message());
        assertEquals("地址失效", rec3.result());

        assertEquals(ActionStatus.APPLIED, engine.status("act-1").orElseThrow());
        assertEquals("done-o-1", engine.requireAction("act-1").result());
        assertEquals(ActionStatus.APPLIED, engine.status("act-4").orElseThrow());
        assertEquals("done-o-4", engine.requireAction("act-4").result());

        List<ActionRecord> receipts = engine.drainCompletedResults();
        assertEquals(List.of("act-1", "act-2", "act-3", "act-4"),
                receipts.stream().map(ActionRecord::actionId).toList());
        assertEquals(ActionStatus.APPLIED, receipts.get(0).status());
        assertEquals(ActionStatus.FAILED, receipts.get(1).status());
        assertEquals(ActionStatus.FAILED, receipts.get(2).status());
        assertEquals(ActionStatus.APPLIED, receipts.get(3).status());

        // Failed actions are terminal: the next tick never retries them.
        TickResult later = engine.tick(11);
        assertEquals(0, later.attempted());
        assertTrue(engine.drainCompletedResults().isEmpty());
    }

    @Test
    void handlerExceptionNullAndBlankFailureBecomeFailedNotApplied() {
        ActionHandler handler = action -> {
            switch (action.orderId()) {
                case "o-throw":
                    throw new IllegalStateException("boom");
                case "o-null":
                    return null;
                case "o-blank":
                    return ApplyResult.failed("   ");
                default:
                    return ApplyResult.applied();
            }
        };
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 8);
        SubmissionReceipt throwing = engine.submit(action("o-throw"));
        SubmissionReceipt nullResult = engine.submit(action("o-null"));
        SubmissionReceipt blankReason = engine.submit(action("o-blank"));
        SubmissionReceipt ok = engine.submit(action("o-ok"));
        engine.submit(action("o-null")); // second null, behind a success

        TickResult result = engine.tick(10);
        assertEquals(5, result.attempted());
        assertEquals(1, result.applied());
        assertEquals(4, result.failed());

        ActionRecord recThrow = engine.requireAction(throwing.actionId());
        assertEquals(ActionStatus.FAILED, recThrow.status());
        assertEquals("handler_exception: IllegalStateException: boom", recThrow.message());
        assertEquals("handler_exception: IllegalStateException: boom", recThrow.result());
        assertEquals(10L, recThrow.processedGameTick().longValue());

        ActionRecord recNull = engine.requireAction(nullResult.actionId());
        assertEquals(ActionStatus.FAILED, recNull.status());
        assertEquals(MarketCycleEngine.REASON_HANDLER_RETURNED_NULL, recNull.message());
        assertEquals(MarketCycleEngine.REASON_HANDLER_RETURNED_NULL, recNull.result());

        ActionRecord recBlank = engine.requireAction(blankReason.actionId());
        assertEquals(ActionStatus.FAILED, recBlank.status());
        assertEquals("handler_exception: IllegalArgumentException: a failed ApplyResult requires a non-blank reason",
                recBlank.message());

        assertEquals(ActionStatus.APPLIED, engine.status(ok.actionId()).orElseThrow());
        assertEquals(ActionStatus.FAILED, engine.status("act-5").orElseThrow());
        assertTrue(engine.drainCompletedResults().stream().noneMatch(r -> r.status() == ActionStatus.PENDING));

        TickResult later = engine.tick(11);
        assertEquals(0, later.attempted());
    }

    @Test
    void conflictingAcceptsOnSameOrderAreResolvedByHandlerInFifoOrder() {
        FreightSettings settings = FreightSettings.DEFAULTS;
        Map<String, FreightOrder> orders = new LinkedHashMap<>();
        List<String> log = new ArrayList<>();
        ActionHandler handler = action -> {
            switch (action.type()) {
                case MarketAction.POST_ORDER: {
                    PostOrderAction post = (PostOrderAction) action;
                    if (orders.putIfAbsent(post.orderId(), post.order()) != null) {
                        return ApplyResult.failed("订单号已存在");
                    }
                    log.add("POST " + post.orderId());
                    return ApplyResult.applied(post.orderId());
                }
                case MarketAction.ACCEPT_ORDER: {
                    AcceptOrderAction accept = (AcceptOrderAction) action;
                    FreightOrder order = orders.get(accept.orderId());
                    if (order == null) {
                        return ApplyResult.failed("订单不存在");
                    }
                    if (!order.lockOrganization(accept.organizationId(),
                            accept.organizationWeightsBasisPoints())) {
                        return ApplyResult.failed("订单已被接单或已取消");
                    }
                    log.add("ACCEPT " + accept.orderId() + " by " + accept.organizationId());
                    return ApplyResult.applied(order.lockedOrganizationId().orElseThrow());
                }
                case MarketAction.CANCEL_ORDER: {
                    CancelOrderAction cancel = (CancelOrderAction) action;
                    FreightOrder order = orders.get(cancel.orderId());
                    if (order == null) {
                        return ApplyResult.failed("订单不存在");
                    }
                    if (!order.cancel(0L)) {
                        return ApplyResult.failed("订单已结束");
                    }
                    log.add("CANCEL " + cancel.orderId());
                    return ApplyResult.applied();
                }
                case MarketAction.REISSUE_REQUEST: {
                    ReissueRequestAction reissue = (ReissueRequestAction) action;
                    if (!orders.containsKey(reissue.orderId())) {
                        return ApplyResult.failed("订单不存在");
                    }
                    log.add("REISSUE " + reissue.orderId());
                    return ApplyResult.applied("reissued:" + reissue.orderId());
                }
                default:
                    return ApplyResult.failed("不支持的操作: " + action.type());
            }
        };

        MarketCycleEngine engine = new MarketCycleEngine(settings, handler, 8);
        FreightOrder order = FreightOrder.villageDemand("order-1", VILLAGE, List.of(OrderLine.of("bread", 10)),
                Set.of("market/a"), Set.of("market"), 100L, 20L, T0, settings);
        SubmissionReceipt post = engine.submit(new PostOrderAction(VILLAGE, order));
        SubmissionReceipt acceptA = engine.submit(accept("order-1", "org-a"));
        SubmissionReceipt acceptB = engine.submit(accept("order-1", "org-b"));
        SubmissionReceipt reissue = engine.submit(new ReissueRequestAction("order-1", ORG_B, "pkg-7"));
        SubmissionReceipt cancel = engine.submit(new CancelOrderAction("order-1", VILLAGE, "不需要了"));

        // Nothing has been applied at submit time.
        assertTrue(orders.isEmpty());
        assertEquals(OrderStatus.OPEN, order.status());
        assertTrue(log.isEmpty());
        assertEquals(Optional.of(ActionStatus.PENDING), engine.status(post.actionId()));
        assertEquals(Optional.of(ActionStatus.PENDING), engine.status(acceptA.actionId()));
        assertTrue(engine.pendingActions().size() == 5);

        TickResult result = engine.tick(1200);
        assertEquals(5, result.attempted());
        assertEquals(4, result.applied());
        assertEquals(1, result.failed());
        assertEquals(0, result.remainingDue());
        assertEquals(List.of("POST order-1", "ACCEPT order-1 by org-a", "REISSUE order-1", "CANCEL order-1"), log);

        ActionRecord rejectedAccept = engine.requireAction(acceptB.actionId());
        assertEquals(ActionStatus.FAILED, rejectedAccept.status());
        assertEquals("订单已被接单或已取消", rejectedAccept.message());
        assertEquals("订单已被接单或已取消", rejectedAccept.result());
        assertEquals(1200L, rejectedAccept.processedGameTick().longValue());

        assertEquals("org-a", engine.requireAction(acceptA.actionId()).result());
        assertEquals("reissued:order-1", engine.requireAction(reissue.actionId()).result());
        assertEquals(ActionStatus.APPLIED, engine.status(cancel.actionId()).orElseThrow());
        assertEquals("org-a", order.lockedOrganizationId().orElseThrow());
        assertEquals(OrderStatus.CANCELLED, order.status());
        assertEquals(1, orders.size());
    }

    // ------------------------------------------------------------------ receipts / queries / validation

    @Test
    void receiptsDrainInCompletionOrderAndNotifyListener() {
        RecordingHandler handler = new RecordingHandler();
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 2);
        List<ActionRecord> notified = new ArrayList<>();
        engine.setCompletionListener(notified::add);

        SubmissionReceipt a1 = engine.submit(action("o-1"));
        SubmissionReceipt a2 = engine.submit(action("o-2"));
        SubmissionReceipt a3 = engine.submit(action("o-3"));
        SubmissionReceipt a4 = engine.submit(action("o-4"));
        engine.tick(10);                       // applies act-1, act-2
        engine.cancelPending(a4.actionId());   // cancels act-4 between ticks
        engine.tick(11);                       // applies act-3
        assertEquals(3, handler.calls.size());

        assertEquals(List.of("act-1", "act-2", "act-4", "act-3"),
                engine.peekCompletedResults().stream().map(ActionRecord::actionId).toList());
        assertEquals(4, engine.queuedResultCount());

        List<ActionRecord> drained = engine.drainCompletedResults();
        assertEquals(List.of(a1.actionId(), a2.actionId(), a4.actionId(), a3.actionId()),
                drained.stream().map(ActionRecord::actionId).toList());
        assertEquals(ActionStatus.CANCELLED, drained.get(2).status());
        assertEquals(ActionStatus.APPLIED, drained.get(3).status());
        assertTrue(engine.drainCompletedResults().isEmpty());
        assertEquals(0, engine.queuedResultCount());
        assertTrue(engine.peekCompletedResults().isEmpty());
        assertEquals(drained, notified, "listener sees the same receipts in the same order");

        // A listener that throws must not break processing or lose receipts.
        engine.setCompletionListener(record -> {
            throw new IllegalStateException("listener bug");
        });
        engine.submit(action("o-5"));
        engine.tick(20);
        assertEquals(4, handler.calls.size());
        assertEquals(1, engine.drainCompletedResults().size());
        assertEquals(ActionStatus.APPLIED, engine.requireAction("act-5").status());

        engine.setCompletionListener(null);
        engine.submit(action("o-6"));
        engine.tick(30);
        assertEquals(1, engine.drainCompletedResults().size());
    }

    @Test
    void queriesAndSnapshotExposeClockAndQueueForGui() {
        RecordingHandler handler = new RecordingHandler();
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 4, 0L);
        engine.tick(4);
        SubmissionReceipt r1 = engine.submit(action("o-1"));
        SubmissionReceipt r2 = engine.submit(action("o-2"));

        assertEquals(Optional.empty(), engine.status("act-404"));
        assertEquals(Optional.empty(), engine.action("act-404"));
        assertTrue(engine.ticksUntilProcessing("act-404").isEmpty());
        assertThrows(NoSuchElementException.class, () -> engine.requireAction("act-404"));
        assertEquals(List.of(r1.actionId(), r2.actionId()),
                engine.pendingActions().stream().map(ActionRecord::actionId).toList());
        assertEquals(6L, engine.ticksUntilNextCycle());
        assertEquals(6L, engine.ticksUntilCycle(1));
        assertEquals(0L, engine.ticksUntilCycle(0));
        assertEquals(16L, engine.ticksUntilCycle(2));
        assertEquals(10L, engine.cycleStartTick(1));
        assertEquals(1L, engine.cycleOf(19));
        assertEquals(2L, engine.cycleOf(20));

        engine.tick(5);
        assertEquals(0.5d, engine.cycleProgress(), 1e-12);
        assertEquals(5L, engine.ticksUntilProcessing(r1.actionId()).orElseThrow());
        assertFalse(engine.isDue(r1.actionId()));
        assertEquals(0, engine.dueCount());

        EngineSnapshot before = engine.snapshot();
        assertEquals(5L, before.currentGameTick());
        assertEquals(10L, before.cycleTicks());
        assertEquals(0L, before.currentCycle());
        assertEquals(1L, before.nextCycle());
        assertEquals(5L, before.ticksUntilNextCycle());
        assertEquals(0.5d, before.cycleProgress(), 1e-12);
        assertEquals(4, before.maxActionsPerTick());
        assertEquals(2, before.pendingCount());
        assertEquals(0, before.dueCount());
        assertEquals(0, before.queuedResultCount());
        assertEquals(2, before.totalActions());
        assertEquals(2, before.actions().size());

        engine.tick(10);
        EngineSnapshot after = engine.snapshot();
        assertEquals(10L, after.currentGameTick());
        assertEquals(1L, after.currentCycle());
        assertEquals(2L, after.nextCycle());
        assertEquals(10L, after.ticksUntilNextCycle());
        assertEquals(0.0d, after.cycleProgress(), 1e-12);
        assertEquals(0, after.pendingCount());
        assertEquals(0, after.dueCount());
        assertEquals(2, after.queuedResultCount());
        List<ActionRecord> all = engine.allActions();
        assertEquals(ActionStatus.APPLIED, all.get(0).status());
        assertEquals(ActionStatus.APPLIED, all.get(1).status());
        assertEquals(10L, all.get(0).processedGameTick().longValue());
        assertTrue(engine.ticksUntilProcessing(r1.actionId()).isEmpty());
        assertFalse(engine.isDue(r1.actionId()));

        // Due-but-backlogged actions: cycle started, budget exhausted, still PENDING with 0 countdown.
        MarketCycleEngine small = new MarketCycleEngine(cycleTicks(10), new RecordingHandler(), 2);
        for (int i = 1; i <= 5; i++) {
            small.submit(action("q-" + i));
        }
        small.tick(10);
        assertEquals(3, small.dueCount());
        assertEquals(3, small.pendingCount());
        String backlogged = small.allActions().get(2).actionId();
        assertEquals(Optional.of(ActionStatus.PENDING), small.status(backlogged));
        assertTrue(small.isDue(backlogged));
        assertEquals(0L, small.ticksUntilProcessing(backlogged).orElseThrow());
        assertTrue(small.ticksUntilProcessing("act-1").isEmpty());
    }

    @Test
    void invalidArgumentsAreRejectedClearly() {
        RecordingHandler handler = new RecordingHandler();
        assertThrows(NullPointerException.class, () -> new MarketCycleEngine(null, handler));
        assertThrows(NullPointerException.class, () -> new MarketCycleEngine(FreightSettings.DEFAULTS, null));
        assertThrows(IllegalArgumentException.class,
                () -> new MarketCycleEngine(FreightSettings.DEFAULTS, handler, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new MarketCycleEngine(FreightSettings.DEFAULTS, handler, -3));
        assertThrows(IllegalArgumentException.class,
                () -> new MarketCycleEngine(FreightSettings.DEFAULTS, handler, 8, -1L));

        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, 8);
        assertThrows(NullPointerException.class, () -> engine.submit(null));
        assertThrows(IllegalArgumentException.class, () -> engine.submit(() -> "  "));
        assertThrows(IllegalArgumentException.class, () -> engine.submit(() -> null));
        assertThrows(IllegalArgumentException.class, () -> engine.tick(-1L));
        engine.tick(10);
        assertThrows(IllegalArgumentException.class, () -> engine.tick(9L));
        assertEquals(10L, engine.currentGameTick());
        assertThrows(NullPointerException.class, () -> engine.cancelPending(null));
        assertThrows(NullPointerException.class, () -> engine.status(null));
        assertThrows(NullPointerException.class, () -> engine.action(null));
        assertThrows(NullPointerException.class, () -> engine.requireAction(null));
        assertThrows(NullPointerException.class, () -> engine.ticksUntilProcessing(null));
        assertThrows(NullPointerException.class, () -> engine.isDue(null));
        assertThrows(IllegalArgumentException.class, () -> engine.cycleOf(-1L));
        assertThrows(IllegalArgumentException.class, () -> engine.cycleStartTick(-1L));
        assertThrows(IllegalArgumentException.class, () -> engine.ticksUntilCycle(-1L));

        // Rejected calls did not consume a sequence number or change the clock.
        assertEquals(0, engine.pendingCount());
        assertEquals(0, engine.allActions().size());
        SubmissionReceipt first = engine.submit(action("o-1"));
        assertEquals("act-1", first.actionId());
        assertEquals(1L, first.sequence());
        assertEquals("not_found", engine.cancelPending("  ").reason());
        assertEquals(1, engine.pendingCount());
    }
}
