package com.experiencedbutter.villagetransit.freight.service;

import com.experiencedbutter.villagetransit.freight.DeliveryResult;
import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightPackage;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.OrderSettlement;
import com.experiencedbutter.villagetransit.freight.state.FreightState;

import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Pure-Java package settlement service: feeds an incoming package into its bound
 * order and computes the payment matrix outcome using {@link OrderSettlement}.
 *
 * <p>Behaviour:</p>
 * <ol>
 *   <li>The order is looked up by {@code orderId}; a missing/blank/unknown order
 *       returns {@link PackageSettlementResult#failure} with {@code order_not_found}.</li>
 *   <li>A blank/null {@code packageId} is rejected with {@code invalid_package}.</li>
 *   <li>{@code virtual == true} calls {@link FreightOrder#applyVirtualDelivery(String, long)}
 *       (village → village waybills, contents ignored). {@code virtual == false} calls
 *       {@link FreightOrder#applyDelivery(String, Map, long)} with the supplied
 *       contents.</li>
 *   <li>A rejected delivery (order not active, empty package, invalid contents, wrong
 *       virtual direction, ...) is returned as an unsettled result carrying the
 *       delivery's reason; the order was not mutated by that rejected call.</li>
 *   <li>When the delivery is accepted the order state (status, line progress) has been
 *       mutated. If the order is now COMPLETED, the payment outcome is computed with
 *       {@link OrderSettlement#onDeliveryCompleted(FreightOrder, boolean)} where
 *       {@code destinationAddressActive} is whether the state's
 *       {@link com.experiencedbutter.villagetransit.freight.AddressRegistry} currently
 *       holds an ACTIVE binding for {@code targetAddress} (the package's destination).
 *       If the order is only PARTIAL (or nothing matched), the payment is
 *       {@link OrderSettlement.Outcome#notPaid(String)} with {@code order_not_completed}.</li>
 * </ol>
 *
 * <p>The service does not move money, does not change the {@link FreightPackage}'s
 * lifecycle state and does not touch item stacks. It is not thread-safe and is meant
 * to run on the server main thread; the Minecraft layer wraps it, marks its data dirty
 * and logs the payment outcome.</p>
 */
public final class FreightPackageSettlementService {

    /** Failure reason when the target order does not exist in the state. */
    public static final String REASON_ORDER_NOT_FOUND = "order_not_found";
    /** Failure reason when no usable package id was supplied. */
    public static final String REASON_INVALID_PACKAGE = "invalid_package";
    /** Payment reason used while the order is not yet COMPLETED. */
    public static final String REASON_ORDER_NOT_COMPLETED = "order_not_completed";
    private static final String REASON_DELIVERY_REJECTED = "delivery_rejected";

    private final FreightState state;
    private final FreightSettings settings;
    private final LongSupplier clock;

    public FreightPackageSettlementService(FreightState state, FreightSettings settings) {
        this(state, settings, System::currentTimeMillis);
    }

    /**
     * @param state    freight state holding the order and address registry, must not be null
     * @param settings freight settings (kept for the service contract and future use), must not be null
     * @param clock    wall-clock source in epoch milliseconds for delivery timestamps, must not be null
     */
    public FreightPackageSettlementService(FreightState state, FreightSettings settings, LongSupplier clock) {
        this.state = Objects.requireNonNull(state, "state");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public FreightState state() {
        return state;
    }

    public FreightSettings settings() {
        return settings;
    }

    // ------------------------------------------------------------------ settlement

    /**
     * Settles a package using the service clock as the delivery timestamp.
     *
     * @see #settlePackage(String, String, Map, boolean, String, long)
     */
    public PackageSettlementResult settlePackage(String packageId, String orderId, Map<String, Integer> contents,
                                                 boolean virtual, String targetAddress) {
        return settlePackage(packageId, orderId, contents, virtual, targetAddress, clock.getAsLong());
    }

    /**
     * Settles a package against its order.
     *
     * @param packageId     the incoming package id
     * @param orderId       the bound order id
     * @param contents      real item contents (ignored for virtual packages; may be null)
     * @param virtual       true for village → village virtual waybills
     * @param targetAddress destination address used to check whether the buyer's box is
     *                      still ACTIVE when the order completes (may be null/blank → inactive)
     * @param nowMillis     delivery timestamp passed to the order
     */
    public PackageSettlementResult settlePackage(String packageId, String orderId, Map<String, Integer> contents,
                                                 boolean virtual, String targetAddress, long nowMillis) {
        FreightOrder order = orderId == null || orderId.isBlank() ? null : state.order(orderId).orElse(null);
        if (order == null) {
            return PackageSettlementResult.failure(packageId, orderId, null, REASON_ORDER_NOT_FOUND);
        }
        if (packageId == null || packageId.isBlank()) {
            return PackageSettlementResult.failure(packageId, order.id(), order.status(), REASON_INVALID_PACKAGE);
        }
        DeliveryResult delivery = virtual
                ? order.applyVirtualDelivery(packageId, nowMillis)
                : order.applyDelivery(packageId, contents, nowMillis);
        if (!delivery.accepted()) {
            return rejectedDelivery(order, packageId, delivery);
        }
        boolean completed = delivery.completed();
        OrderSettlement.Outcome payment = paymentFor(order, delivery, targetAddress);
        return settledDelivery(order, packageId, completed, payment, delivery);
    }

    /** Settles a {@link FreightPackage} using its own id, order, contents, virtual flag and target address. */
    public PackageSettlementResult settlePackage(FreightPackage pkg) {
        Objects.requireNonNull(pkg, "pkg");
        return settlePackage(pkg.packageId(), pkg.orderId(), pkg.contents(), pkg.virtual(), pkg.targetAddress(),
                clock.getAsLong());
    }

    /** Builds the rejected result while preserving the raw delivery for diagnostics. */
    private static PackageSettlementResult rejectedDelivery(FreightOrder order, String packageId,
                                                             DeliveryResult delivery) {
        String reason = delivery.reason() == null || delivery.reason().isBlank()
                ? REASON_DELIVERY_REJECTED : delivery.reason();
        return new PackageSettlementResult(false, order.id(), packageId, order.status(), false,
                OrderSettlement.Outcome.notPaid(reason), reason, delivery);
    }

    /** Computes payment only after an accepted delivery, so incomplete deliveries skip address lookup. */
    private OrderSettlement.Outcome paymentFor(FreightOrder order, DeliveryResult delivery, String targetAddress) {
        if (!delivery.completed()) {
            return OrderSettlement.Outcome.notPaid(REASON_ORDER_NOT_COMPLETED);
        }
        boolean destinationActive = targetAddress != null && !targetAddress.isBlank()
                && state.addresses().canReceive(targetAddress);
        return OrderSettlement.onDeliveryCompleted(order, destinationActive);
    }

    /** Builds the successful result from the already-applied delivery and computed payment. */
    private static PackageSettlementResult settledDelivery(FreightOrder order, String packageId, boolean completed,
                                                           OrderSettlement.Outcome payment, DeliveryResult delivery) {
        return new PackageSettlementResult(true, order.id(), packageId, order.status(), completed, payment, "",
                delivery);
    }
}
