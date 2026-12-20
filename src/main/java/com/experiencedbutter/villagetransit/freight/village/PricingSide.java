package com.experiencedbutter.villagetransit.freight.village;

/**
 * Which side of the village counter a price is quoted for.
 *
 * <p>The village always sells at {@link #VILLAGE_SELLS} >= it buys at
 * {@link #VILLAGE_BUYS}, so buying from and selling back to the same village
 * (or another village at the same prices) can never yield a risk-free profit.</p>
 */
public enum PricingSide {
    /** The village is the buyer (procurement / 收购价): what the village pays per unit. */
    VILLAGE_BUYS,
    /** The village is the seller (supply / 卖价): what the village charges per unit. */
    VILLAGE_SELLS
}
