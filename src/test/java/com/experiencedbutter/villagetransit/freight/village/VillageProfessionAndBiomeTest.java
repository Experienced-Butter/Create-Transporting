package com.experiencedbutter.villagetransit.freight.village;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VillageProfessionAndBiomeTest {

    @Test
    void professionFromIdIsLenientAndUnknownFallsBackToNone() {
        assertEquals(VillageProfession.FARMER, VillageProfession.fromId("farmer"));
        assertEquals(VillageProfession.TOOLSMITH, VillageProfession.fromId("minecraft:toolsmith"));
        assertEquals(VillageProfession.LIBRARIAN, VillageProfession.fromId("  LibRarian "));
        assertEquals(VillageProfession.LEATHERWORKER, VillageProfession.fromId("leatherworker"));
        assertEquals(VillageProfession.UNEMPLOYED, VillageProfession.fromId("unemployed"));
        assertEquals(VillageProfession.NITWIT, VillageProfession.fromId("nitwit"));
        assertEquals(VillageProfession.NONE, VillageProfession.fromId("none"));
        // Modded / unknown professions become generic villagers.
        assertEquals(VillageProfession.NONE, VillageProfession.fromId("astronomer"));
        assertEquals(VillageProfession.NONE, VillageProfession.fromId("mymod:beekeeper"));
        assertEquals(VillageProfession.NONE, VillageProfession.fromId(""));
        assertEquals(VillageProfession.NONE, VillageProfession.fromId("   "));
        assertEquals(VillageProfession.NONE, VillageProfession.fromId(null));
    }

    @Test
    void professionIdsAreUniqueLowercaseAndEmployedFlagsAreConsistent() {
        Set<String> ids = new HashSet<>();
        for (VillageProfession profession : VillageProfession.values()) {
            assertNotNull(profession.id());
            assertFalse(profession.id().isBlank());
            assertEquals(profession.id().toLowerCase(java.util.Locale.ROOT), profession.id());
            assertTrue(ids.add(profession.id()), "duplicate id " + profession.id());
            assertEquals(profession, VillageProfession.fromId(profession.id()));
            assertEquals(!profession.isEmployed(), profession.isLaborPool());
        }
        assertTrue(VillageProfession.FARMER.isEmployed());
        assertTrue(VillageProfession.CLERIC.isEmployed());
        assertFalse(VillageProfession.NONE.isEmployed());
        assertFalse(VillageProfession.UNEMPLOYED.isEmployed());
        assertFalse(VillageProfession.NITWIT.isEmployed());
        assertEquals(VillageProfession.values().length, ids.size());
    }

    @Test
    void biomeCategoryParsesVanillaBiomeIdsByKeyword() {
        assertEquals(BiomeCategory.AGRICULTURAL, BiomeCategory.fromBiomeId("minecraft:plains"));
        assertEquals(BiomeCategory.AGRICULTURAL, BiomeCategory.fromBiomeId("minecraft:sunflower_plains"));
        assertEquals(BiomeCategory.DESERT_BADLANDS, BiomeCategory.fromBiomeId("minecraft:desert"));
        assertEquals(BiomeCategory.DESERT_BADLANDS, BiomeCategory.fromBiomeId("minecraft:eroded_badlands"));
        assertEquals(BiomeCategory.TAIGA_SNOW, BiomeCategory.fromBiomeId("minecraft:snowy_taiga"));
        assertEquals(BiomeCategory.TAIGA_SNOW, BiomeCategory.fromBiomeId("minecraft:ice_spikes"));
        assertEquals(BiomeCategory.TAIGA_SNOW, BiomeCategory.fromBiomeId("minecraft:old_growth_spruce_taiga"));
        assertEquals(BiomeCategory.FOREST_JUNGLE, BiomeCategory.fromBiomeId("minecraft:jungle"));
        assertEquals(BiomeCategory.FOREST_JUNGLE, BiomeCategory.fromBiomeId("minecraft:dark_forest"));
        assertEquals(BiomeCategory.FOREST_JUNGLE, BiomeCategory.fromBiomeId("minecraft:cherry_grove"));
        assertEquals(BiomeCategory.MOUNTAIN_STONE, BiomeCategory.fromBiomeId("minecraft:stony_peaks"));
        assertEquals(BiomeCategory.MOUNTAIN_STONE, BiomeCategory.fromBiomeId("minecraft:meadow"));
        assertEquals(BiomeCategory.OCEAN_BEACH, BiomeCategory.fromBiomeId("minecraft:deep_ocean"));
        assertEquals(BiomeCategory.OCEAN_BEACH, BiomeCategory.fromBiomeId("minecraft:snowy_beach"));
        assertEquals(BiomeCategory.OCEAN_BEACH, BiomeCategory.fromBiomeId("minecraft:frozen_ocean"));
        assertEquals(BiomeCategory.OCEAN_BEACH, BiomeCategory.fromBiomeId("minecraft:stony_shore"));
        // Unclassified / nether / end / unknown modded biomes fall back to GENERIC.
        assertEquals(BiomeCategory.GENERIC, BiomeCategory.fromBiomeId("minecraft:mushroom_fields"));
        assertEquals(BiomeCategory.GENERIC, BiomeCategory.fromBiomeId("minecraft:nether_wastes"));
        assertEquals(BiomeCategory.GENERIC, BiomeCategory.fromBiomeId("mymod:crystal_caverns"));
        assertEquals(BiomeCategory.GENERIC, BiomeCategory.fromBiomeId(""));
        assertEquals(BiomeCategory.GENERIC, BiomeCategory.fromBiomeId(null));
        // Category ids round-trip.
        assertEquals(BiomeCategory.DESERT_BADLANDS, BiomeCategory.fromId("desert_badlands"));
        assertEquals(BiomeCategory.GENERIC, BiomeCategory.fromId("not_a_category"));
    }

    @Test
    void moddedBiomeIdsAreClassifiedByKeywordAndBiomeTags() {
        assertEquals(BiomeCategory.TAIGA_SNOW, BiomeCategory.fromBiomeId("mymod:frozen_forest"),
                "frozen keyword is checked before forest in the built-in table");
        assertEquals(BiomeCategory.DESERT_BADLANDS, BiomeCategory.fromBiomeId("mymod:red_desert"));
        assertEquals(BiomeCategory.OCEAN_BEACH, BiomeCategory.fromBiomeId("mymod:coral_ocean"));
        // Tags win over keyword guessing.
        assertEquals(BiomeCategory.TAIGA_SNOW,
                BiomeCategory.fromBiomeId("mymod:strange_land", Set.of("minecraft:is_taiga")));
        assertEquals(BiomeCategory.DESERT_BADLANDS,
                BiomeCategory.fromBiomeId("mymod:strange_desert", Set.of("#minecraft:is_badlands")));
        assertEquals(BiomeCategory.FOREST_JUNGLE,
                BiomeCategory.fromBiomeId("mymod:unknown", Set.of("minecraft:is_jungle")));
    }

    @Test
    void resolverMappingIsConfigurable() {
        BiomeCategoryResolver custom = BiomeCategoryResolver.builder()
                .withDefaultRules()
                .exact("mymod:oasis", BiomeCategory.AGRICULTURAL)
                .tag("mymod:hot_biomes", BiomeCategory.DESERT_BADLANDS)
                .keywordFirst("oasis", BiomeCategory.AGRICULTURAL)
                .keyword("crystal", BiomeCategory.MOUNTAIN_STONE)
                .build();

        assertEquals(BiomeCategory.AGRICULTURAL, custom.resolve("mymod:oasis"));
        // keywordFirst beats the built-in "desert" keyword.
        assertEquals(BiomeCategory.AGRICULTURAL, custom.resolve("mymod:desert_oasis"));
        // custom tag mapping (with or without leading '#').
        assertEquals(BiomeCategory.DESERT_BADLANDS, custom.resolve("mymod:blob", Set.of("mymod:hot_biomes")));
        assertEquals(BiomeCategory.DESERT_BADLANDS, custom.resolve("mymod:blob", Set.of("#mymod:hot_biomes")));
        // trailing keyword only applies when nothing built-in matched.
        assertEquals(BiomeCategory.MOUNTAIN_STONE, custom.resolve("mymod:crystal_caverns"));
        // defaults still work.
        assertEquals(BiomeCategory.DESERT_BADLANDS, custom.resolve("minecraft:desert"));
        assertEquals(BiomeCategory.GENERIC, custom.resolve("mymod:totally_unknown"));
    }

    @Test
    void resolverWithoutDefaultRulesOnlyUsesConfiguredMappings() {
        BiomeCategoryResolver bare = BiomeCategoryResolver.builder()
                .keyword("desert", BiomeCategory.DESERT_BADLANDS)
                .build();
        assertEquals(BiomeCategory.GENERIC, bare.resolve("minecraft:plains"));
        assertEquals(BiomeCategory.DESERT_BADLANDS, bare.resolve("minecraft:desert"));
        assertEquals(BiomeCategory.DESERT_BADLANDS, bare.resolve("mymod:sandy_desert"));
        assertEquals(BiomeCategory.GENERIC, bare.resolve(null));
        assertEquals(BiomeCategoryResolver.defaults().resolve("minecraft:taiga"), BiomeCategory.TAIGA_SNOW);
    }
}
