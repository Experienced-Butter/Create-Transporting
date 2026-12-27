package com.experiencedbutter.villagetransit.freight;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A single market order shared by villages and player trade organizations.
 *
 * <p>The four concrete directions are created by the static factories below so
 * the payment mode can never contradict the parties. Delivery never pays out by
 * itself; it only updates line progress and reports consumed / excess items.
 * A prepaid village -> organization order closes when the village ships.</p>
 */
public final class FreightOrder {

    private final String id;
    private final TradeEntityRef buyer;
    /** Null only while a village purchase demand waits for an organization to lock it. */
    private TradeEntityRef seller;
    private final List<OrderLine> lines;
    private final Set<String> deliveryAddresses;
    private final Set<String> tenderMarkets;
    private final long goodsTotal;
    private final long freightFee;
    private final OrderPaymentMode paymentMode;
    private final long createdAtMillis;
    private final int maxLines;

    private OrderStatus status;
    private String lockedOrganizationId;
    private Map<String, Integer> weightSnapshotBasisPoints = Map.of();
    private Long shippedAtMillis;

    private FreightOrder(String id, TradeEntityRef buyer, TradeEntityRef seller,
                         List<OrderLine> lines, Set<String> deliveryAddresses, Set<String> tenderMarkets,
                         long goodsTotal, long freightFee, OrderPaymentMode paymentMode,
                         long createdAtMillis, OrderStatus initialStatus, int maxLines) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("order id must not be blank");
        }
        this.id = id.trim();
        this.buyer = Objects.requireNonNull(buyer, "buyer");
        this.seller = seller;
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("order needs at least one line");
        }
        if (lines.size() > maxLines) {
            throw new IllegalArgumentException("order has more than " + maxLines + " lines");
        }
        List<OrderLine> copy = new ArrayList<>(lines);
        Set<String> seen = new LinkedHashSet<>();
        for (OrderLine line : copy) {
            if (line == null) {
                throw new IllegalArgumentException("line must not be null");
            }
            if (!seen.add(line.itemId())) {
                throw new IllegalArgumentException("duplicate order line for " + line.itemId());
            }
        }
        this.lines = copy;
        if (deliveryAddresses == null || deliveryAddresses.isEmpty()) {
            throw new IllegalArgumentException("order needs at least one delivery address");
        }
        this.deliveryAddresses = Collections.unmodifiableSet(new LinkedHashSet<>(deliveryAddresses));
        this.tenderMarkets = tenderMarkets == null
                ? Set.of()
                : Collections.unmodifiableSet(new LinkedHashSet<>(tenderMarkets));
        if (goodsTotal < 0 || freightFee < 0) {
            throw new IllegalArgumentException("amounts must be >= 0");
        }
        this.goodsTotal = goodsTotal;
        this.freightFee = freightFee;
        this.paymentMode = Objects.requireNonNull(paymentMode, "paymentMode");
        this.createdAtMillis = createdAtMillis;
        this.status = initialStatus;
        this.maxLines = maxLines;
    }

    // ------------------------------------------------------------------ factories

    public static FreightOrder villageToVillage(String id, TradeEntityRef buyerVillage, TradeEntityRef sellerVillage,
                                                List<OrderLine> lines, Set<String> deliveryAddresses,
                                                Set<String> tenderMarkets, long goodsTotal, long freightFee,
                                                long createdAtMillis, FreightSettings settings) {
        requireVillage(buyerVillage, "buyer");
        requireVillage(sellerVillage, "seller");
        return new FreightOrder(id, buyerVillage, sellerVillage, lines, deliveryAddresses, tenderMarkets,
                goodsTotal, freightFee, OrderPaymentMode.CASH_ON_DELIVERY, createdAtMillis,
                OrderStatus.LOCKED, settings.orderMaxLines());
    }

    /** Village posts a purchase demand; a trade organization locks it via {@link #lockOrganization}. */
    public static FreightOrder villageDemand(String id, TradeEntityRef buyerVillage, List<OrderLine> lines,
                                             Set<String> deliveryAddresses, Set<String> tenderMarkets,
                                             long goodsTotal, long freightFee, long createdAtMillis,
                                             FreightSettings settings) {
        requireVillage(buyerVillage, "buyer");
        return new FreightOrder(id, buyerVillage, null, lines, deliveryAddresses, tenderMarkets,
                goodsTotal, freightFee, OrderPaymentMode.CASH_ON_DELIVERY, createdAtMillis,
                OrderStatus.OPEN, settings.orderMaxLines());
    }

    /** Player organization posts an open purchase demand; another organization (or itself) locks it. */
    public static FreightOrder organizationDemand(String id, TradeEntityRef buyerOrg, List<OrderLine> lines,
                                                  Set<String> deliveryAddresses, Set<String> tenderMarkets,
                                                  long goodsTotal, long freightFee, long createdAtMillis,
                                                  FreightSettings settings) {
        if (buyerOrg == null || !buyerOrg.isOrganization()) {
            throw new IllegalArgumentException("buyer must be an organization");
        }
        return new FreightOrder(id, buyerOrg, null, lines, deliveryAddresses, tenderMarkets,
                goodsTotal, freightFee, OrderPaymentMode.CASH_ON_DELIVERY, createdAtMillis,
                OrderStatus.OPEN, settings.orderMaxLines());
    }

    /** Player organization buys from a village: buyer prepays, shipment closes the order. */
    public static FreightOrder organizationPurchaseFromVillage(String id, TradeEntityRef buyerOrg,
                                                               TradeEntityRef sellerVillage, List<OrderLine> lines,
                                                               Set<String> deliveryAddresses,
                                                               Set<String> tenderMarkets, long goodsTotal,
                                                               long freightFee, long createdAtMillis,
                                                               FreightSettings settings) {
        if (buyerOrg == null || !buyerOrg.isOrganization()) {
            throw new IllegalArgumentException("buyer must be an organization");
        }
        requireVillage(sellerVillage, "seller");
        return new FreightOrder(id, buyerOrg, sellerVillage, lines, deliveryAddresses, tenderMarkets,
                goodsTotal, freightFee, OrderPaymentMode.PREPAID, createdAtMillis,
                OrderStatus.LOCKED, settings.orderMaxLines());
    }

    /** Player organization buys from another organization (cash on delivery). */
    public static FreightOrder organizationPurchaseFromOrganization(String id, TradeEntityRef buyerOrg,
                                                                    TradeEntityRef sellerOrg, List<OrderLine> lines,
                                                                    Set<String> deliveryAddresses,
                                                                    Set<String> tenderMarkets, long goodsTotal,
                                                                    long freightFee, long createdAtMillis,
                                                                    Map<String, Integer> sellerWeightsBasisPoints,
                                                                    FreightSettings settings) {
        if (buyerOrg == null || !buyerOrg.isOrganization()) {
            throw new IllegalArgumentException("buyer must be an organization");
        }
        if (sellerOrg == null || !sellerOrg.isOrganization()) {
            throw new IllegalArgumentException("seller must be an organization");
        }
        validateWeights(sellerWeightsBasisPoints);
        FreightOrder order = new FreightOrder(id, buyerOrg, sellerOrg, lines, deliveryAddresses, tenderMarkets,
                goodsTotal, freightFee, OrderPaymentMode.CASH_ON_DELIVERY, createdAtMillis,
                OrderStatus.LOCKED, settings.orderMaxLines());
        order.lockedOrganizationId = sellerOrg.id();
        order.weightSnapshotBasisPoints = Collections.unmodifiableMap(new LinkedHashMap<>(sellerWeightsBasisPoints));
        return order;
    }

    /**
     * Restores an order from persisted state without applying the configured
     * {@code orderMaxLines} cap (the line count itself becomes the limit). Use the
     * overload taking {@link FreightSettings} when the current configuration limit
     * should be enforced on load.
     *
     * <p>Party/direction/payment/weight/status invariants enforced by the factories
     * and lifecycle methods are re-validated so corrupted data is rejected instead
     * of creating an impossible order.</p>
     *
     * @param seller                    null only for an OPEN/CANCELLED/EXPIRED village demand
     * @param lockedOrganizationId      must equal the seller id when the seller is an organization
     * @param weightSnapshotBasisPoints empty unless the seller is an organization (then sums to 10000)
     * @param shippedAtMillis           only for completed prepaid village -> organization orders
     */
    public static FreightOrder restore(String id, TradeEntityRef buyer, TradeEntityRef seller,
                                       List<OrderLine> lines, Set<String> deliveryAddresses,
                                       Set<String> tenderMarkets, long goodsTotal, long freightFee,
                                       OrderPaymentMode paymentMode, long createdAtMillis, OrderStatus status,
                                       String lockedOrganizationId, Map<String, Integer> weightSnapshotBasisPoints,
                                       Long shippedAtMillis) {
        int maxLines = lines == null ? 1 : Math.max(1, lines.size());
        return restoreInternal(id, buyer, seller, lines, deliveryAddresses, tenderMarkets, goodsTotal, freightFee,
                paymentMode, createdAtMillis, status, lockedOrganizationId, weightSnapshotBasisPoints,
                shippedAtMillis, maxLines);
    }

    /**
     * Restores an order and additionally validates its line count against
     * {@code settings.orderMaxLines()}, exactly like the original factories did.
     */
    public static FreightOrder restore(String id, TradeEntityRef buyer, TradeEntityRef seller,
                                       List<OrderLine> lines, Set<String> deliveryAddresses,
                                       Set<String> tenderMarkets, long goodsTotal, long freightFee,
                                       OrderPaymentMode paymentMode, long createdAtMillis, OrderStatus status,
                                       String lockedOrganizationId, Map<String, Integer> weightSnapshotBasisPoints,
                                       Long shippedAtMillis, FreightSettings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("settings must not be null");
        }
        return restoreInternal(id, buyer, seller, lines, deliveryAddresses, tenderMarkets, goodsTotal, freightFee,
                paymentMode, createdAtMillis, status, lockedOrganizationId, weightSnapshotBasisPoints,
                shippedAtMillis, settings.orderMaxLines());
    }

    private static FreightOrder restoreInternal(String id, TradeEntityRef buyer, TradeEntityRef seller,
                                                List<OrderLine> lines, Set<String> deliveryAddresses,
                                                Set<String> tenderMarkets, long goodsTotal, long freightFee,
                                                OrderPaymentMode paymentMode, long createdAtMillis, OrderStatus status,
                                                String lockedOrganizationId,
                                                Map<String, Integer> weightSnapshotBasisPoints,
                                                Long shippedAtMillis, int maxLines) {
        if (buyer == null) {
            throw new IllegalArgumentException("buyer must not be null");
        }
        if (paymentMode == null) {
            throw new IllegalArgumentException("paymentMode must not be null");
        }
        if (status == null) {
            throw new IllegalArgumentException("status must not be null");
        }
        if (lockedOrganizationId != null && lockedOrganizationId.isBlank()) {
            throw new IllegalArgumentException("lockedOrganizationId must not be blank when present");
        }
        Map<String, Integer> weights = weightSnapshotBasisPoints == null ? Map.of() : weightSnapshotBasisPoints;
        if (seller == null) {
            // Both village demands and player-organization demands may wait for an acceptor (OPEN),
            // or be closed before anyone accepts them (CANCELLED / EXPIRED).
            if (status == OrderStatus.LOCKED || status == OrderStatus.PARTIAL || status == OrderStatus.COMPLETED) {
                throw new IllegalArgumentException("order without a seller cannot be " + status);
            }
            if (lockedOrganizationId != null) {
                throw new IllegalArgumentException("order without a seller cannot have a locked organization");
            }
            if (!weights.isEmpty()) {
                throw new IllegalArgumentException("order without a seller cannot carry a weight snapshot");
            }
        } else {
            if (status == OrderStatus.OPEN) {
                throw new IllegalArgumentException("OPEN order must not have a seller");
            }
            TradeDirection direction = TradeDirection.between(buyer, seller);
            OrderPaymentMode expectedMode = direction == TradeDirection.VILLAGE_TO_ORGANIZATION
                    ? OrderPaymentMode.PREPAID
                    : OrderPaymentMode.CASH_ON_DELIVERY;
            if (paymentMode != expectedMode) {
                throw new IllegalArgumentException(
                        "paymentMode " + paymentMode + " contradicts direction " + direction);
            }
            if (seller.isOrganization()) {
                if (lockedOrganizationId == null || !lockedOrganizationId.equals(seller.id())) {
                    throw new IllegalArgumentException(
                            "lockedOrganizationId must equal the seller organization id: " + seller.id());
                }
                validateWeights(weights);
            } else {
                if (lockedOrganizationId != null) {
                    throw new IllegalArgumentException(
                            "lockedOrganizationId is only valid when the seller is an organization");
                }
                if (!weights.isEmpty()) {
                    throw new IllegalArgumentException(
                            "weight snapshot is only valid when the seller is an organization");
                }
            }
        }
        if (shippedAtMillis != null) {
            if (seller == null || TradeDirection.between(buyer, seller) != TradeDirection.VILLAGE_TO_ORGANIZATION) {
                throw new IllegalArgumentException(
                        "shippedAtMillis is only valid for village -> organization prepaid orders");
            }
            if (status != OrderStatus.COMPLETED) {
                throw new IllegalArgumentException("shippedAtMillis requires status COMPLETED");
            }
        }
        FreightOrder order = new FreightOrder(id, buyer, seller, lines, deliveryAddresses, tenderMarkets,
                goodsTotal, freightFee, paymentMode, createdAtMillis, status, maxLines);
        switch (status) {
            case OPEN, LOCKED -> {
                for (OrderLine line : order.lines) {
                    if (line.delivered() > 0) {
                        throw new IllegalArgumentException(status + " order must not have delivered items");
                    }
                }
            }
            case PARTIAL -> {
                boolean anyDelivered = false;
                for (OrderLine line : order.lines) {
                    if (line.delivered() > 0) {
                        anyDelivered = true;
                    }
                }
                if (!anyDelivered) {
                    throw new IllegalArgumentException("PARTIAL order needs at least one delivered item");
                }
                if (order.allSatisfied()) {
                    throw new IllegalArgumentException("PARTIAL order cannot have all lines satisfied");
                }
            }
            case COMPLETED -> {
                boolean closesOnShip = TradeDirection.between(buyer, seller) == TradeDirection.VILLAGE_TO_ORGANIZATION;
                if (closesOnShip && !order.allSatisfied() && shippedAtMillis == null) {
                    throw new IllegalArgumentException(
                            "COMPLETED prepaid order with unsatisfied lines needs shippedAtMillis");
                }
                if (!closesOnShip && !order.allSatisfied()) {
                    throw new IllegalArgumentException("COMPLETED order must have all lines satisfied");
                }
            }
            case CANCELLED, EXPIRED -> {
                // Cancelled/expired orders keep whatever progress they had when they stopped.
            }
        }
        order.lockedOrganizationId = lockedOrganizationId;
        order.weightSnapshotBasisPoints = seller != null && seller.isOrganization()
                ? Collections.unmodifiableMap(new LinkedHashMap<>(weights))
                : Map.of();
        order.shippedAtMillis = shippedAtMillis;
        return order;
    }

    // ------------------------------------------------------------------ lifecycle

    /**
     * Locks a village purchase demand to a fulfilling organization and snapshots the
     * organization's payment split. Only possible while the order is OPEN.
     */
    public boolean lockOrganization(String organizationId, Map<String, Integer> weightsBasisPoints) {
        if (status != OrderStatus.OPEN || lockedOrganizationId != null || organizationId == null
                || organizationId.isBlank()) {
            return false;
        }
        validateWeights(weightsBasisPoints);
        this.seller = TradeEntityRef.organization(organizationId);
        this.lockedOrganizationId = organizationId.trim();
        this.weightSnapshotBasisPoints = Collections.unmodifiableMap(new LinkedHashMap<>(weightsBasisPoints));
        this.status = OrderStatus.LOCKED;
        return true;
    }

    /**
     * Village -> organization prepaid orders close as soon as the village ships them.
     * Returns false for other directions (shipping alone never completes COD orders).
     */
    public boolean closeOnShipment(long nowMillis) {
        Optional<TradeDirection> direction = direction();
        if (direction.isEmpty()) {
            return false;
        }
        TradePolicy policy = TradePolicy.forDirection(direction.get());
        if (!policy.closesOnShip()) {
            return false;
        }
        if (status != OrderStatus.LOCKED && status != OrderStatus.PARTIAL) {
            return false;
        }
        this.shippedAtMillis = nowMillis;
        this.status = OrderStatus.COMPLETED;
        return true;
    }

    public boolean cancel(long nowMillis) {
        if (status == OrderStatus.COMPLETED || status == OrderStatus.CANCELLED || status == OrderStatus.EXPIRED) {
            return false;
        }
        this.status = OrderStatus.CANCELLED;
        return true;
    }

    /**
     * The accepting organization withdraws from an accepted (LOCKED) order: the order returns
     * to OPEN so other organizations can accept it again.
     */
    public boolean reopenByAccepterCancel(long nowMillis) {
        if (status != OrderStatus.LOCKED || seller == null || lockedOrganizationId == null) {
            return false;
        }
        this.seller = null;
        this.lockedOrganizationId = null;
        this.weightSnapshotBasisPoints = Map.of();
        this.shippedAtMillis = null;
        this.status = OrderStatus.OPEN;
        return true;
    }

    /**
     * Applies a real-item package to this order. Only requested items are consumed;
     * anything not requested or no longer needed is reported as excess. The order
     * settles only when every line is satisfied.
     */
    public DeliveryResult applyDelivery(String packageId, Map<String, Integer> contents, long nowMillis) {
        if (packageId == null || packageId.isBlank()) {
            return DeliveryResult.rejected("invalid_package", id, String.valueOf(packageId), status, nowMillis);
        }
        if (status != OrderStatus.LOCKED && status != OrderStatus.PARTIAL) {
            return DeliveryResult.rejected("order_not_active", id, packageId, status, nowMillis);
        }
        if (contents == null || contents.isEmpty()) {
            return DeliveryResult.rejected("empty_package", id, packageId, status, nowMillis);
        }
        for (Map.Entry<String, Integer> e : contents.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null || e.getValue() < 0) {
                return DeliveryResult.rejected("invalid_contents", id, packageId, status, nowMillis);
            }
        }
        Map<String, Integer> consumed = new LinkedHashMap<>();
        Map<String, Integer> excess = new LinkedHashMap<>();
        Map<String, Integer> offeredByItem = new LinkedHashMap<>();
        Set<String> requestedItems = new LinkedHashSet<>();
        for (OrderLine line : lines) {
            requestedItems.add(line.itemId());
        }
        for (var e : contents.entrySet()) {
            if (e.getValue() > 0) {
                offeredByItem.merge(e.getKey().trim(), e.getValue(), Integer::sum);
            }
        }
        for (int i = 0; i < lines.size(); i++) {
            OrderLine line = lines.get(i);
            int offered = offeredByItem.getOrDefault(line.itemId(), 0);
            OrderLine.Allocation allocation = line.allocate(offered);
            if (allocation.accepted() > 0) {
                lines.set(i, allocation.updatedLine());
                consumed.merge(line.itemId(), allocation.accepted(), Integer::sum);
            }
            if (allocation.excess() > 0) {
                excess.merge(line.itemId(), allocation.excess(), Integer::sum);
            }
        }
        // Items not requested by any line are entirely excess.
        for (var e : offeredByItem.entrySet()) {
            boolean known = requestedItems.contains(e.getKey());
            if (!known) {
                excess.merge(e.getKey(), e.getValue(), Integer::sum);
            }
        }
        if (consumed.isEmpty()) {
            return new DeliveryResult(true, "no_matching_items", id, packageId, consumed, excess,
                    false, status, nowMillis);
        }
        this.status = allSatisfied() ? OrderStatus.COMPLETED : OrderStatus.PARTIAL;
        boolean completed = this.status == OrderStatus.COMPLETED;
        return new DeliveryResult(true, "", id, packageId, consumed, excess, completed, status, nowMillis);
    }

    /**
     * Village -> village packages are virtual waybills with no real items. Delivering
     * one satisfies all remaining lines of its order; once complete, duplicate/old
     * packages are rejected and can never settle twice.
     */
    public DeliveryResult applyVirtualDelivery(String packageId, long nowMillis) {
        Optional<TradeDirection> direction = direction();
        if (direction.isEmpty() || direction.get() != TradeDirection.VILLAGE_TO_VILLAGE) {
            return DeliveryResult.rejected("not_virtual_direction", id, packageId, status, nowMillis);
        }
        if (status != OrderStatus.LOCKED && status != OrderStatus.PARTIAL) {
            return DeliveryResult.rejected("order_not_active", id, packageId, status, nowMillis);
        }
        Map<String, Integer> consumed = remainingByItem();
        for (int i = 0; i < lines.size(); i++) {
            OrderLine line = lines.get(i);
            lines.set(i, new OrderLine(line.itemId(), line.required(), line.required()));
        }
        this.status = OrderStatus.COMPLETED;
        return new DeliveryResult(true, "", id, packageId, consumed, Map.of(), true, status, nowMillis);
    }

    // ------------------------------------------------------------------ queries

    public String id() {
        return id;
    }

    public TradeEntityRef buyer() {
        return buyer;
    }

    public Optional<TradeEntityRef> seller() {
        return Optional.ofNullable(seller);
    }

    public OrderPaymentMode paymentMode() {
        return paymentMode;
    }

    public long goodsTotal() {
        return goodsTotal;
    }

    public long freightFee() {
        return freightFee;
    }

    public long createdAtMillis() {
        return createdAtMillis;
    }

    public Optional<Long> shippedAtMillis() {
        return Optional.ofNullable(shippedAtMillis);
    }

    public OrderStatus status() {
        return status;
    }

    public Optional<TradeDirection> direction() {
        return seller == null ? Optional.empty() : Optional.of(TradeDirection.between(buyer, seller));
    }

    public Optional<TradePolicy> policy() {
        return direction().map(TradePolicy::forDirection);
    }

    public Optional<String> lockedOrganizationId() {
        return Optional.ofNullable(lockedOrganizationId);
    }

    public Map<String, Integer> weightSnapshotBasisPoints() {
        return weightSnapshotBasisPoints;
    }

    public List<OrderLine> lines() {
        return Collections.unmodifiableList(lines);
    }

    public Set<String> deliveryAddresses() {
        return deliveryAddresses;
    }

    public Set<String> tenderMarkets() {
        return tenderMarkets;
    }

    public boolean isActive() {
        return status == OrderStatus.OPEN || status == OrderStatus.LOCKED || status == OrderStatus.PARTIAL;
    }

    public boolean allSatisfied() {
        return lines.stream().allMatch(OrderLine::satisfied);
    }

    public Map<String, Integer> remainingByItem() {
        Map<String, Integer> remaining = new LinkedHashMap<>();
        for (OrderLine line : lines) {
            if (line.remaining() > 0) {
                remaining.put(line.itemId(), line.remaining());
            }
        }
        return remaining;
    }

    public double progress() {
        long required = 0L;
        long delivered = 0L;
        for (OrderLine line : lines) {
            required += line.required();
            delivered += line.delivered();
        }
        return required == 0L ? 0.0 : (double) delivered / (double) required;
    }

    private static void requireVillage(TradeEntityRef ref, String role) {
        if (ref == null || !ref.isVillage()) {
            throw new IllegalArgumentException(role + " must be a village");
        }
    }

    static void validateWeights(Map<String, Integer> weightsBasisPoints) {
        if (weightsBasisPoints == null || weightsBasisPoints.isEmpty()) {
            throw new IllegalArgumentException("weights must not be empty");
        }
        int sum = 0;
        for (var e : weightsBasisPoints.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null || e.getValue() < 0) {
                throw new IllegalArgumentException("invalid weight entry");
            }
            sum += e.getValue();
        }
        if (sum != 10_000) {
            throw new IllegalArgumentException("weights must sum to 10000 basis points, got " + sum);
        }
    }
}
