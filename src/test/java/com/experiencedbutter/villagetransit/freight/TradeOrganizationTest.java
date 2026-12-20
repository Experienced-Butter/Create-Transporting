package com.experiencedbutter.villagetransit.freight;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TradeOrganizationTest {

    @Test
    void onlyLeaderCanChangeWeightsAndSumMustBe10000() {
        TradeOrganization org = new TradeOrganization("org-gold", "金穗运输", "leader");
        assertTrue(org.addMember("helper"));
        assertFalse(org.setWeightsAs("helper", Map.of("leader", 5000, "helper", 5000)));
        assertFalse(org.setWeightsAs("leader", Map.of("leader", 6000, "helper", 3000)));
        assertFalse(org.setWeightsAs("leader", Map.of("leader", 6000, "stranger", 4000)));
        assertFalse(org.setWeightsAs("leader", Map.of("leader", 12000, "helper", -2000)));
        assertTrue(org.setWeightsAs("leader", Map.of("leader", 6000, "helper", 4000)));
        assertEquals(6000, org.weightsBasisPoints().get("leader"));
        assertEquals(4000, org.weightsBasisPoints().get("helper"));
    }

    @Test
    void weightSnapshotIsNotAffectedByLaterChanges() {
        TradeOrganization org = new TradeOrganization("org", "Org", "leader");
        org.addMember("helper");
        org.setWeightsAs("leader", Map.of("leader", 5000, "helper", 5000));
        Map<String, Integer> snapshot = org.snapshotWeights();
        org.setWeightsAs("leader", Map.of("leader", 9000, "helper", 1000));
        assertEquals(5000, snapshot.get("leader"));
        assertEquals(5000, snapshot.get("helper"));
        assertEquals(9000, org.weightsBasisPoints().get("leader"));
    }

    @Test
    void splitPaymentDistributesEveryUnitUsingLargestRemainder() {
        Map<String, Integer> weights = new LinkedHashMap<>();
        weights.put("leader", 3333);
        weights.put("a", 3333);
        weights.put("b", 3334);
        Map<String, Long> split = TradeOrganization.splitPayment(100L, weights);
        assertEquals(100L, split.values().stream().mapToLong(Long::longValue).sum());
        assertEquals(33L, split.get("leader"));
        assertEquals(33L, split.get("a"));
        assertEquals(34L, split.get("b"));

        Map<String, Long> tiny = TradeOrganization.splitPayment(1L, weights);
        assertEquals(1L, tiny.values().stream().mapToLong(Long::longValue).sum());
        Map<String, Long> zero = TradeOrganization.splitPayment(0L, weights);
        assertEquals(0L, zero.values().stream().mapToLong(Long::longValue).sum());
        assertThrows(IllegalArgumentException.class, () -> TradeOrganization.splitPayment(100L,
                Map.of("a", 5000)));
    }

    @Test
    void autoAcceptThresholdFiltersByPriceMarketAndCategory() {
        TradeOrganization org = new TradeOrganization("org", "Org", "leader");
        org.setAutoAcceptRules(new TradeOrganization.AutoAcceptRules(true, 8L, 60L,
                Set.of("north"), Set.of("raw", "tools")));
        assertTrue(org.shouldAutoAccept(8L, 60L, "north", "raw"));
        assertFalse(org.shouldAutoAccept(7L, 60L, "north", "raw"));
        assertFalse(org.shouldAutoAccept(8L, 59L, "north", "raw"));
        assertFalse(org.shouldAutoAccept(8L, 60L, "south", "raw"));
        assertFalse(org.shouldAutoAccept(8L, 60L, "north", "food"));
        org.setAutoAcceptRules(TradeOrganization.AutoAcceptRules.disabled());
        assertFalse(org.shouldAutoAccept(100L, 1000L, "north", "raw"));
    }

    @Test
    void leaderCannotBeRemovedAndDissolvedOrgStopsAccepting() {
        TradeOrganization org = new TradeOrganization("org", "Org", "leader");
        assertFalse(org.removeMember("leader"));
        assertTrue(org.addMember("helper"));
        assertTrue(org.removeMember("helper"));
        org.setAutoAcceptRules(new TradeOrganization.AutoAcceptRules(true, 0L, 0L, Set.of(), Set.of()));
        assertTrue(org.shouldAutoAccept(1L, 1L, "m", "c"));
    }
}
