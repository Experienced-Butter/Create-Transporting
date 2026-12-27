package com.experiencedbutter.villagetransit.freight;

public enum OrderPaymentMode {
    /** Buyer pays before the village ships; shipment ends the order, no reissue. */
    PREPAID,
    /** Buyer pays when the package is accepted at the destination / closed on arrival. */
    CASH_ON_DELIVERY
}
