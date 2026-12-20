package com.experiencedbutter.villagetransit.freight;

/**
 * Immutable rules for one trade direction. These encode the agreed v0.4 table:
 * payment timing, virtual packages, auto/manual reissue, penalty, invalid-box
 * behaviour and ownership of excess goods.
 */
public record TradePolicy(
        TradeDirection direction,
        boolean virtualCargo,
        boolean prepaid,
        boolean closesOnShip,
        boolean autoReissueOnce,
        boolean manualReissueAllowed,
        boolean penaltyOnReissueFailure,
        InvalidBoxOutcome invalidBoxOutcome,
        boolean excessToReceiver
) {
    public enum InvalidBoxOutcome {
        /** Village buyer: no settlement, package destroyed. */
        DESTROY_NO_SETTLEMENT,
        /** Player organization buyer: the buyer organization still pays. */
        BUYER_ORGANIZATION_PAYS,
        /** Prepaid village -> organization order already closed on shipping; no refund. */
        NO_REFUND_ORDER_CLOSED
    }

    public static TradePolicy forDirection(TradeDirection direction) {
        return switch (direction) {
            case VILLAGE_TO_VILLAGE -> new TradePolicy(
                    direction,
                    true,   // virtual waybill, no real items
                    false,  // settled by order rules on arrival
                    false,
                    true,   // automatic reissue once after 24h timeout
                    false,  // players cannot manually reissue village property
                    true,   // second failure charges the first carrier
                    InvalidBoxOutcome.DESTROY_NO_SETTLEMENT,
                    false   // no real excess items exist
            );
            case VILLAGE_TO_ORGANIZATION -> new TradePolicy(
                    direction,
                    false,
                    true,   // player buyer prepays the village
                    true,   // order ends as soon as the village ships
                    false,  // no reissue
                    false,
                    false,
                    InvalidBoxOutcome.NO_REFUND_ORDER_CLOSED,
                    true    // excess belongs to the receiving organization
            );
            case ORGANIZATION_TO_VILLAGE -> new TradePolicy(
                    direction,
                    false,
                    false,  // cash on delivery
                    false,
                    false,
                    true,   // player organization may manually reissue
                    false,
                    InvalidBoxOutcome.DESTROY_NO_SETTLEMENT,
                    false   // village receiving box discards excess
            );
            case ORGANIZATION_TO_ORGANIZATION -> new TradePolicy(
                    direction,
                    false,
                    false,  // cash on delivery
                    false,
                    false,
                    true,   // manual reissue with latest address
                    false,
                    InvalidBoxOutcome.BUYER_ORGANIZATION_PAYS,
                    true    // excess belongs to the receiving organization
            );
        };
    }

    /** Convenience for callers that already have a direction. */
    public boolean cashOnDelivery() {
        return !prepaid && !virtualCargo;
    }
}
