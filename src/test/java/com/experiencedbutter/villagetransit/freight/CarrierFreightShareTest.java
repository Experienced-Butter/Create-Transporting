package com.experiencedbutter.villagetransit.freight;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CarrierFreightShareTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;

    @Test
    void manualPlayerAndTrainOwnerReceiveFullFreight() {
        assertEquals(Map.of("alice", 35L),
                CarrierFreightShare.calculate(S, 35L, CarrierRef.manualPlayer("alice")).shares());
        assertEquals(Map.of("bob", 35L),
                CarrierFreightShare.calculate(S, 35L, CarrierRef.train("bob")).shares());
    }

    @Test
    void physicalStructureSplitsByConfiguredDriverShare() {
        // default structureDriverPenaltyShare = 0.8
        CarrierFreightShare.Split split = CarrierFreightShare.calculate(S, 100L,
                CarrierRef.structure("owner", "driver"));
        assertEquals(100L, split.total());
        assertEquals(80L, split.shares().get("driver"));
        assertEquals(20L, split.shares().get("owner"));
        assertEquals(100L, split.shares().values().stream().mapToLong(Long::longValue).sum());
    }

    @Test
    void structureWithoutDriverPaysOwnerAndSameDriverOwnerOnlyOnce() {
        assertEquals(Map.of("owner", 50L), CarrierFreightShare.calculate(S, 50L,
                CarrierRef.structure("owner", null)).shares());
        assertEquals(Map.of("same", 50L), CarrierFreightShare.calculate(S, 50L,
                CarrierRef.structure("same", "same")).shares());
    }

    @Test
    void zeroFreightOrMissingCarrierPaysNothing() {
        assertTrue(CarrierFreightShare.calculate(S, 0L, CarrierRef.manualPlayer("a")).shares().isEmpty());
        assertTrue(CarrierFreightShare.calculate(S, 10L, null).shares().isEmpty());
    }
}
