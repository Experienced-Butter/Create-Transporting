package com.experiencedbutter.villagetransit.freight.village;

/**
 * The three order directions the village generator produces (v0.4-RULES 4).
 *
 * <ul>
 *   <li>{@link #VILLAGE_PURCHASE} — 村庄采购: the village buys goods; the seller
 *       is a trade organization that locks the order later. Maps to
 *       {@code FreightOrder.villageDemand(...)} (status OPEN, seller empty,
 *       cash on delivery). The village sells at the village buy price
 *       ({@link PricingSide#VILLAGE_BUYS}).</li>
 *   <li>{@link #VILLAGE_SUPPLY} — 村庄供货: the village sells its produce; the
 *       buyer is a trade organization that is not known yet. Maps to
 *       {@code FreightOrder.organizationPurchaseFromVillage(...)} once the
 *       buying organization (and its delivery address) is supplied (status
 *       LOCKED, prepaid, closes on shipment). The village charges the village
 *       sell price ({@link PricingSide#VILLAGE_SELLS}).</li>
 *   <li>{@link #VILLAGE_TO_VILLAGE} — 村庄→村庄: both villages are bound and
 *       the order enters the outbound queue / logistics immediately as a
 *       virtual waybill. Maps to {@code FreightOrder.villageToVillage(...)}
 *       (status LOCKED, cash on delivery, no real items). The destination
 *       village pays the origin village's sell price.</li>
 * </ul>
 */
public enum OrderKind {
    VILLAGE_PURCHASE,
    VILLAGE_SUPPLY,
    VILLAGE_TO_VILLAGE
}
