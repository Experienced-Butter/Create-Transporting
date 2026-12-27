package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.OrderPaymentMode;
import com.experiencedbutter.villagetransit.freight.OrderStatus;
import com.experiencedbutter.villagetransit.freight.TradeDirection;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VillageOrderGeneratorTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final FreightCatalog CATALOG = FreightCatalog.defaultCatalog(S);
    private static final VillageOrderGenerator GEN = new VillageOrderGenerator(S, CATALOG);

    // ------------------------------------------------------------------ helpers

    private static FreightSettings settingsWith(long maxUnitPrice, long maxOrderValue, int orderMaxLines) {
        FreightSettings d = FreightSettings.DEFAULTS;
        return new FreightSettings(d.nameCooldownMillis(), d.packageTimeoutMillis(), d.addressQuarantineMillis(),
                d.orderCycleTicks(), d.villageOutboundQueueLimit(), d.villageVillageAutoReissueLimit(),
                d.carrierPenaltyFreightMultiplier(), d.structureDriverPenaltyShare(), orderMaxLines,
                maxUnitPrice, maxOrderValue, d.passengerBasicMultiplier(), d.passengerQualityMultiplier(),
                d.passengerTopMultiplier(), d.topCateringMinExpectedMeals(), d.topCateringMinCoverage(),
                d.topCateringMinTopRatio());
    }

    private static FreightSettings settingsWithQueueLimit(int limit) {
        FreightSettings d = FreightSettings.DEFAULTS;
        return new FreightSettings(d.nameCooldownMillis(), d.packageTimeoutMillis(), d.addressQuarantineMillis(),
                d.orderCycleTicks(), limit, d.villageVillageAutoReissueLimit(),
                d.carrierPenaltyFreightMultiplier(), d.structureDriverPenaltyShare(), d.orderMaxLines(),
                d.maxUnitPrice(), d.maxOrderValue(), d.passengerBasicMultiplier(), d.passengerQualityMultiplier(),
                d.passengerTopMultiplier(), d.topCateringMinExpectedMeals(), d.topCateringMinCoverage(),
                d.topCateringMinTopRatio());
    }

    private static VillageEconomicProfile.Builder village(String id, int population, BiomeCategory biome,
                                                          String... markets) {
        return VillageEconomicProfile.builder(id).population(population).biome(biome).markets(markets);
    }

    private static List<GeneratedOrder> ofKind(List<GeneratedOrder> orders, OrderKind kind) {
        List<GeneratedOrder> out = new ArrayList<>();
        for (GeneratedOrder order : orders) {
            if (order.kind() == kind) {
                out.add(order);
            }
        }
        return out;
    }

    private static Set<String> itemsOf(List<GeneratedOrder> orders) {
        Set<String> items = new LinkedHashSet<>();
        for (GeneratedOrder order : orders) {
            for (GeneratedLine line : order.lines()) {
                items.add(line.itemId());
            }
        }
        return items;
    }

    private static PricingSide sideOf(OrderKind kind) {
        return kind == OrderKind.VILLAGE_PURCHASE ? PricingSide.VILLAGE_BUYS : PricingSide.VILLAGE_SELLS;
    }

    private static void assertOrderInvariants(GeneratedOrder order, FreightCatalog catalog) {
        FreightSettings settings = catalog.settings();
        assertNotNull(order.draftId());
        assertFalse(order.lines().isEmpty());
        assertTrue(order.lines().size() <= Math.min(3, settings.orderMaxLines()),
                "too many lines: " + order.lines().size());
        Set<String> seen = new HashSet<>();
        long sum = 0L;
        PricingSide side = sideOf(order.kind());
        for (GeneratedLine line : order.lines()) {
            assertTrue(catalog.contains(line.itemId()), "unknown item generated: " + line.itemId());
            assertTrue(seen.add(line.itemId()), "duplicate item line " + line.itemId());
            assertTrue(line.quantity() > 0);
            long expectedUnit = catalog.unitPrice(line.itemId(), side);
            assertEquals(expectedUnit, line.unitPrice(),
                    line.itemId() + " price must equal the catalog " + side + " price");
            assertTrue(line.unitPrice() <= settings.maxUnitPrice(), "unit price over cap");
            assertEquals(line.unitPrice() * line.quantity(), line.lineTotal());
            sum += line.lineTotal();
        }
        assertEquals(sum, order.goodsTotal());
        assertTrue(order.goodsTotal() <= settings.maxOrderValue(),
                "order value " + order.goodsTotal() + " exceeds cap " + settings.maxOrderValue());
        assertTrue(order.freightFee() >= 0L);
        assertTrue(order.createdAtMillis() >= 0L);
        if (order.kind() == OrderKind.VILLAGE_SUPPLY) {
            assertTrue(order.buyerOptional().isEmpty());
            assertTrue(order.seller().isVillage());
            assertTrue(order.deliveryAddresses().isEmpty());
        } else if (order.kind() == OrderKind.VILLAGE_PURCHASE) {
            assertTrue(order.buyer().isVillage());
            assertTrue(order.sellerOptional().isEmpty());
            assertFalse(order.deliveryAddresses().isEmpty());
        } else {
            assertTrue(order.buyerOptional().orElseThrow().isVillage());
            assertTrue(order.sellerOptional().orElseThrow().isVillage());
            assertFalse(order.deliveryAddresses().isEmpty());
            assertFalse(order.buyer().id().equals(order.seller().id()));
        }
    }

    // ------------------------------------------------------------------ single-village generation

    @Test
    void sameSeedAndInputsProduceIdenticalOrders() {
        VillageEconomicProfile farmer = village("farmer-village", 40, BiomeCategory.AGRICULTURAL, "north")
                .profession(VillageProfession.FARMER, 2)
                .build();
        List<GeneratedOrder> first = GEN.generate(farmer, 12345L, 24);
        List<GeneratedOrder> second = GEN.generate(farmer, 12345L, 24);
        assertFalse(first.isEmpty());
        assertEquals(first, second);
        Set<String> draftIds = new HashSet<>();
        for (GeneratedOrder order : first) {
            assertTrue(draftIds.add(order.draftId()));
            assertOrderInvariants(order, CATALOG);
        }
        // Another seed still yields valid orders of the same size.
        List<GeneratedOrder> otherSeed = GEN.generate(farmer, 999L, 24);
        assertEquals(first.size(), otherSeed.size());
        for (GeneratedOrder order : otherSeed) {
            assertOrderInvariants(order, CATALOG);
        }
    }

    @Test
    void farmerSellsProduceAndBuysToolsAndMaterials() {
        VillageEconomicProfile farmer = village("farmer-village", 60, BiomeCategory.AGRICULTURAL, "north")
                .profession(VillageProfession.FARMER, 3)
                .build();
        // population 60 -> 2 + 60/12 + 1 profession = 8 orders (4 supply, 4 purchase)
        List<GeneratedOrder> orders = GEN.generate(farmer, 42L, 24);
        assertEquals(8, orders.size());

        List<GeneratedOrder> supply = ofKind(orders, OrderKind.VILLAGE_SUPPLY);
        List<GeneratedOrder> purchase = ofKind(orders, OrderKind.VILLAGE_PURCHASE);
        assertEquals(4, supply.size());
        assertEquals(4, purchase.size());

        Set<String> sold = itemsOf(supply);
        Set<String> bought = itemsOf(purchase);
        // Farmer supply pool is fully covered (weight 3 -> three farmer orders x 3 lines = 9 items).
        for (String item : List.of("minecraft:wheat", "minecraft:bread", "minecraft:potato", "minecraft:carrot",
                "minecraft:beetroot", "minecraft:wheat_seeds", "minecraft:apple", "minecraft:pumpkin",
                "minecraft:melon_slice")) {
            assertTrue(sold.contains(item), "farmer should sell " + item);
        }
        // Farmer demand pool (weight 3) is fully covered as well.
        assertTrue(bought.contains("minecraft:iron_hoe"));
        assertTrue(bought.contains("minecraft:shears"));
        assertTrue(bought.contains("minecraft:bone_meal"));
        assertTrue(java.util.Collections.disjoint(sold, bought), "sold and bought items must be disjoint");

        for (GeneratedOrder order : orders) {
            assertOrderInvariants(order, CATALOG);
            assertEquals(Set.of("north"), order.tenderMarkets());
            if (order.kind() == OrderKind.VILLAGE_PURCHASE) {
                assertEquals(Set.of("north/farmer-village"), order.deliveryAddresses());
                assertEquals(TradeEntityRef.village("farmer-village"), order.buyer());
                if (order.templateId().startsWith("profession:")) {
                    assertEquals(VillageProfession.FARMER, order.profession());
                } else {
                    assertEquals(VillageProfession.NONE, order.profession());
                }
            } else {
                assertEquals(TradeEntityRef.village("farmer-village"), order.seller());
                assertTrue(order.templateId().startsWith("profession:") || order.templateId().startsWith("biome:"));
            }
            for (GeneratedLine line : order.lines()) {
                long expectedUnit = order.kind() == OrderKind.VILLAGE_SUPPLY
                        ? CATALOG.sellUnitPrice(line.itemId())
                        : CATALOG.buyUnitPrice(line.itemId());
                assertEquals(expectedUnit, line.unitPrice());
            }
        }
    }

    @Test
    void toolsmithBuysIronAndSellsIronAxeWithToolPremium() {
        VillageEconomicProfile toolsmith = village("tools-village", 60, BiomeCategory.GENERIC, "north")
                .profession(VillageProfession.TOOLSMITH, 2)
                .build();
        List<GeneratedOrder> orders = GEN.generate(toolsmith, 7L, 24);
        List<GeneratedOrder> supply = ofKind(orders, OrderKind.VILLAGE_SUPPLY);
        List<GeneratedOrder> purchase = ofKind(orders, OrderKind.VILLAGE_PURCHASE);
        Set<String> sold = itemsOf(supply);
        Set<String> bought = itemsOf(purchase);

        assertTrue(sold.contains("minecraft:iron_axe"), "toolsmith must sell iron axes");
        assertTrue(sold.contains("minecraft:iron_pickaxe"));
        assertTrue(sold.contains("minecraft:iron_hoe"));
        assertTrue(sold.contains("minecraft:shears"));
        assertTrue(bought.contains("minecraft:iron_ingot"), "toolsmith must buy iron ingots");
        assertTrue(bought.contains("minecraft:diamond"));
        assertTrue(bought.contains("minecraft:stick"));
        assertFalse(bought.contains("minecraft:iron_axe"), "the toolsmith does not buy the tools it sells");
        assertFalse(sold.contains("minecraft:iron_ingot"));
        assertTrue(java.util.Collections.disjoint(sold, bought));

        // Tools carry the processing premium over raw materials.
        long axeSell = CATALOG.sellUnitPrice("minecraft:iron_axe");
        long ingotBuy = CATALOG.buyUnitPrice("minecraft:iron_ingot");
        long ingotSell = CATALOG.sellUnitPrice("minecraft:iron_ingot");
        assertTrue(axeSell > ingotBuy);
        assertTrue(axeSell > ingotSell);

        for (GeneratedOrder order : orders) {
            assertOrderInvariants(order, CATALOG);
            if (order.kind() == OrderKind.VILLAGE_SUPPLY
                    && order.templateId().equals("profession:toolsmith:supply")) {
                assertEquals("profession:toolsmith:supply", order.templateId());
                assertEquals(VillageProfession.TOOLSMITH, order.profession());
            }
        }
    }

    @Test
    void desertVillageBuysWaterAndFoodAndSellsSandSandstoneGlass() {
        VillageEconomicProfile desert = village("desert-village", 60, BiomeCategory.DESERT_BADLANDS, "east")
                .profession(VillageProfession.NONE, 10)
                .profession(VillageProfession.NITWIT, 1)
                .build();
        List<GeneratedOrder> orders = GEN.generate(desert, 5L, 24);
        // no employed professions: 2 + 60/12 = 7 orders (3 supply, 4 purchase)
        assertEquals(7, orders.size());
        Set<String> sold = itemsOf(ofKind(orders, OrderKind.VILLAGE_SUPPLY));
        Set<String> bought = itemsOf(ofKind(orders, OrderKind.VILLAGE_PURCHASE));

        for (String item : List.of("minecraft:sand", "minecraft:sandstone", "minecraft:red_sand",
                "minecraft:glass", "minecraft:terracotta", "minecraft:cactus", "minecraft:sugar_cane")) {
            assertTrue(sold.contains(item), "desert village should sell " + item);
        }
        for (String item : List.of("minecraft:water_bucket", "minecraft:potion", "minecraft:bread",
                "minecraft:cooked_beef", "minecraft:cooked_chicken", "minecraft:apple",
                "minecraft:coal", "minecraft:oak_log")) {
            assertTrue(bought.contains(item), "desert village should buy " + item);
        }
        assertTrue(java.util.Collections.disjoint(sold, bought));
        for (GeneratedOrder order : orders) {
            assertOrderInvariants(order, CATALOG);
            if (order.kind() == OrderKind.VILLAGE_PURCHASE) {
                assertEquals(Set.of("east/desert-village"), order.deliveryAddresses());
                assertTrue(Set.of("biome:desert_badlands:demand", "generic:daily_demand")
                        .contains(order.templateId()), "unexpected demand template " + order.templateId());
            }
        }
    }

    @Test
    void taigaVillageSellsSpruceAndBerriesAndBuysFoodFuelLeatherWool() {
        VillageEconomicProfile taiga = village("taiga-village", 60, BiomeCategory.TAIGA_SNOW, "north").build();
        List<GeneratedOrder> orders = GEN.generate(taiga, 11L, 24);
        Set<String> sold = itemsOf(ofKind(orders, OrderKind.VILLAGE_SUPPLY));
        Set<String> bought = itemsOf(ofKind(orders, OrderKind.VILLAGE_PURCHASE));

        for (String item : List.of("minecraft:spruce_log", "minecraft:spruce_sapling",
                "minecraft:sweet_berries", "minecraft:glow_berries")) {
            assertTrue(sold.contains(item), "taiga should sell " + item);
        }
        Set<String> taigaDemand = Set.of("minecraft:bread", "minecraft:cooked_beef", "minecraft:coal",
                "minecraft:charcoal", "minecraft:leather", "minecraft:white_wool", "minecraft:apple");
        Set<String> genericDemand = Set.of("minecraft:bread", "minecraft:cooked_beef", "minecraft:apple",
                "minecraft:coal", "minecraft:oak_log");
        Set<String> allowed = new HashSet<>(taigaDemand);
        allowed.addAll(genericDemand);
        assertTrue(allowed.containsAll(bought), "taiga buys only regional + generic demand goods: " + bought);
        for (String item : genericDemand) {
            assertTrue(bought.contains(item), "generic daily demand item missing: " + item);
        }
        long taigaSpecific = bought.stream().filter(taigaDemand::contains).count();
        assertTrue(taigaSpecific >= 6, "regional demand pool should be almost fully covered, got " + taigaSpecific);
        assertTrue(java.util.Collections.disjoint(sold, bought));
    }

    @Test
    void mountainAndOceanBiomesFollowRegionalTemplates() {
        VillageEconomicProfile mountain = village("mountain-village", 60, BiomeCategory.MOUNTAIN_STONE, "north")
                .build();
        List<GeneratedOrder> mountainOrders = GEN.generate(mountain, 3L, 24);
        Set<String> mountainSold = itemsOf(ofKind(mountainOrders, OrderKind.VILLAGE_SUPPLY));
        Set<String> mountainBought = itemsOf(ofKind(mountainOrders, OrderKind.VILLAGE_PURCHASE));
        for (String item : List.of("minecraft:cobblestone", "minecraft:stone", "minecraft:coal",
                "minecraft:raw_iron", "minecraft:raw_copper", "minecraft:raw_gold", "minecraft:andesite",
                "minecraft:diorite", "minecraft:granite")) {
            assertTrue(mountainSold.contains(item), "mountain should sell " + item);
        }
        for (String item : List.of("minecraft:bread", "minecraft:apple", "minecraft:cooked_mutton",
                "minecraft:iron_pickaxe", "minecraft:iron_axe", "minecraft:oak_log", "minecraft:cooked_beef")) {
            assertTrue(mountainBought.contains(item), "mountain should buy " + item);
        }
        assertTrue(java.util.Collections.disjoint(mountainSold, mountainBought));

        VillageEconomicProfile ocean = village("ocean-village", 60, BiomeCategory.OCEAN_BEACH, "north").build();
        List<GeneratedOrder> oceanOrders = GEN.generate(ocean, 3L, 24);
        Set<String> oceanSold = itemsOf(ofKind(oceanOrders, OrderKind.VILLAGE_SUPPLY));
        Set<String> oceanBought = itemsOf(ofKind(oceanOrders, OrderKind.VILLAGE_PURCHASE));
        for (String item : List.of("minecraft:cod", "minecraft:salmon", "minecraft:tropical_fish",
                "minecraft:pufferfish", "minecraft:ink_sac")) {
            assertTrue(oceanSold.contains(item), "ocean should sell " + item);
        }
        for (String item : List.of("minecraft:iron_axe", "minecraft:shears", "minecraft:oak_log",
                "minecraft:bread", "minecraft:apple", "minecraft:cooked_beef", "minecraft:coal")) {
            assertTrue(oceanBought.contains(item), "ocean should buy " + item);
        }
        assertTrue(java.util.Collections.disjoint(oceanSold, oceanBought));
        for (GeneratedOrder order : mountainOrders) {
            assertOrderInvariants(order, CATALOG);
        }
        for (GeneratedOrder order : oceanOrders) {
            assertOrderInvariants(order, CATALOG);
        }
    }

    // ------------------------------------------------------------------ population effects

    @Test
    void populationDrivesOrderCountAndBatchSizeButNeverUnitPrice() {
        OrderTemplateProvider onlyBread = new OrderTemplateProvider() {
            @Override
            public List<TradeTemplate> supplyTemplates(VillageEconomicProfile profile) {
                return List.of(new TradeTemplate("custom:bread", OrderKind.VILLAGE_SUPPLY,
                        VillageProfession.FARMER, null, false, 1,
                        List.of(TemplateEntry.of("minecraft:bread", 10, 10))));
            }

            @Override
            public List<TradeTemplate> demandTemplates(VillageEconomicProfile profile) {
                return List.of();
            }
        };
        VillageOrderGenerator generator = VillageOrderGenerator.builder(S, CATALOG).templates(onlyBread).build();
        VillageEconomicProfile small = village("small", 10, BiomeCategory.GENERIC, "north")
                .profession(VillageProfession.FARMER, 1).build();
        VillageEconomicProfile large = village("large", 100, BiomeCategory.GENERIC, "north")
                .profession(VillageProfession.FARMER, 1).build();

        List<GeneratedOrder> smallOrders = generator.generate(small, 1L, 24);
        List<GeneratedOrder> largeOrders = generator.generate(large, 1L, 24);

        // 2 + pop/12 + 1 distinct profession: 3 orders vs 11 orders.
        assertEquals(3, smallOrders.size());
        assertEquals(11, largeOrders.size());
        // batch scale: pop 10 -> 1.1 -> 10 * 1.1 = 11; pop 100 -> 2.0 -> 20.
        assertEquals(11, smallOrders.get(0).lines().get(0).quantity());
        for (GeneratedOrder order : smallOrders) {
            assertEquals(11, order.lines().get(0).quantity());
        }
        for (GeneratedOrder order : largeOrders) {
            assertEquals(20, order.lines().get(0).quantity());
        }
        // Unit price is identical regardless of population.
        long smallUnit = smallOrders.get(0).lines().get(0).unitPrice();
        long largeUnit = largeOrders.get(0).lines().get(0).unitPrice();
        assertEquals(smallUnit, largeUnit);
        assertEquals(CATALOG.sellUnitPrice("minecraft:bread"), smallUnit);

        assertEquals(1.0d, VillageOrderGenerator.batchScale(0), 1e-12);
        assertEquals(1.1d, VillageOrderGenerator.batchScale(10), 1e-12);
        assertEquals(2.0d, VillageOrderGenerator.batchScale(100), 1e-12);
        assertEquals(2.0d, VillageOrderGenerator.batchScale(10_000), 1e-12);
    }

    @Test
    void targetOrderCountAndQueueDepthAreCapped() {
        VillageEconomicProfile none = village("v", 60, BiomeCategory.DESERT_BADLANDS, "north").build();
        assertEquals(7, VillageOrderGenerator.targetOrderCount(none, 24));
        assertEquals(4, VillageOrderGenerator.targetOrderCount(none, 4));

        VillageEconomicProfile professions = village("v", 60, BiomeCategory.GENERIC, "north")
                .profession(VillageProfession.FARMER, 1)
                .profession(VillageProfession.FISHERMAN, 1)
                .profession(VillageProfession.SHEPHERD, 1)
                .profession(VillageProfession.BUTCHER, 1)
                .profession(VillageProfession.MASON, 1)
                .profession(VillageProfession.CLERIC, 1)
                .build();
        // 2 + 5 + min(4, 6 distinct professions) = 11
        assertEquals(11, VillageOrderGenerator.targetOrderCount(professions, 24));
        assertEquals(0, VillageOrderGenerator.targetOrderCount(professions, 0));
        VillageEconomicProfile inactive = village("v", 60, BiomeCategory.GENERIC).build();
        assertEquals(0, VillageOrderGenerator.targetOrderCount(inactive, 24));

        // Huge population is still capped by the order cap (default 24).
        VillageEconomicProfile huge = village("huge-village", 100_000, BiomeCategory.DESERT_BADLANDS, "north")
                .build();
        List<GeneratedOrder> capped = GEN.generate(huge, 1L);
        assertTrue(capped.size() <= VillageOrderGenerator.DEFAULT_MAX_ORDERS);
        assertFalse(capped.isEmpty());
        List<GeneratedOrder> cappedFive = GEN.generate(huge, 1L, 5);
        assertTrue(cappedFive.size() <= 5);
        assertFalse(cappedFive.isEmpty());

        // Queue depth suggestion grows with population and is capped by the queue limit.
        assertEquals(0, VillageOrderGenerator.recommendedQueueDepth(
                village("v", 0, BiomeCategory.GENERIC, "north").build(), S));
        assertEquals(0, VillageOrderGenerator.recommendedQueueDepth(inactive, S));
        assertEquals(18, VillageOrderGenerator.recommendedQueueDepth(
                village("v", 20, BiomeCategory.GENERIC, "north").build(), S));
        assertEquals(58, VillageOrderGenerator.recommendedQueueDepth(
                village("v", 100, BiomeCategory.GENERIC, "north").build(), S));
        assertEquals(1024, VillageOrderGenerator.recommendedQueueDepth(huge, S));
        assertEquals(50, VillageOrderGenerator.recommendedQueueDepth(
                village("v", 1000, BiomeCategory.GENERIC, "north").build(), settingsWithQueueLimit(50)));
    }

    // ------------------------------------------------------------------ safety rules

    @Test
    void sameVillageNeverBuysAndSellsSameItemAcrossManySeeds() {
        VillageEconomicProfile farmer = village("farmer-village", 60, BiomeCategory.AGRICULTURAL, "north")
                .profession(VillageProfession.FARMER, 3)
                .build();
        VillageEconomicProfile mixed = village("mixed-village", 60, BiomeCategory.GENERIC, "north")
                .profession(VillageProfession.FARMER, 2)
                .profession(VillageProfession.SHEPHERD, 1)
                .profession(VillageProfession.TOOLSMITH, 1)
                .profession(VillageProfession.LIBRARIAN, 1)
                .profession(VillageProfession.CLERIC, 1)
                .build();
        for (long seed = 0; seed < 30; seed++) {
            for (VillageEconomicProfile profile : List.of(farmer, mixed)) {
                List<GeneratedOrder> orders = GEN.generate(profile, seed, 24);
                Set<String> sold = itemsOf(ofKind(orders, OrderKind.VILLAGE_SUPPLY));
                Set<String> bought = itemsOf(ofKind(orders, OrderKind.VILLAGE_PURCHASE));
                assertTrue(java.util.Collections.disjoint(sold, bought),
                        "seed " + seed + " " + profile.villageId() + " both buys and sells "
                                + intersect(sold, bought));
                for (GeneratedOrder order : orders) {
                    assertOrderInvariants(order, CATALOG);
                }
            }
        }
    }

    @Test
    void inactiveProfilesAndZeroCapsProduceNothing() {
        VillageEconomicProfile noBox = village("v", 60, BiomeCategory.DESERT_BADLANDS, "north")
                .hasValidReceivingBox(false).build();
        VillageEconomicProfile noMarket = village("v", 60, BiomeCategory.DESERT_BADLANDS).build();
        VillageEconomicProfile noPeople = village("v", 0, BiomeCategory.DESERT_BADLANDS, "north").build();
        for (VillageEconomicProfile profile : List.of(noBox, noMarket, noPeople)) {
            assertTrue(GEN.generate(profile, 1L, 24).isEmpty());
            assertTrue(GEN.generate(profile, 1L).isEmpty());
        }
        VillageEconomicProfile active = village("v", 60, BiomeCategory.DESERT_BADLANDS, "north").build();
        assertTrue(GEN.generate(active, 1L, 0).isEmpty());
        assertTrue(GEN.generate(active, 1L, -3).isEmpty());
        assertThrows(NullPointerException.class, () -> GEN.generate(null, 1L, 24));
    }

    @Test
    void unknownItemsAreFilteredOutAndNeverGenerated() {
        // Catalog with a single known item: only that item can appear even though templates list many more.
        FreightCatalog onlyBread = FreightCatalog.builder(S)
                .add("minecraft:bread", ItemTier.COMMON, ItemCategory.FOOD, 6L)
                .build();
        VillageOrderGenerator breadGen = new VillageOrderGenerator(S, onlyBread);
        VillageEconomicProfile farmer = village("farmer-village", 60, BiomeCategory.AGRICULTURAL, "north")
                .profession(VillageProfession.FARMER, 3)
                .build();
        List<GeneratedOrder> breadOrders = breadGen.generate(farmer, 9L, 24);
        // target 8 -> 4 supply + 4 planned demand; once bread is sold, the generic demand pool (the only
        // pool that still had bread) is filtered to empty, so no purchase order is generated.
        assertEquals(4, breadOrders.size(), "supply is generated, demand pools become empty once the only item is sold");
        assertEquals(0, ofKind(breadOrders, OrderKind.VILLAGE_PURCHASE).size());
        for (GeneratedOrder order : breadOrders) {
            assertEquals(List.of("minecraft:bread"), order.itemIds());
            assertOrderInvariants(order, onlyBread);
            assertEquals(onlyBread.sellUnitPrice("minecraft:bread"), order.lines().get(0).unitPrice());
        }

        // Custom template provider mixing an unknown item with a known one: unknown is dropped.
        OrderTemplateProvider mixedProvider = new OrderTemplateProvider() {
            @Override
            public List<TradeTemplate> supplyTemplates(VillageEconomicProfile profile) {
                return List.of(new TradeTemplate("custom:mixed", OrderKind.VILLAGE_SUPPLY,
                        VillageProfession.FARMER, null, false, 1,
                        List.of(TemplateEntry.of("mymod:unobtainium", 1, 2),
                                TemplateEntry.of("minecraft:bread", 1, 2))));
            }

            @Override
            public List<TradeTemplate> demandTemplates(VillageEconomicProfile profile) {
                return List.of(new TradeTemplate("custom:demand", OrderKind.VILLAGE_PURCHASE,
                        VillageProfession.FARMER, null, false, 1,
                        List.of(TemplateEntry.of("mymod:unobtainium", 1, 2))));
            }
        };
        VillageOrderGenerator mixedGen = VillageOrderGenerator.builder(S, CATALOG)
                .templates(mixedProvider).build();
        VillageEconomicProfile smallFarmer = village("small-farmer", 12, BiomeCategory.GENERIC, "north")
                .profession(VillageProfession.FARMER, 1).build();
        List<GeneratedOrder> mixedOrders = mixedGen.generate(smallFarmer, 3L, 24);
        assertFalse(mixedOrders.isEmpty());
        assertEquals(Set.of("minecraft:bread"), itemsOf(mixedOrders));
        for (GeneratedOrder order : mixedOrders) {
            assertTrue(allItemsKnown(order, CATALOG));
        }

        // Empty catalog: nothing can be generated.
        VillageOrderGenerator emptyGen = new VillageOrderGenerator(S, FreightCatalog.builder(S).build());
        assertTrue(emptyGen.generate(farmer, 1L, 24).isEmpty());
    }

    @Test
    void orderValueAndLineCapsTrimOrSkipExpensiveLines() {
        // maxOrderValue 50: iron tools (sell 60..105) can no longer be ordered; cheap goods are trimmed to fit.
        FreightSettings caps = settingsWith(2000L, 50L, 8);
        FreightCatalog cappedCatalog = FreightCatalog.defaultCatalog(caps);
        VillageOrderGenerator cappedGen = new VillageOrderGenerator(caps, cappedCatalog);
        VillageEconomicProfile toolsmith = village("tools-village", 60, BiomeCategory.GENERIC, "north")
                .profession(VillageProfession.TOOLSMITH, 2).build();

        List<GeneratedOrder> orders = cappedGen.generate(toolsmith, 7L, 24);
        assertFalse(orders.isEmpty());
        for (GeneratedOrder order : orders) {
            assertOrderInvariants(order, cappedCatalog);
            assertTrue(order.goodsTotal() > 0L && order.goodsTotal() <= 50L, "total " + order.goodsTotal());
            assertFalse(order.itemIds().contains("minecraft:iron_axe"),
                    "iron axe sell price exceeds the order cap and must be skipped");
            assertFalse(order.itemIds().contains("minecraft:iron_pickaxe"));
        }
        // The toolsmith still buys iron ingots: the line quantity is trimmed to fit the 50 budget (2 x 24 = 48).
        boolean sawIronIngot = false;
        for (GeneratedOrder order : ofKind(orders, OrderKind.VILLAGE_PURCHASE)) {
            for (GeneratedLine line : order.lines()) {
                if (line.itemId().equals("minecraft:iron_ingot")) {
                    sawIronIngot = true;
                    // Untrimmed the roll would be 10..19 ingots (240..456); the 50 budget trims it to 1..2.
                    assertTrue(line.quantity() >= 1 && line.quantity() <= 2, "trimmed quantity " + line.quantity());
                    assertEquals(24L, line.unitPrice());
                    assertEquals(24L * line.quantity(), line.lineTotal());
                }
            }
        }
        assertTrue(sawIronIngot, "toolsmith should still buy affordable iron ingots");

        // orderMaxLines = 1 -> every draft has a single line.
        FreightSettings oneLine = settingsWith(2000L, 100_000L, 1);
        VillageOrderGenerator oneLineGen = new VillageOrderGenerator(oneLine, FreightCatalog.defaultCatalog(oneLine));
        VillageEconomicProfile farmer = village("farmer-village", 30, BiomeCategory.AGRICULTURAL, "north")
                .profession(VillageProfession.FARMER, 1).build();
        List<GeneratedOrder> singleLineOrders = oneLineGen.generate(farmer, 2L, 24);
        assertFalse(singleLineOrders.isEmpty());
        for (GeneratedOrder order : singleLineOrders) {
            assertEquals(1, order.lines().size());
        }

        // Zero order value cap: no order can be afforded.
        FreightSettings zeroCap = settingsWith(2000L, 0L, 8);
        VillageOrderGenerator zeroGen = new VillageOrderGenerator(zeroCap, FreightCatalog.defaultCatalog(zeroCap));
        assertTrue(zeroGen.generate(farmer, 2L, 24).isEmpty());
    }

    @Test
    void freightFareComesFromCalculatorOncePerOrder() {
        FreightFareCalculator calculator = FreightFareCalculator.withDefaults();
        long expectedFare = calculator.orderFare(1000, 2.0d);
        assertTrue(expectedFare > 0L);
        VillageOrderGenerator gen = VillageOrderGenerator.builder(S, CATALOG)
                .fares(calculator, 1000, 2.0d)
                .createdAt(500L)
                .build();
        VillageEconomicProfile farmer = village("farmer-village", 60, BiomeCategory.AGRICULTURAL, "north")
                .profession(VillageProfession.FARMER, 2).build();
        List<GeneratedOrder> orders = gen.generate(farmer, 13L, 24);
        Set<Long> fees = new HashSet<>();
        for (GeneratedOrder order : orders) {
            assertOrderInvariants(order, CATALOG);
            assertEquals(expectedFare, order.freightFee());
            assertEquals(500L, order.createdAtMillis());
            fees.add(order.freightFee());
        }
        assertEquals(Set.of(expectedFare), fees, "every order on the route carries the same per-order fare");

        GeneratedOrder purchase = ofKind(orders, OrderKind.VILLAGE_PURCHASE).get(0);
        FreightOrder converted = purchase.toFreightOrder("fare-order", S);
        assertEquals(expectedFare, converted.freightFee());
        assertEquals(500L, converted.createdAtMillis());

        // Without a fare calculator the fee is 0.
        for (GeneratedOrder order : GEN.generate(farmer, 13L, 24)) {
            assertEquals(0L, order.freightFee());
            assertEquals(0L, order.createdAtMillis());
        }
    }

    // ------------------------------------------------------------------ conversion to FreightOrder

    @Test
    void generatedOrdersConvertToTheCorrectFreightOrderDirections() {
        VillageOrderGenerator gen = VillageOrderGenerator.builder(S, CATALOG).createdAt(777L).build();
        VillageEconomicProfile farmer = village("farmer-village", 40, BiomeCategory.AGRICULTURAL, "north")
                .profession(VillageProfession.FARMER, 1).build();
        List<GeneratedOrder> orders = gen.generate(farmer, 21L, 24);
        GeneratedOrder supply = ofKind(orders, OrderKind.VILLAGE_SUPPLY).get(0);
        GeneratedOrder purchase = ofKind(orders, OrderKind.VILLAGE_PURCHASE).get(0);

        // --- village purchase: OPEN village demand, waits for an organization to lock it
        assertEquals(OrderKind.VILLAGE_PURCHASE, purchase.kind());
        assertTrue(purchase.buyerOptional().isPresent());
        assertTrue(purchase.sellerOptional().isEmpty());
        FreightOrder demand = purchase.toFreightOrder("order-purchase", S);
        assertEquals(OrderStatus.OPEN, demand.status());
        assertEquals(TradeEntityRef.village("farmer-village"), demand.buyer());
        assertTrue(demand.seller().isEmpty());
        assertTrue(demand.direction().isEmpty());
        assertEquals(OrderPaymentMode.CASH_ON_DELIVERY, demand.paymentMode());
        assertEquals(purchase.goodsTotal(), demand.goodsTotal());
        assertEquals(purchase.freightFee(), demand.freightFee());
        assertEquals(777L, demand.createdAtMillis());
        assertEquals(purchase.deliveryAddresses(), demand.deliveryAddresses());
        assertEquals(Set.of("north/farmer-village"), demand.deliveryAddresses());
        assertEquals(Set.of("north"), demand.tenderMarkets());
        assertEquals(purchase.lines().size(), demand.lines().size());
        for (int i = 0; i < purchase.lines().size(); i++) {
            assertEquals(purchase.lines().get(i).itemId(), demand.lines().get(i).itemId());
            assertEquals(purchase.lines().get(i).quantity(), demand.lines().get(i).required());
            assertEquals(0, demand.lines().get(i).delivered());
        }
        assertTrue(demand.lockOrganization("org-gold", Map.of("boss", 10_000)));
        assertEquals(OrderStatus.LOCKED, demand.status());
        assertEquals(TradeDirection.ORGANIZATION_TO_VILLAGE, demand.direction().orElseThrow());
        // Extra organization arguments are ignored for non-supply drafts.
        assertEquals(OrderStatus.OPEN, purchase.toFreightOrder("order-purchase-2",
                TradeEntityRef.organization("ignored"), Set.of("x/y"), S).status());

        // --- village supply: buyer organization must be supplied when posting (prepaid, closes on ship)
        assertEquals(OrderKind.VILLAGE_SUPPLY, supply.kind());
        assertTrue(supply.buyerOptional().isEmpty());
        assertTrue(supply.sellerOptional().isPresent());
        IllegalStateException noBuyer = assertThrows(IllegalStateException.class,
                () -> supply.toFreightOrder("order-supply", S));
        assertTrue(noBuyer.getMessage().contains("buying organization"));
        assertThrows(IllegalArgumentException.class,
                () -> supply.toFreightOrder("order-supply", null, Set.of("north/org-box"), S));
        assertThrows(IllegalArgumentException.class,
                () -> supply.toFreightOrder("order-supply", TradeEntityRef.village("not-an-org"), Set.of("north/org-box"), S));
        assertThrows(IllegalArgumentException.class,
                () -> supply.toFreightOrder("order-supply", TradeEntityRef.organization("org-gold"), Set.of(), S));

        TradeEntityRef buyerOrg = TradeEntityRef.organization("org-gold");
        FreightOrder supplyOrder = supply.toFreightOrder("order-supply", buyerOrg, Set.of("north/org-box"), S);
        assertEquals(OrderStatus.LOCKED, supplyOrder.status());
        assertEquals(TradeDirection.VILLAGE_TO_ORGANIZATION, supplyOrder.direction().orElseThrow());
        assertEquals(OrderPaymentMode.PREPAID, supplyOrder.paymentMode());
        assertEquals(buyerOrg, supplyOrder.buyer());
        assertEquals(TradeEntityRef.village("farmer-village"), supplyOrder.seller().orElseThrow());
        // NOTE: the existing FreightOrder.organizationPurchaseFromVillage factory does not populate
        // lockedOrganizationId (only organization-to-organization does); the order is LOCKED with seller = org.
        assertEquals(TradeDirection.VILLAGE_TO_ORGANIZATION, supplyOrder.direction().orElseThrow());
        assertEquals(supply.goodsTotal(), supplyOrder.goodsTotal());
        assertEquals(777L, supplyOrder.createdAtMillis());
        assertEquals(Set.of("north/org-box"), supplyOrder.deliveryAddresses());
        assertEquals(Set.of("north"), supplyOrder.tenderMarkets());
        assertEquals(supply.lines().size(), supplyOrder.lines().size());
        assertTrue(supplyOrder.closeOnShipment(900L));
        assertEquals(OrderStatus.COMPLETED, supplyOrder.status());
    }

    // ------------------------------------------------------------------ village -> village

    private static VillageEconomicProfile sellerVillage() {
        return village("seller-village", 60, BiomeCategory.AGRICULTURAL, "north", "east")
                .profession(VillageProfession.FARMER, 2)
                .build();
    }

    private static VillageEconomicProfile buyerVillage() {
        return village("buyer-village", 60, BiomeCategory.MOUNTAIN_STONE, "north", "south").build();
    }

    @Test
    void villageToVillageMatchesSellerSupplyWithBuyerDemand() {
        VillageEconomicProfile seller = sellerVillage();
        VillageEconomicProfile buyer = buyerVillage();
        List<GeneratedOrder> orders = GEN.generateVillageToVillage(seller, buyer, 7L, 24);

        // Seller sells {farmer produce + agricultural produce}; buyer (mountain, no professions) wants
        // bread/cooked_mutton/iron_pickaxe/iron_axe/cooked_beef/apple after removing what mountain sells
        // (oak_log, coal, stone...). The common items are bread and apple.
        assertEquals(3, orders.size(), "1 + min(60,60)/24 = 3 village-to-village orders");
        Set<String> loadedIds = new HashSet<>();
        long expectedBreadSell = CATALOG.sellUnitPrice("minecraft:bread");
        long expectedAppleSell = CATALOG.sellUnitPrice("minecraft:apple");
        int ordersWithBread = 0;
        int ordersWithApple = 0;
        for (GeneratedOrder order : orders) {
            assertEquals(OrderKind.VILLAGE_TO_VILLAGE, order.kind());
            assertEquals(TradeEntityRef.village("buyer-village"), order.buyer());
            assertEquals(TradeEntityRef.village("seller-village"), order.seller());
            assertEquals(Set.of("north"), order.tenderMarkets(), "only shared markets are tendered");
            assertEquals(Set.of("north/buyer-village", "south/buyer-village"), order.deliveryAddresses(),
                    "delivery goes to the destination village's receiving-box addresses");
            assertTrue(Set.of("minecraft:bread", "minecraft:apple").containsAll(order.itemIds()),
                    "only items the seller produces and the buyer demands may be shipped: " + order.itemIds());
            for (GeneratedLine line : order.lines()) {
                assertEquals(CATALOG.sellUnitPrice(line.itemId()), line.unitPrice(),
                        "the origin village charges its sell price");
                if (line.itemId().equals("minecraft:bread")) {
                    assertEquals(expectedBreadSell, line.unitPrice());
                } else if (line.itemId().equals("minecraft:apple")) {
                    assertEquals(expectedAppleSell, line.unitPrice());
                }
            }
            if (order.itemIds().contains("minecraft:bread")) {
                ordersWithBread++;
            }
            if (order.itemIds().contains("minecraft:apple")) {
                ordersWithApple++;
            }
            assertTrue(order.templateId().startsWith("v2v:"));
            assertOrderInvariants(order, CATALOG);
            assertTrue(loadedIds.add(order.draftId()));
        }
        // Farmer pool (weight 2) is drawn twice with [bread, apple]; agricultural pool (weight 1) only has apple.
        assertEquals(2, ordersWithBread, "two farmer-pool orders carry bread");
        assertEquals(3, ordersWithApple, "apple is supplied by both pools");

        // Convert the first draft to a LOCKED virtual village-to-village FreightOrder.
        FreightOrder freight = orders.get(0).toFreightOrder("order-v2v-1", S);
        assertEquals(OrderStatus.LOCKED, freight.status());
        assertEquals(TradeDirection.VILLAGE_TO_VILLAGE, freight.direction().orElseThrow());
        assertEquals(OrderPaymentMode.CASH_ON_DELIVERY, freight.paymentMode());
        assertEquals(TradeEntityRef.village("buyer-village"), freight.buyer());
        assertEquals(TradeEntityRef.village("seller-village"), freight.seller().orElseThrow());
        assertEquals(orders.get(0).goodsTotal(), freight.goodsTotal());
        assertEquals(Set.of("north"), freight.tenderMarkets());
        assertTrue(freight.applyVirtualDelivery("pkg-virtual-1", 10L).completed());
        assertEquals(OrderStatus.COMPLETED, freight.status());
    }

    @Test
    void villageToVillageRequiresSharedMarketActivePartiesAndMatchingGoods() {
        VillageEconomicProfile seller = sellerVillage();
        VillageEconomicProfile buyer = buyerVillage();

        // No shared market -> nothing.
        VillageEconomicProfile farBuyer = village("far-buyer", 60, BiomeCategory.MOUNTAIN_STONE, "south")
                .build();
        assertTrue(GEN.generateVillageToVillage(seller, farBuyer, 1L, 24).isEmpty());
        // Same village -> nothing.
        assertTrue(GEN.generateVillageToVillage(seller, seller, 1L, 24).isEmpty());
        // Inactive buyer (no receiving box) -> nothing.
        VillageEconomicProfile boxlessBuyer = village("boxless", 60, BiomeCategory.MOUNTAIN_STONE, "north")
                .hasValidReceivingBox(false).build();
        assertTrue(GEN.generateVillageToVillage(seller, boxlessBuyer, 1L, 24).isEmpty());
        // Buyer that produces everything the seller offers -> no matching goods.
        VillageEconomicProfile identical = village("twin-village", 60, BiomeCategory.AGRICULTURAL, "north")
                .profession(VillageProfession.FARMER, 2).build();
        assertTrue(GEN.generateVillageToVillage(seller, identical, 1L, 24).isEmpty());
        // Buyer with no demand pool matching the seller's supply (ocean village sells fish, wants tools/wood/food).
        VillageEconomicProfile fishSeller = village("fish-village", 60, BiomeCategory.OCEAN_BEACH, "north").build();
        // Ocean seller supply {cod, salmon, tropical_fish, pufferfish, ink_sac} vs mountain buyer demand -> none.
        assertTrue(GEN.generateVillageToVillage(fishSeller, buyer, 1L, 24).isEmpty());
        // But an ocean seller can supply a buyer that demands ink? nothing demands ink_sac by default,
        // so use a custom provider instead to prove matching works for fish.
        OrderTemplateProvider fishBuyerDemand = new OrderTemplateProvider() {
            @Override
            public List<TradeTemplate> supplyTemplates(VillageEconomicProfile profile) {
                return DefaultOrderTemplates.INSTANCE.supplyTemplates(profile);
            }

            @Override
            public List<TradeTemplate> demandTemplates(VillageEconomicProfile profile) {
                return List.of(new TradeTemplate("custom:fish-demand", OrderKind.VILLAGE_PURCHASE,
                        null, null, true, 1, List.of(TemplateEntry.of("minecraft:salmon", 2, 4))));
            }
        };
        VillageOrderGenerator customGen = VillageOrderGenerator.builder(S, CATALOG)
                .templates(fishBuyerDemand).build();
        List<GeneratedOrder> fishOrders = customGen.generateVillageToVillage(fishSeller, buyer, 4L, 24);
        assertFalse(fishOrders.isEmpty());
        for (GeneratedOrder order : fishOrders) {
            assertEquals(List.of("minecraft:salmon"), order.itemIds());
            assertEquals(OrderKind.VILLAGE_TO_VILLAGE, order.kind());
            assertOrderInvariants(order, CATALOG);
        }
        // Zero / negative maxOrders -> nothing.
        assertTrue(GEN.generateVillageToVillage(seller, buyer, 1L, 0).isEmpty());
        assertTrue(GEN.generateVillageToVillage(seller, buyer, 1L, -1).isEmpty());
    }

    @Test
    void generateWithPeersAddsVillageToVillageOrdersWithinTheOrderCap() {
        VillageEconomicProfile seller = sellerVillage();
        VillageEconomicProfile buyer = buyerVillage();

        List<GeneratedOrder> single = GEN.generate(seller, 7L, 24);
        assertEquals(single, GEN.generate(seller, List.of(), 7L, 24),
                "no peers behaves exactly like single-village generation");
        assertEquals(single, GEN.generate(seller, null, 7L, 24));

        List<GeneratedOrder> withPeers = GEN.generate(seller, List.of(buyer, seller), 7L, 24);
        Set<OrderKind> kinds = new HashSet<>();
        Set<String> draftIds = new HashSet<>();
        for (GeneratedOrder order : withPeers) {
            kinds.add(order.kind());
            assertTrue(draftIds.add(order.draftId()), "draft ids must be unique across kinds");
            assertOrderInvariants(order, CATALOG);
        }
        assertEquals(Set.of(OrderKind.VILLAGE_SUPPLY, OrderKind.VILLAGE_PURCHASE,
                OrderKind.VILLAGE_TO_VILLAGE), kinds);
        assertTrue(withPeers.size() <= 24);
        assertFalse(ofKind(withPeers, OrderKind.VILLAGE_TO_VILLAGE).isEmpty());

        // Tight cap: orders still never exceed maxOrders, and a reserve keeps room for village-to-village.
        List<GeneratedOrder> tight = GEN.generate(seller, List.of(buyer), 7L, 3);
        assertEquals(3, tight.size());
        assertFalse(ofKind(tight, OrderKind.VILLAGE_TO_VILLAGE).isEmpty());
        for (GeneratedOrder order : tight) {
            assertOrderInvariants(order, CATALOG);
        }
        // Inactive peers are ignored.
        VillageEconomicProfile inactivePeer = village("dead-village", 60, BiomeCategory.MOUNTAIN_STONE)
                .hasValidReceivingBox(false).build();
        assertEquals(single, GEN.generate(seller, List.of(inactivePeer), 7L, 24));
    }

    // ------------------------------------------------------------------ custom provider / templates

    @Test
    void customTemplateProviderAndCatalogDriveGeneration() {
        FreightCatalog customCatalog = FreightCatalog.defaultBuilder(S)
                .add("mymod:relic", ItemTier.EPIC, ItemCategory.RAW_MATERIAL, 100L)
                .build();
        OrderTemplateProvider provider = new OrderTemplateProvider() {
            @Override
            public List<TradeTemplate> supplyTemplates(VillageEconomicProfile profile) {
                return List.of(new TradeTemplate("mymod:relic-supply", OrderKind.VILLAGE_SUPPLY,
                        VillageProfession.FARMER, null, false, 1,
                        List.of(TemplateEntry.of("mymod:relic", 2, 3),
                                TemplateEntry.of("mymod:missing", 1, 1))));
            }

            @Override
            public List<TradeTemplate> demandTemplates(VillageEconomicProfile profile) {
                return List.of(new TradeTemplate("mymod:bread-demand", OrderKind.VILLAGE_PURCHASE,
                        VillageProfession.FARMER, null, false, 1,
                        List.of(TemplateEntry.of("minecraft:bread", 3, 5))));
            }
        };
        VillageOrderGenerator gen = VillageOrderGenerator.builder(S, customCatalog)
                .templates(provider)
                .addresses(village -> Set.of("custom/" + village.villageId()))
                .build();
        VillageEconomicProfile profile = village("custom-village", 12, BiomeCategory.GENERIC, "north")
                .profession(VillageProfession.FARMER, 1).build();
        List<GeneratedOrder> orders = gen.generate(profile, 3L, 24);
        // 2 + 12/12 + 1 = 4 orders: 2 supply + 2 demand.
        assertEquals(4, orders.size());
        List<GeneratedOrder> supply = ofKind(orders, OrderKind.VILLAGE_SUPPLY);
        List<GeneratedOrder> purchase = ofKind(orders, OrderKind.VILLAGE_PURCHASE);
        assertEquals(2, supply.size());
        assertEquals(2, purchase.size());
        // EPIC base 100 -> raw 400, sell = 400 * 1.15 = 460.
        long relicSell = customCatalog.sellUnitPrice("mymod:relic");
        assertEquals(460L, relicSell);
        for (GeneratedOrder order : supply) {
            assertEquals(List.of("mymod:relic"), order.itemIds());
            assertEquals(relicSell, order.lines().get(0).unitPrice());
            assertEquals("mymod:relic-supply", order.templateId());
            assertEquals(VillageProfession.FARMER, order.profession());
            assertOrderInvariants(order, customCatalog);
        }
        for (GeneratedOrder order : purchase) {
            assertEquals(List.of("minecraft:bread"), order.itemIds());
            assertEquals(Set.of("custom/custom-village"), order.deliveryAddresses());
            assertEquals(customCatalog.buyUnitPrice("minecraft:bread"), order.lines().get(0).unitPrice());
            assertOrderInvariants(order, customCatalog);
        }
        // The vendor's profession template is ignored for a village without that profession,
        // and a template scoped to another biome is ignored as well.
        VillageEconomicProfile noFarmer = village("no-farmer", 12, BiomeCategory.GENERIC, "north").build();
        assertTrue(gen.generate(noFarmer, 3L, 24).isEmpty());
    }

    private static boolean allItemsKnown(GeneratedOrder order, FreightCatalog catalog) {
        for (GeneratedLine line : order.lines()) {
            if (!catalog.contains(line.itemId())) {
                return false;
            }
        }
        return true;
    }

    private static Set<String> intersect(Set<String> a, Set<String> b) {
        Set<String> out = new LinkedHashSet<>(a);
        out.retainAll(b);
        return out;
    }
}
