package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.FreightSettings;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultOrderTemplatesTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final FreightCatalog CATALOG = FreightCatalog.defaultCatalog(S);
    private static final DefaultOrderTemplates T = DefaultOrderTemplates.INSTANCE;

    @Test
    void everyEmployedProfessionHasSupplyAndDemandAndLaborPoolHasNone() {
        for (VillageProfession profession : VillageProfession.values()) {
            if (profession.isEmployed()) {
                assertFalse(T.professionSupply(profession).isEmpty(), profession + " needs a supply pool");
                assertFalse(T.professionDemand(profession).isEmpty(), profession + " needs a demand pool");
            } else {
                assertTrue(T.professionSupply(profession).isEmpty(), profession + " must not supply goods");
                assertTrue(T.professionDemand(profession).isEmpty(), profession + " must not demand via profession");
            }
        }
        assertFalse(T.genericDemand().isEmpty(), "generic daily demand is what NONE/NITWIT villages buy");
    }

    @Test
    void everyBiomeHasRegionalSupplyAndDemandAndAllItemsExistInCatalog() {
        for (BiomeCategory biome : BiomeCategory.values()) {
            List<TemplateEntry> supply = T.biomeSupply(biome);
            List<TemplateEntry> demand = T.biomeDemand(biome);
            assertFalse(supply.isEmpty(), biome + " needs a supply pool");
            assertFalse(demand.isEmpty(), biome + " needs a demand pool");
            assertAllKnown(supply, "biome " + biome + " supply");
            assertAllKnown(demand, "biome " + biome + " demand");
        }
        for (VillageProfession profession : VillageProfession.values()) {
            assertAllKnown(T.professionSupply(profession), "profession " + profession + " supply");
            assertAllKnown(T.professionDemand(profession), "profession " + profession + " demand");
        }
        assertAllKnown(T.genericDemand(), "generic demand");
    }

    private static void assertAllKnown(List<TemplateEntry> entries, String label) {
        Set<String> seen = new HashSet<>();
        for (TemplateEntry entry : entries) {
            assertTrue(CATALOG.contains(entry.itemId()),
                    label + " references item missing from default catalog: " + entry.itemId());
            assertTrue(seen.add(entry.itemId()), label + " repeats item " + entry.itemId());
            assertTrue(entry.minQuantity() >= 1 && entry.maxQuantity() >= entry.minQuantity());
        }
    }

    @Test
    void templatesContainTheRuleSpecifiedTradeGoods() {
        assertContains(T.professionSupply(VillageProfession.TOOLSMITH), "minecraft:iron_axe");
        assertContains(T.professionDemand(VillageProfession.TOOLSMITH), "minecraft:iron_ingot");
        assertContains(T.professionDemand(VillageProfession.TOOLSMITH), "minecraft:diamond");
        assertContains(T.professionSupply(VillageProfession.FARMER), "minecraft:bread");
        assertContains(T.professionSupply(VillageProfession.FARMER), "minecraft:wheat");
        assertContains(T.professionSupply(VillageProfession.FISHERMAN), "minecraft:cod");
        assertContains(T.professionSupply(VillageProfession.SHEPHERD), "minecraft:white_wool");
        assertContains(T.professionSupply(VillageProfession.BUTCHER), "minecraft:cooked_beef");
        assertContains(T.professionSupply(VillageProfession.WEAPONSMITH), "minecraft:iron_sword");
        assertContains(T.professionSupply(VillageProfession.ARMORER), "minecraft:iron_chestplate");
        assertContains(T.professionSupply(VillageProfession.MASON), "minecraft:stone_bricks");
        assertContains(T.professionSupply(VillageProfession.FLETCHER), "minecraft:arrow");
        assertContains(T.professionSupply(VillageProfession.CARTOGRAPHER), "minecraft:map");
        assertContains(T.professionSupply(VillageProfession.LIBRARIAN), "minecraft:book");
        assertContains(T.professionDemand(VillageProfession.LIBRARIAN), "minecraft:paper");
        assertContains(T.professionSupply(VillageProfession.LEATHERWORKER), "minecraft:leather_helmet");
        assertContains(T.professionDemand(VillageProfession.LEATHERWORKER), "minecraft:leather");
        assertContains(T.professionDemand(VillageProfession.CLERIC), "minecraft:gold_ingot");
        assertContains(T.professionDemand(VillageProfession.CLERIC), "minecraft:redstone");
        assertContains(T.professionSupply(VillageProfession.CLERIC), "minecraft:redstone_lamp");

        assertContains(T.biomeSupply(BiomeCategory.DESERT_BADLANDS), "minecraft:sand");
        assertContains(T.biomeSupply(BiomeCategory.DESERT_BADLANDS), "minecraft:sandstone");
        assertContains(T.biomeSupply(BiomeCategory.DESERT_BADLANDS), "minecraft:glass");
        assertContains(T.biomeDemand(BiomeCategory.DESERT_BADLANDS), "minecraft:water_bucket");
        assertContains(T.biomeDemand(BiomeCategory.DESERT_BADLANDS), "minecraft:potion");
        assertContains(T.biomeDemand(BiomeCategory.DESERT_BADLANDS), "minecraft:bread");
        assertContains(T.biomeSupply(BiomeCategory.TAIGA_SNOW), "minecraft:spruce_log");
        assertContains(T.biomeSupply(BiomeCategory.TAIGA_SNOW), "minecraft:sweet_berries");
        assertContains(T.biomeDemand(BiomeCategory.TAIGA_SNOW), "minecraft:leather");
        assertContains(T.biomeDemand(BiomeCategory.TAIGA_SNOW), "minecraft:white_wool");
        assertContains(T.biomeSupply(BiomeCategory.FOREST_JUNGLE), "minecraft:oak_log");
        assertContains(T.biomeSupply(BiomeCategory.MOUNTAIN_STONE), "minecraft:raw_iron");
        assertContains(T.biomeSupply(BiomeCategory.MOUNTAIN_STONE), "minecraft:coal");
        assertContains(T.biomeSupply(BiomeCategory.OCEAN_BEACH), "minecraft:cod");
        assertContains(T.genericDemand(), "minecraft:bread");
    }

    @Test
    void profileSpecificTemplateListsAreFilteredByProfessionAndBiome() {
        VillageEconomicProfile toolsmith = VillageEconomicProfile.builder("v-tools")
                .population(20).biome(BiomeCategory.GENERIC).markets("north")
                .profession(VillageProfession.TOOLSMITH, 1)
                .build();
        List<String> supplyIds = T.supplyTemplates(toolsmith).stream().map(TradeTemplate::id).toList();
        List<String> demandIds = T.demandTemplates(toolsmith).stream().map(TradeTemplate::id).toList();
        assertTrue(supplyIds.contains("profession:toolsmith:supply"));
        assertTrue(supplyIds.contains("biome:generic:supply"));
        assertFalse(supplyIds.contains("profession:farmer:supply"));
        assertTrue(demandIds.contains("profession:toolsmith:demand"));
        assertTrue(demandIds.contains("biome:generic:demand"));
        assertTrue(demandIds.contains("generic:daily_demand"));
        assertFalse(demandIds.contains("profession:farmer:demand"));
        for (TradeTemplate template : T.supplyTemplates(toolsmith)) {
            assertEquals(OrderKind.VILLAGE_SUPPLY, template.kind());
        }
        for (TradeTemplate template : T.demandTemplates(toolsmith)) {
            assertEquals(OrderKind.VILLAGE_PURCHASE, template.kind());
        }

        VillageEconomicProfile noneVillage = VillageEconomicProfile.builder("v-none")
                .population(20).biome(BiomeCategory.DESERT_BADLANDS).markets("east")
                .profession(VillageProfession.NITWIT, 1)
                .build();
        List<String> noneDemand = T.demandTemplates(noneVillage).stream().map(TradeTemplate::id).toList();
        assertEquals(List.of("biome:desert_badlands:demand", "generic:daily_demand"), noneDemand);
        List<String> noneSupply = T.supplyTemplates(noneVillage).stream().map(TradeTemplate::id).toList();
        assertEquals(List.of("biome:desert_badlands:supply"), noneSupply);
    }

    @Test
    void builderOverridesAndRemovesTemplatesWithoutTouchingTheSharedInstance() {
        DefaultOrderTemplates custom = T.toBuilder()
                .professionSupply(VillageProfession.FARMER, TemplateEntry.of("mymod:turnip", 2, 4))
                .professionSupply(VillageProfession.CLERIC, List.of())
                .genericDemand(TemplateEntry.of("minecraft:bread", 1, 2))
                .build();

        assertEquals(List.of(TemplateEntry.of("mymod:turnip", 2, 4)),
                custom.professionSupply(VillageProfession.FARMER));
        assertEquals(T.professionDemand(VillageProfession.FARMER), custom.professionDemand(VillageProfession.FARMER));
        assertTrue(custom.professionSupply(VillageProfession.CLERIC).isEmpty());
        assertFalse(custom.professionDemand(VillageProfession.CLERIC).isEmpty());
        assertEquals(List.of(TemplateEntry.of("minecraft:bread", 1, 2)), custom.genericDemand());
        // shared default instance untouched
        assertTrue(T.professionSupply(VillageProfession.FARMER).stream()
                .anyMatch(entry -> entry.itemId().equals("minecraft:wheat")));
        assertFalse(T.professionSupply(VillageProfession.CLERIC).isEmpty());

        DefaultOrderTemplates empty = DefaultOrderTemplates.builder().build();
        assertTrue(empty.genericDemand().isEmpty());
        assertTrue(empty.professionSupply(VillageProfession.FARMER).isEmpty());
        VillageEconomicProfile profile = VillageEconomicProfile.builder("v").population(10)
                .biome(BiomeCategory.AGRICULTURAL).markets("north").profession(VillageProfession.FARMER, 1).build();
        assertTrue(empty.supplyTemplates(profile).isEmpty());
        assertTrue(empty.demandTemplates(profile).isEmpty());
    }

    @Test
    void templateModelValidatesItsInputs() {
        assertThrows(IllegalArgumentException.class, () -> new TemplateEntry(" ", 1, 2));
        assertThrows(IllegalArgumentException.class, () -> new TemplateEntry("minecraft:bread", 0, 2));
        assertThrows(IllegalArgumentException.class, () -> new TemplateEntry("minecraft:bread", 5, 2));
        assertThrows(IllegalArgumentException.class, () -> new TradeTemplate("t", OrderKind.VILLAGE_SUPPLY,
                null, null, false, 1, List.of(TemplateEntry.of("minecraft:bread", 1, 2))));
        assertThrows(IllegalArgumentException.class, () -> new TradeTemplate("t", OrderKind.VILLAGE_TO_VILLAGE,
                VillageProfession.FARMER, null, false, 1, List.of(TemplateEntry.of("minecraft:bread", 1, 2))));
        assertThrows(IllegalArgumentException.class, () -> new TradeTemplate("t", OrderKind.VILLAGE_SUPPLY,
                VillageProfession.FARMER, null, false, 1, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new TradeTemplate("t", OrderKind.VILLAGE_SUPPLY,
                VillageProfession.FARMER, null, false, 1, List.of(TemplateEntry.of("minecraft:bread", 1, 2),
                        TemplateEntry.of("minecraft:bread", 2, 3))));
        assertThrows(IllegalArgumentException.class, () -> new TradeTemplate("t", OrderKind.VILLAGE_SUPPLY,
                VillageProfession.FARMER, null, false, 0, List.of(TemplateEntry.of("minecraft:bread", 1, 2))));
    }

    private static void assertContains(List<TemplateEntry> entries, String itemId) {
        assertTrue(entries.stream().anyMatch(entry -> entry.itemId().equals(itemId)),
                "expected template entry " + itemId);
    }
}
