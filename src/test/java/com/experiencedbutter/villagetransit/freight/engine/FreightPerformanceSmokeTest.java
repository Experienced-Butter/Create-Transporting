package com.experiencedbutter.villagetransit.freight.engine;

import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Performance smoke tests for the freight engine (generous budgets; intended as regression guards). */
class FreightPerformanceSmokeTest {

    private static final TradeEntityRef VILLAGE = TradeEntityRef.village("perf-village");

    private static FreightSettings cycleTicks(long ticks) {
        FreightSettings d = FreightSettings.DEFAULTS;
        return new FreightSettings(d.nameCooldownMillis(), d.packageTimeoutMillis(), d.addressQuarantineMillis(),
                ticks, d.villageOutboundQueueLimit(), d.villageVillageAutoReissueLimit(),
                d.carrierPenaltyFreightMultiplier(), d.structureDriverPenaltyShare(), d.orderMaxLines(),
                d.maxUnitPrice(), d.maxOrderValue(), d.passengerBasicMultiplier(), d.passengerQualityMultiplier(),
                d.passengerTopMultiplier(), d.topCateringMinExpectedMeals(), d.topCateringMinCoverage(),
                d.topCateringMinTopRatio());
    }

    @Test
    void engineProcessesBulkCycleQueueWithinBudget() {
        final int actions = 10_000;
        final int slice = 64;
        int[] processed = {0};
        ActionHandler handler = action -> {
            processed[0]++;
            return ApplyResult.applied(action.orderId());
        };
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10), handler, slice);
        long start = System.nanoTime();
        for (int i = 0; i < actions; i++) {
            engine.submit(new CancelOrderAction("o-" + i, VILLAGE, "perf"));
        }
        // tick(gameTick) takes the absolute game tick; the target cycle starts at tick 10 and
        // each subsequent tick drains one slice budget until the due queue is empty.
        for (long gameTick = 10; gameTick < 10 + actions / slice + 20 && processed[0] < actions; gameTick++) {
            engine.tick(gameTick);
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
        assertEquals(actions, processed[0], "all queued actions processed on the target cycle");
        assertTrue(elapsedMs < 8_000L, "10k actions should process well under 8s, took " + elapsedMs + "ms");
    }

    @Test
    void largeQueueSubmissionStaysLinear() {
        final int actions = 20_000;
        MarketCycleEngine engine = new MarketCycleEngine(cycleTicks(10),
                action -> ApplyResult.applied(action.orderId()), 128);
        long start = System.nanoTime();
        for (int i = 0; i < actions; i++) {
            engine.submit(new CancelOrderAction("bulk-" + i, VILLAGE, "perf"));
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
        assertEquals(actions, engine.pendingCount());
        assertTrue(elapsedMs < 5_000L, "20k submissions should stay under 5s, took " + elapsedMs + "ms");
    }
}
