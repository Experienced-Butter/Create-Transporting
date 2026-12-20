package com.experiencedbutter.villagetransit.freight;

/**
 * Pure payment matrix for the four trade directions. Actual wallet / village
 * economy side effects are applied by the Minecraft-facing service layer; this
 * class only decides whether and how much is paid in each situation.
 */
public final class OrderSettlement {

    private OrderSettlement() {
    }

    public record Outcome(boolean paid, long goodsAmount, long freightAmount, String reason) {
        public long total() {
            return goodsAmount + freightAmount;
        }

        public static Outcome notPaid(String reason) {
            return new Outcome(false, 0L, 0L, reason);
        }
    }

    /**
     * Player organization -> village prepaid trade: buyer pays before the village ships.
     * After shipment the order closes; an undelivered package is never reissued or refunded.
     */
    public static Outcome prepayment(FreightOrder order) {
        if (order == null) {
            return Outcome.notPaid("invalid_order");
        }
        var direction = order.direction();
        if (direction.isEmpty() || direction.get() != TradeDirection.VILLAGE_TO_ORGANIZATION) {
            return Outcome.notPaid("not_prepaid_direction");
        }
        if (order.status() != OrderStatus.LOCKED && order.status() != OrderStatus.PARTIAL) {
            return Outcome.notPaid("order_not_payable");
        }
        return new Outcome(true, order.goodsTotal(), order.freightFee(), "prepaid_before_ship");
    }

    /**
     * Called when an order reaches COMPLETED through package delivery.
     *
     * @param destinationAddressActive whether the buyer's receiving box address is still active
     */
    public static Outcome onDeliveryCompleted(FreightOrder order, boolean destinationAddressActive) {
        if (order == null) {
            return Outcome.notPaid("invalid_order");
        }
        var direction = order.direction();
        if (direction.isEmpty()) {
            return Outcome.notPaid("no_seller");
        }
        if (order.status() != OrderStatus.COMPLETED) {
            return Outcome.notPaid("order_not_completed");
        }
        return switch (direction.get()) {
            case VILLAGE_TO_VILLAGE -> {
                if (!destinationAddressActive) {
                    yield Outcome.notPaid("village_box_invalid_destroy");
                }
                yield new Outcome(true, order.goodsTotal(), order.freightFee(), "virtual_order_completed");
            }
            case VILLAGE_TO_ORGANIZATION -> Outcome.notPaid("prepaid_order_closed_on_ship");
            case ORGANIZATION_TO_VILLAGE -> {
                if (!destinationAddressActive) {
                    yield Outcome.notPaid("village_box_invalid_destroy");
                }
                yield new Outcome(true, order.goodsTotal(), order.freightFee(), "cash_on_delivery");
            }
            case ORGANIZATION_TO_ORGANIZATION -> {
                // Even if the receiving box was invalidated, the buyer organization still pays
                // to prevent malicious box destruction from cancelling an order.
                yield destinationAddressActive
                        ? new Outcome(true, order.goodsTotal(), order.freightFee(), "cash_on_delivery")
                        : new Outcome(true, order.goodsTotal(), order.freightFee(), "buyer_org_pays_invalid_box");
            }
        };
    }
}
