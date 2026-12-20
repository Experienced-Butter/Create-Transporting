package com.experiencedbutter.villagetransit.freight.engine;

/**
 * Applies one queued {@link MarketAction} to the real domain state (order registry,
 * wallets, packages, addresses...).
 *
 * <p>Called synchronously from {@link MarketCycleEngine#tick(long)} on the caller's
 * thread (the server main thread in game), in FIFO submit order, at most
 * {@code maxActionsPerTick} times per tick. The handler must not retain the action's
 * mutable payload for later cross-thread mutation; everything it needs is done inside
 * this call. Conflicts between actions of the same cycle are resolved by the handler
 * (for example a second accept on an already locked order returns
 * {@link ApplyResult#failed(String)}); the engine records the outcome and keeps going
 * with the next action.</p>
 */
@FunctionalInterface
public interface ActionHandler {

    /**
     * @return the outcome; {@code null} is treated as a failure ("handler_returned_null").
     *         Throwing a {@link RuntimeException} is treated as a failure
     *         ("handler_exception: ..."), never as success.
     */
    ApplyResult apply(MarketAction action);
}
