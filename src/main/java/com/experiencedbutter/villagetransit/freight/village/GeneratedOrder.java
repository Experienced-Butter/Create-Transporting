package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.OrderLine;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A generated, not yet posted village order draft. It is decoupled from
 * {@link FreightOrder} so a draft can exist before an order id is assigned or
 * before the counterparty organization is known, and can be converted with
 * {@link #toFreightOrder}.
 *
 * <p>Party invariants per {@link OrderKind}:</p>
 * <ul>
 *   <li>{@link OrderKind#VILLAGE_PURCHASE}: {@code buyer} = purchasing village,
 *       {@code seller} = {@code null} (an organization locks it later; OPEN).</li>
 *   <li>{@link OrderKind#VILLAGE_SUPPLY}: {@code seller} = supplying village,
 *       {@code buyer} = {@code null} (the buying organization is supplied when
 *       the order is posted). {@code deliveryAddresses} is empty here because
 *       the delivery address belongs to the buying organization.</li>
 *   <li>{@link OrderKind#VILLAGE_TO_VILLAGE}: both villages present and
 *       distinct; {@code buyer} is the destination village whose receiving box
 *       address(es) are in {@code deliveryAddresses}.</li>
 * </ul>
 *
 * <p>Monetary invariants: every line price is already capped by
 * {@code maxUnitPrice}; {@code goodsTotal} equals the sum of all line totals and
 * never exceeds {@code maxOrderValue}; {@code freightFee >= 0}.</p>
 *
 * @param draftId           deterministic draft id (unique inside one generation run)
 * @param kind              order direction
 * @param templateId        id of the template pool that produced the draft
 * @param profession        profession scope of the template, or {@link VillageProfession#NONE}
 * @param buyer             buyer party, {@code null} only for {@link OrderKind#VILLAGE_SUPPLY}
 * @param seller            seller party, {@code null} only for {@link OrderKind#VILLAGE_PURCHASE}
 * @param lines             non-empty priced lines with distinct item ids
 * @param goodsTotal        sum of line totals (capped by maxOrderValue)
 * @param freightFee        per-order freight fee (0 when no fare calculator is configured)
 * @param deliveryAddresses destination receiving-box addresses; non-empty for
 *                          purchase and village-to-village, empty for supply
 * @param tenderMarkets     markets the order is tendered in (joined markets / shared markets)
 * @param createdAtMillis   creation timestamp stamped on the draft
 */
public record GeneratedOrder(
        String draftId,
        OrderKind kind,
        String templateId,
        VillageProfession profession,
        TradeEntityRef buyer,
        TradeEntityRef seller,
        List<GeneratedLine> lines,
        long goodsTotal,
        long freightFee,
        Set<String> deliveryAddresses,
        Set<String> tenderMarkets,
        long createdAtMillis
) {

    public GeneratedOrder {
        if (draftId == null || draftId.isBlank()) {
            throw new IllegalArgumentException("draftId must not be blank");
        }
        draftId = draftId.trim();
        Objects.requireNonNull(kind, "kind");
        if (templateId == null || templateId.isBlank()) {
            throw new IllegalArgumentException("templateId must not be blank");
        }
        templateId = templateId.trim();
        if (profession == null) {
            profession = VillageProfession.NONE;
        }
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("order needs at least one line");
        }
        List<GeneratedLine> lineCopy = new ArrayList<>(lines);
        Set<String> seenItems = new LinkedHashSet<>();
        long sum = 0L;
        for (GeneratedLine line : lineCopy) {
            if (line == null) {
                throw new IllegalArgumentException("line must not be null");
            }
            if (!seenItems.add(line.itemId())) {
                throw new IllegalArgumentException("duplicate order line for " + line.itemId());
            }
            try {
                sum = Math.addExact(sum, line.lineTotal());
            } catch (ArithmeticException overflow) {
                throw new IllegalArgumentException("goodsTotal overflows long", overflow);
            }
        }
        if (goodsTotal != sum) {
            throw new IllegalArgumentException("goodsTotal must equal the sum of line totals");
        }
        if (freightFee < 0L) {
            throw new IllegalArgumentException("freightFee must be >= 0");
        }
        if (createdAtMillis < 0L) {
            throw new IllegalArgumentException("createdAtMillis must be >= 0");
        }
        switch (kind) {
            case VILLAGE_PURCHASE -> {
                requireVillage(buyer, "buyer");
                if (seller != null) {
                    throw new IllegalArgumentException("village purchase must not have a seller yet");
                }
            }
            case VILLAGE_SUPPLY -> {
                if (buyer != null) {
                    throw new IllegalArgumentException("village supply must not have a buyer yet");
                }
                requireVillage(seller, "seller");
            }
            case VILLAGE_TO_VILLAGE -> {
                requireVillage(buyer, "buyer");
                requireVillage(seller, "seller");
                if (buyer.id().equals(seller.id())) {
                    throw new IllegalArgumentException("village-to-village parties must be different villages");
                }
            }
        }
        deliveryAddresses = copyNames(deliveryAddresses, "deliveryAddresses");
        if (kind != OrderKind.VILLAGE_SUPPLY && deliveryAddresses.isEmpty()) {
            throw new IllegalArgumentException(kind + " needs at least one delivery address");
        }
        tenderMarkets = copyNames(tenderMarkets, "tenderMarkets");
        lines = List.copyOf(lineCopy);
    }

    public Optional<TradeEntityRef> buyerOptional() {
        return Optional.ofNullable(buyer);
    }

    public Optional<TradeEntityRef> sellerOptional() {
        return Optional.ofNullable(seller);
    }

    public boolean isPurchase() {
        return kind == OrderKind.VILLAGE_PURCHASE;
    }

    public boolean isSupply() {
        return kind == OrderKind.VILLAGE_SUPPLY;
    }

    public boolean isVillageToVillage() {
        return kind == OrderKind.VILLAGE_TO_VILLAGE;
    }

    /** Lines converted to the freight core line type. */
    public List<OrderLine> orderLines() {
        List<OrderLine> out = new ArrayList<>(lines.size());
        for (GeneratedLine line : lines) {
            out.add(line.toOrderLine());
        }
        return List.copyOf(out);
    }

    /** Item ids requested by this order, in line order. */
    public List<String> itemIds() {
        List<String> out = new ArrayList<>(lines.size());
        for (GeneratedLine line : lines) {
            out.add(line.itemId());
        }
        return List.copyOf(out);
    }

    /**
     * Converts a village purchase or village-to-village draft into a
     * {@link FreightOrder}:
     * <ul>
     *   <li>purchase -> {@link FreightOrder#villageDemand} (OPEN, seller empty, COD);</li>
     *   <li>village-to-village -> {@link FreightOrder#villageToVillage} (LOCKED,
     *       virtual waybill, COD).</li>
     * </ul>
     * A supply draft needs the buying organization and its delivery address;
     * use {@link #toFreightOrder(String, TradeEntityRef, Set, FreightSettings)}.
     *
     * @throws IllegalStateException if this is a {@link OrderKind#VILLAGE_SUPPLY} draft
     */
    public FreightOrder toFreightOrder(String orderId, FreightSettings settings) {
        Objects.requireNonNull(settings, "settings");
        List<OrderLine> orderLines = orderLines();
        return switch (kind) {
            case VILLAGE_PURCHASE -> FreightOrder.villageDemand(orderId, buyer, orderLines, deliveryAddresses,
                    tenderMarkets, goodsTotal, freightFee, createdAtMillis, settings);
            case VILLAGE_TO_VILLAGE -> FreightOrder.villageToVillage(orderId, buyer, seller, orderLines,
                    deliveryAddresses, tenderMarkets, goodsTotal, freightFee, createdAtMillis, settings);
            case VILLAGE_SUPPLY -> throw new IllegalStateException(
                    "village supply needs the buying organization and its delivery address");
        };
    }

    /**
     * Full conversion. For a supply draft the buying organization and its
     * delivery address(es) must be supplied; the result is the prepaid
     * {@code village -> organization} order created by
     * {@link FreightOrder#organizationPurchaseFromVillage} (LOCKED, closes on
     * shipment). For purchase / village-to-village drafts the extra arguments
     * are ignored and this delegates to {@link #toFreightOrder(String, FreightSettings)}.
     */
    public FreightOrder toFreightOrder(String orderId, TradeEntityRef buyerOrganization,
                                       Set<String> organizationDeliveryAddresses, FreightSettings settings) {
        Objects.requireNonNull(settings, "settings");
        if (kind != OrderKind.VILLAGE_SUPPLY) {
            return toFreightOrder(orderId, settings);
        }
        if (buyerOrganization == null || !buyerOrganization.isOrganization()) {
            throw new IllegalArgumentException("village supply needs a buying organization");
        }
        if (organizationDeliveryAddresses == null || organizationDeliveryAddresses.isEmpty()) {
            throw new IllegalArgumentException("village supply needs the buyer organization's delivery address");
        }
        return FreightOrder.organizationPurchaseFromVillage(orderId, buyerOrganization, seller, orderLines(),
                organizationDeliveryAddresses, tenderMarkets, goodsTotal, freightFee, createdAtMillis, settings);
    }

    private static void requireVillage(TradeEntityRef ref, String role) {
        if (ref == null || !ref.isVillage()) {
            throw new IllegalArgumentException(role + " must be a village");
        }
    }

    private static Set<String> copyNames(Set<String> raw, String name) {
        if (raw == null || raw.isEmpty()) {
            return Set.of();
        }
        Set<String> copy = new LinkedHashSet<>();
        for (String value : raw) {
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(name + " must not contain blank values");
            }
            copy.add(value.trim());
        }
        return Collections.unmodifiableSet(copy);
    }
}
