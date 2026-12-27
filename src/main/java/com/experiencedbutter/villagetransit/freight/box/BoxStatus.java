package com.experiencedbutter.villagetransit.freight.box;

/**
 * Lifecycle status of a receiving box (v0.4-RULES.md section 2).
 *
 * <ul>
 *   <li>{@link #UNBOUND}: the box has not been activated yet (no market selected,
 *       or the first activation failed). No address is registered for it.</li>
 *   <li>{@link #ACTIVE}: bound and connected; can receive packages, settle and
 *       auto-output matched packages.</li>
 *   <li>{@link #SUSPENDED}: temporary failure because the bound station / platform
 *       lamp / trade station was removed or disconnected. The address stays reserved
 *       in {@code AddressRegistry}; receiving, settlement and auto-output are paused
 *       until the station reconnects.</li>
 *   <li>{@link #QUARANTINE}: the box was removed (or its market was deleted). Its
 *       address stays quarantined for the configured window (24h by default) before
 *       anyone may bind it again. The box object is permanently unusable for
 *       receiving/binding; a new {@link ReceivingBox} must be created.</li>
 * </ul>
 */
public enum BoxStatus {
    UNBOUND,
    ACTIVE,
    SUSPENDED,
    QUARANTINE;

    /** Only an active box may receive, settle or auto-output packages. */
    public boolean canReceive() {
        return this == ACTIVE;
    }

    /** True while the box owns a live address (active or temporarily suspended). */
    public boolean ownsAddress() {
        return this == ACTIVE || this == SUSPENDED;
    }
}
