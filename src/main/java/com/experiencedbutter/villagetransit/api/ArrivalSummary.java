package com.experiencedbutter.villagetransit.api;

import net.minecraft.core.GlobalPos;

import java.util.UUID;

/**
 * Summary of one arrival settlement, delivered to registered {@link ArrivalListener}s.
 *
 * <p>Created on the server thread after the payout has been applied, before any addon sees it.</p>
 */
public record ArrivalSummary(UUID structureId,
                             boolean subLevel,
                             GlobalPos arrivalStation,
                             int alighted,
                             int stayed,
                             int boarded,
                             long paid,
                             UUID payer) {
}
