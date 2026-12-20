package com.experiencedbutter.villagetransit.freight;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreightSettingsAndPenaltyTest {

    @Test
    void defaultsMatchAgreedRules() {
        FreightSettings s = FreightSettings.DEFAULTS;
        assertEquals(24L * 60L * 60L * 1000L, s.nameCooldownMillis());
        assertEquals(24L * 60L * 60L * 1000L, s.packageTimeoutMillis());
        assertEquals(1200L, s.orderCycleTicks());
        assertEquals(1024, s.villageOutboundQueueLimit());
        assertEquals(1, s.villageVillageAutoReissueLimit());
        assertEquals(2.0, s.carrierPenaltyFreightMultiplier(), 1e-9);
        assertEquals(0.8, s.structureDriverPenaltyShare(), 1e-9);
        assertEquals(0.6, s.passengerBasicMultiplier(), 1e-9);
        assertEquals(1.0, s.passengerQualityMultiplier(), 1e-9);
        assertEquals(3.0, s.passengerTopMultiplier(), 1e-9);
        assertEquals(0.2, s.structureOwnerPenaltyShare(), 1e-9);
    }

    @Test
    void settingsRejectInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> new FreightSettings(0, 1, 1, 1200, 1024, 1,
                2.0, 0.8, 8, 1, 1, 0.6, 1.0, 3.0, 4, 0.8, 0.6));
        assertThrows(IllegalArgumentException.class, () -> new FreightSettings(1, 1, 1, 1200, 1024, 1,
                2.0, 1.5, 8, 1, 1, 0.6, 1.0, 3.0, 4, 0.8, 0.6));
        assertThrows(IllegalArgumentException.class, () -> new FreightSettings(1, 1, 1, 1200, 1024, 1,
                2.0, 0.8, 0, 1, 1, 0.6, 1.0, 3.0, 4, 0.8, 0.6));
    }

    @Test
    void penaltyIsTwiceFreightForManualAndTrain() {
        FreightSettings s = FreightSettings.DEFAULTS;
        var manual = CarrierPenalty.calculate(s, 36L, CarrierRef.manualPlayer("alice"));
        assertEquals(72L, manual.totalPenalty());
        assertEquals(Map.of("alice", 72L), manual.shares());

        var train = CarrierPenalty.calculate(s, 36L, CarrierRef.train("train-owner"));
        assertEquals(72L, train.totalPenalty());
        assertEquals(Map.of("train-owner", 72L), train.shares());
    }

    @Test
    void structurePenaltySplitsDriverAndOwnerWithConfigurableRatio() {
        FreightSettings s = FreightSettings.DEFAULTS;
        var split = CarrierPenalty.calculate(s, 50L, CarrierRef.structure("owner", "driver"));
        assertEquals(100L, split.totalPenalty());
        assertEquals(80L, split.shares().get("driver"));
        assertEquals(20L, split.shares().get("owner"));
        assertEquals(100L, split.shares().values().stream().mapToLong(Long::longValue).sum());

        FreightSettings custom = new FreightSettings(s.nameCooldownMillis(), s.packageTimeoutMillis(),
                s.addressQuarantineMillis(), s.orderCycleTicks(), s.villageOutboundQueueLimit(),
                s.villageVillageAutoReissueLimit(), s.carrierPenaltyFreightMultiplier(), 0.65d,
                s.orderMaxLines(), s.maxUnitPrice(), s.maxOrderValue(), s.passengerBasicMultiplier(),
                s.passengerQualityMultiplier(), s.passengerTopMultiplier(), s.topCateringMinExpectedMeals(),
                s.topCateringMinCoverage(), s.topCateringMinTopRatio());
        var customSplit = CarrierPenalty.calculate(custom, 50L, CarrierRef.structure("owner", "driver"));
        assertEquals(65L, customSplit.shares().get("driver"));
        assertEquals(35L, customSplit.shares().get("owner"));
    }

    @Test
    void sameOwnerAndDriverPaysFullPenaltyOnce() {
        var split = CarrierPenalty.calculate(FreightSettings.DEFAULTS, 30L, CarrierRef.structure("same", "same"));
        assertEquals(60L, split.totalPenalty());
        assertEquals(1, split.shares().size());
        assertEquals(60L, split.shares().get("same"));
    }

    @Test
    void noCarrierOrZeroFreightMeansNoPenalty() {
        assertEquals(0L, CarrierPenalty.calculate(FreightSettings.DEFAULTS, 36L, null).totalPenalty());
        assertEquals(0L, CarrierPenalty.calculate(FreightSettings.DEFAULTS, 0L,
                CarrierRef.manualPlayer("alice")).totalPenalty());
        assertTrue(CarrierPenalty.calculate(FreightSettings.DEFAULTS, 0L,
                CarrierRef.manualPlayer("alice")).shares().isEmpty());
    }
}
