package com.experiencedbutter.villagetransit.freight.engine;

import java.util.Objects;

/**
 * Immediate feedback returned by {@link MarketCycleEngine#submit(MarketAction)}.
 *
 * <p>The action has <strong>not</strong> been applied: {@link #status()} is always
 * {@link ActionStatus#PENDING}, {@link #message()} is "等待处理", {@link #targetCycle()}
 * is the cycle that will run it and {@link #ticksUntilProcessing()} is the countdown in
 * game ticks until {@link #targetCycleStartTick()} (between 1 and the cycle length).</p>
 */
public record SubmissionReceipt(
        String actionId,
        long sequence,
        String type,
        String orderId,
        ActionStatus status,
        String message,
        long submittedGameTick,
        long submittedCycle,
        long targetCycle,
        long targetCycleStartTick,
        long ticksUntilProcessing,
        ActionRecord action
) {

    public SubmissionReceipt {
        Objects.requireNonNull(actionId, "actionId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(action, "action");
    }

    public boolean pending() {
        return status == ActionStatus.PENDING;
    }
}
