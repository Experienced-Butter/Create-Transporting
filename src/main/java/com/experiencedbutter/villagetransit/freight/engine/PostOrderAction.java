package com.experiencedbutter.villagetransit.freight.engine;

import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;

import java.util.Objects;

/**
 * Request to publish a new market order (village demand/supply, organization purchase
 * or village-to-village order built with the {@link FreightOrder} factories).
 *
 * <p>The payload is the already-built order. Build it completely before submitting and
 * do not mutate it before the target cycle runs: publishing (registering it in the
 * market) is done by the {@link ActionHandler} on the main thread, never by the queue.</p>
 */
public record PostOrderAction(TradeEntityRef postedBy, FreightOrder order) implements MarketAction {

    public static final String TYPE = MarketAction.POST_ORDER;

    public PostOrderAction {
        Objects.requireNonNull(postedBy, "postedBy");
        Objects.requireNonNull(order, "order");
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public String orderId() {
        return order.id();
    }
}
