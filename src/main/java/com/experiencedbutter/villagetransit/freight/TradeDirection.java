package com.experiencedbutter.villagetransit.freight;

/** The four supported trade directions; their rules live in {@link TradePolicy}. */
public enum TradeDirection {
    VILLAGE_TO_VILLAGE,
    VILLAGE_TO_ORGANIZATION,
    ORGANIZATION_TO_VILLAGE,
    ORGANIZATION_TO_ORGANIZATION;

    public static TradeDirection between(TradeEntityRef buyer, TradeEntityRef seller) {
        if (buyer.isVillage() && seller.isVillage()) {
            return VILLAGE_TO_VILLAGE;
        }
        if (seller.isVillage()) {
            return VILLAGE_TO_ORGANIZATION;
        }
        if (buyer.isVillage()) {
            return ORGANIZATION_TO_VILLAGE;
        }
        return ORGANIZATION_TO_ORGANIZATION;
    }
}
