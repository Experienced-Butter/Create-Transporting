package com.experiencedbutter.villagetransit.freight.state;

import java.util.Objects;

/**
 * Result of {@link FreightState#createMarket}. On success it carries the new
 * {@link Market}; on failure {@code market} is {@code null} and {@code reason}
 * is one of {@code invalid_name}, {@code invalid_request}, {@code name_in_use}
 * or {@code cooldown}. {@code availableAtMillis} is the time the name becomes
 * free again ({@link Long#MAX_VALUE} while the name is actively held,
 * {@code 0} when not applicable).
 */
public record MarketResult(boolean success, Market market, String reason, long availableAtMillis) {

    public MarketResult {
        reason = reason == null ? "" : reason;
    }

    public static MarketResult ok(Market market) {
        return new MarketResult(true, Objects.requireNonNull(market, "market"), "", 0L);
    }

    public static MarketResult rejected(String reason, long availableAtMillis) {
        return new MarketResult(false, null, reason, availableAtMillis);
    }

    /** Id of the created market, or an empty string on failure. */
    public String marketId() {
        return market == null ? "" : market.id();
    }
}
