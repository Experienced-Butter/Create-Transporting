package com.experiencedbutter.villagetransit.freight;

public enum OrderStatus {
    /** Posted, waiting for an organization to lock/accept it (or a counterparty). */
    OPEN,
    /** Counterparty locked; waiting for packages / shipment. */
    LOCKED,
    /** Some lines delivered; no settlement until the whole order is complete. */
    PARTIAL,
    /** All lines delivered (or closed on prepaid shipment for village -> organization). */
    COMPLETED,
    CANCELLED,
    EXPIRED
}
