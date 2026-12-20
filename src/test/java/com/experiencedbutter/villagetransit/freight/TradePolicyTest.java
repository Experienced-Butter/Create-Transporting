package com.experiencedbutter.villagetransit.freight;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TradePolicyTest {

    @Test
    void villageToVillageIsVirtualWithSingleAutoReissueAndPenalty() {
        TradePolicy p = TradePolicy.forDirection(TradeDirection.VILLAGE_TO_VILLAGE);
        assertTrue(p.virtualCargo());
        assertTrue(p.autoReissueOnce());
        assertFalse(p.manualReissueAllowed());
        assertTrue(p.penaltyOnReissueFailure());
        assertFalse(p.prepaid());
        assertEquals(TradePolicy.InvalidBoxOutcome.DESTROY_NO_SETTLEMENT, p.invalidBoxOutcome());
    }

    @Test
    void villageToOrganizationIsPrepaidClosedOnShipAndNeverReissued() {
        TradePolicy p = TradePolicy.forDirection(TradeDirection.VILLAGE_TO_ORGANIZATION);
        assertFalse(p.virtualCargo());
        assertTrue(p.prepaid());
        assertTrue(p.closesOnShip());
        assertFalse(p.autoReissueOnce());
        assertFalse(p.manualReissueAllowed());
        assertTrue(p.excessToReceiver());
        assertEquals(TradePolicy.InvalidBoxOutcome.NO_REFUND_ORDER_CLOSED, p.invalidBoxOutcome());
    }

    @Test
    void organizationToVillageIsCodWithManualReissueAndDiscardsExcess() {
        TradePolicy p = TradePolicy.forDirection(TradeDirection.ORGANIZATION_TO_VILLAGE);
        assertFalse(p.virtualCargo());
        assertTrue(p.cashOnDelivery());
        assertTrue(p.manualReissueAllowed());
        assertFalse(p.autoReissueOnce());
        assertFalse(p.excessToReceiver());
        assertEquals(TradePolicy.InvalidBoxOutcome.DESTROY_NO_SETTLEMENT, p.invalidBoxOutcome());
    }

    @Test
    void organizationToOrganizationKeepsBuyerPaymentOnInvalidBox() {
        TradePolicy p = TradePolicy.forDirection(TradeDirection.ORGANIZATION_TO_ORGANIZATION);
        assertTrue(p.cashOnDelivery());
        assertTrue(p.manualReissueAllowed());
        assertTrue(p.excessToReceiver());
        assertEquals(TradePolicy.InvalidBoxOutcome.BUYER_ORGANIZATION_PAYS, p.invalidBoxOutcome());
    }

    @Test
    void directionsDeriveFromBuyerAndSellerKinds() {
        TradeEntityRef village = TradeEntityRef.village("v");
        TradeEntityRef org = TradeEntityRef.organization("o");
        assertEquals(TradeDirection.VILLAGE_TO_VILLAGE, TradeDirection.between(village, village));
        assertEquals(TradeDirection.VILLAGE_TO_ORGANIZATION, TradeDirection.between(org, village));
        assertEquals(TradeDirection.ORGANIZATION_TO_VILLAGE, TradeDirection.between(village, org));
        assertEquals(TradeDirection.ORGANIZATION_TO_ORGANIZATION, TradeDirection.between(org, org));
    }
}
