package com.experiencedbutter.villagetransit.freight.engine;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Immutable snapshot of one queued action: its queue position, payload, timing, current
 * status, user-facing message, result and the tick it was processed.
 *
 * <p>All timings are in game ticks on the engine clock:</p>
 * <ul>
 *   <li>{@code submittedGameTick}: engine clock when {@code submit} was called.</li>
 *   <li>{@code submittedCycle}: cycle that was running at submit time.</li>
 *   <li>{@code targetCycle}: cycle in which the action becomes eligible
 *       (always {@code submittedCycle + 1}).</li>
 *   <li>{@code targetCycleStartTick}: first game tick of {@code targetCycle}
 *       ({@code targetCycle * orderCycleTicks}).</li>
 *   <li>{@code processedGameTick}: tick at which the handler was invoked; {@code null}
 *       while PENDING/PROCESSING and for CANCELLED actions (no handler ever ran).</li>
 * </ul>
 */
public record ActionRecord(
        String actionId,
        long sequence,
        MarketAction action,
        String type,
        String orderId,
        long submittedGameTick,
        long submittedCycle,
        long targetCycle,
        long targetCycleStartTick,
        ActionStatus status,
        String message,
        Object result,
        Long processedGameTick
) {

    public ActionRecord {
        Objects.requireNonNull(actionId, "actionId");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(message, "message");
    }

    public boolean isTerminal() {
        return status.isTerminal();
    }

    /** Tick at which the handler ran, or empty when it never ran. */
    public OptionalLong processedTick() {
        return processedGameTick == null ? OptionalLong.empty() : OptionalLong.of(processedGameTick);
    }

    /** Failure reason for FAILED actions; empty otherwise. */
    public Optional<String> failureReason() {
        return status == ActionStatus.FAILED ? Optional.of(message) : Optional.empty();
    }

    /** Result object for APPLIED actions (may be empty) or failure payload/reason for FAILED. */
    public Optional<Object> resultValue() {
        return Optional.ofNullable(result);
    }
}
