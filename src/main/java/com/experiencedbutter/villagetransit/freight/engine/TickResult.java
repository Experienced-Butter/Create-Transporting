package com.experiencedbutter.villagetransit.freight.engine;

import java.util.List;

/**
 * Summary of one {@link MarketCycleEngine#tick(long)} call.
 *
 * @param gameTick     the tick that was advanced to
 * @param cycle        cycle containing {@code gameTick}
 * @param advanced     false for a repeated call with the same tick (no-op)
 * @param budget       max actions allowed for this tick
 * @param attempted    handler invocations performed in this call (&lt;= budget)
 * @param applied      actions that ended APPLIED in this call
 * @param failed       actions that ended FAILED in this call
 * @param remainingDue PENDING actions whose target cycle has started but that did not fit
 *                     in this tick's budget (they run on following ticks, FIFO)
 * @param pendingCount total PENDING actions (all cycles) after this call
 * @param outcomes     terminal snapshots produced in this call, in application order
 */
public record TickResult(
        long gameTick,
        long cycle,
        boolean advanced,
        int budget,
        int attempted,
        int applied,
        int failed,
        int remainingDue,
        int pendingCount,
        List<ActionRecord> outcomes
) {

    public TickResult {
        outcomes = List.copyOf(outcomes);
    }

    public boolean didWork() {
        return attempted > 0;
    }
}
