package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VillageEconomicProfileTest {

    private static VillageEconomicProfile.Builder base() {
        return VillageEconomicProfile.builder("village-a")
                .population(20)
                .biome(BiomeCategory.AGRICULTURAL)
                .markets("north")
                .lastCensusMillis(1234L);
    }

    @Test
    void derivedCountsFollowProfessionBuckets() {
        VillageEconomicProfile profile = base()
                .profession(VillageProfession.FARMER, 4)
                .profession(VillageProfession.TOOLSMITH, 2)
                .profession(VillageProfession.UNEMPLOYED, 3)
                .profession(VillageProfession.NITWIT, 1)
                .profession(VillageProfession.CLERIC, 0)
                .build();

        assertEquals(10, profile.totalProfessionCount());
        assertEquals(6, profile.employedCount());
        assertEquals(10, profile.idleCount());
        assertEquals(4, profile.count(VillageProfession.FARMER));
        assertEquals(0, profile.count(VillageProfession.CLERIC));
        assertFalse(profile.professionCounts().containsKey(VillageProfession.CLERIC),
                "zero counts are dropped");
        assertEquals(0, profile.count(null));
        assertEquals(2, profile.distinctEmployedProfessions());
        assertEquals(TradeEntityRef.village("village-a"), profile.villageRef());
    }

    @Test
    void isActiveRequiresResidentsBoxAndMarket() {
        assertTrue(base().build().isActive());
        assertFalse(base().population(0).build().isActive());
        assertFalse(base().hasValidReceivingBox(false).build().isActive());
        assertFalse(VillageEconomicProfile.builder("v").population(10).build().isActive(),
                "no joined market -> inactive");
        // population 0 with markets/box is still inactive
        assertFalse(VillageEconomicProfile.builder("v").population(0).markets("north").build().isActive());
    }

    @Test
    void validationRejectsInvalidCensusData() {
        assertThrows(IllegalArgumentException.class, () -> base().population(-1).build());
        assertThrows(IllegalArgumentException.class, () -> base().profession(VillageProfession.FARMER, -1).build());
        // profession counts may not exceed population
        assertThrows(IllegalArgumentException.class, () -> VillageEconomicProfile.builder("v")
                .population(3).biome(BiomeCategory.GENERIC).markets("north")
                .profession(VillageProfession.FARMER, 2)
                .profession(VillageProfession.CLERIC, 2)
                .build());
        assertThrows(IllegalArgumentException.class, () -> VillageEconomicProfile.builder("v")
                .population(3).markets("north")
                .profession(VillageProfession.UNEMPLOYED, 2)
                .profession(VillageProfession.NITWIT, 2)
                .build());
        assertThrows(IllegalArgumentException.class, () -> VillageEconomicProfile.builder(null).build());
        assertThrows(IllegalArgumentException.class, () -> VillageEconomicProfile.builder("   ").build());
        assertThrows(NullPointerException.class, () -> VillageEconomicProfile.builder("v").biome(null).build());
        assertThrows(IllegalArgumentException.class, () -> base().lastCensusMillis(-1L).build());
        assertThrows(IllegalArgumentException.class, () -> VillageEconomicProfile.builder("v").markets("  ").build());
        assertThrows(IllegalArgumentException.class, () -> new VillageEconomicProfile("v", 5, null,
                BiomeCategory.GENERIC, Set.of("north"), true, 0L));
        Map<VillageProfession, Integer> withNullValue = new LinkedHashMap<>();
        withNullValue.put(VillageProfession.FARMER, null);
        assertThrows(IllegalArgumentException.class, () -> new VillageEconomicProfile("v", 5, withNullValue,
                BiomeCategory.GENERIC, Set.of("north"), true, 0L));
    }

    @Test
    void stateIsDefensivelyCopiedTrimmedAndUnmodifiable() {
        Map<VillageProfession, Integer> counts = new EnumMap<>(VillageProfession.class);
        counts.put(VillageProfession.FARMER, 3);
        Set<String> markets = new LinkedHashSet<>();
        markets.add(" north ");
        markets.add("east");

        VillageEconomicProfile profile = new VillageEconomicProfile("  village-a  ", 10, counts,
                BiomeCategory.AGRICULTURAL, markets, true, 42L);
        counts.put(VillageProfession.FARMER, 9);
        markets.add("south");

        assertEquals("village-a", profile.villageId());
        assertEquals(3, profile.count(VillageProfession.FARMER));
        assertEquals(Set.of("north", "east"), profile.joinedMarkets());
        assertThrows(UnsupportedOperationException.class,
                () -> profile.professionCounts().put(VillageProfession.CLERIC, 1));
        assertThrows(UnsupportedOperationException.class, () -> profile.joinedMarkets().add("west"));
    }

    @Test
    void sharedMarketsAreIntersectedInOwnOrder() {
        VillageEconomicProfile a = base().markets("north", "east").build();
        VillageEconomicProfile b = VillageEconomicProfile.builder("village-b").population(5)
                .biome(BiomeCategory.GENERIC).markets("east", "south").build();

        assertEquals(Set.of("east"), a.sharedMarkets(b));
        assertTrue(a.sharesMarket(b, "east"));
        assertFalse(a.sharesMarket(b, "north"));
        assertFalse(a.sharesMarket(b, "  "));
        assertTrue(a.sharedMarkets(null).isEmpty());
        assertTrue(b.sharedMarkets(a).contains("east"));
    }
}
