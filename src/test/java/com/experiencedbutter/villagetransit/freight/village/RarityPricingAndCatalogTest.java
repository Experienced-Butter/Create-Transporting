package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.OrderLine;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RarityPricingAndCatalogTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;

    private static FreightSettings withCaps(long maxUnitPrice, long maxOrderValue) {
        FreightSettings d = FreightSettings.DEFAULTS;
        return new FreightSettings(d.nameCooldownMillis(), d.packageTimeoutMillis(), d.addressQuarantineMillis(),
                d.orderCycleTicks(), d.villageOutboundQueueLimit(), d.villageVillageAutoReissueLimit(),
                d.carrierPenaltyFreightMultiplier(), d.structureDriverPenaltyShare(), d.orderMaxLines(),
                maxUnitPrice, maxOrderValue, d.passengerBasicMultiplier(), d.passengerQualityMultiplier(),
                d.passengerTopMultiplier(), d.topCateringMinExpectedMeals(), d.topCateringMinCoverage(),
                d.topCateringMinTopRatio());
    }

    @Test
    void rarityTierAndCategoryOrderingIncreaseUnitPrice() {
        RarityPricing pricing = RarityPricing.fromSettings(S);
        long common = pricing.baseUnitValue(ItemValueSpec.of("x:c", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 100));
        long uncommon = pricing.baseUnitValue(ItemValueSpec.of("x:u", ItemTier.UNCOMMON, ItemCategory.RAW_MATERIAL, 100));
        long rare = pricing.baseUnitValue(ItemValueSpec.of("x:r", ItemTier.RARE, ItemCategory.RAW_MATERIAL, 100));
        long epic = pricing.baseUnitValue(ItemValueSpec.of("x:e", ItemTier.EPIC, ItemCategory.RAW_MATERIAL, 100));
        assertTrue(common < uncommon && uncommon < rare && rare < epic,
                "tiers must be strictly ordered: " + common + "," + uncommon + "," + rare + "," + epic);

        long raw = pricing.baseUnitValue(ItemValueSpec.of("x:raw", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 100));
        long produce = pricing.baseUnitValue(ItemValueSpec.of("x:produce", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 100));
        long fuel = pricing.baseUnitValue(ItemValueSpec.of("x:fuel", ItemTier.COMMON, ItemCategory.FUEL, 100));
        long food = pricing.baseUnitValue(ItemValueSpec.of("x:food", ItemTier.COMMON, ItemCategory.FOOD, 100));
        long processed = pricing.baseUnitValue(ItemValueSpec.of("x:proc", ItemTier.COMMON, ItemCategory.PROCESSED, 100));
        long tool = pricing.baseUnitValue(ItemValueSpec.of("x:tool", ItemTier.COMMON, ItemCategory.TOOL, 100));
        assertEquals(raw, produce);
        assertTrue(raw < fuel && fuel < food && food < processed && processed < tool,
                "category multipliers must be ordered raw<=produce<fuel<food<processed<tool");
    }

    @Test
    void toolProcessingPremiumSeparatesToolsFromRawMaterials() {
        ItemValueSpec raw = ItemValueSpec.of("x:raw", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 100);
        ItemValueSpec tool = ItemValueSpec.of("x:tool", ItemTier.COMMON, ItemCategory.TOOL, 100);

        RarityPricing withPremium = RarityPricing.fromSettings(S);
        assertTrue(withPremium.baseUnitValue(tool) > withPremium.baseUnitValue(raw));
        assertTrue(withPremium.sellUnitPrice(tool) > withPremium.sellUnitPrice(raw));
        assertTrue(withPremium.buyUnitPrice(tool) > withPremium.buyUnitPrice(raw));

        // Neutralise category multiplier and tool premium (1.0 disables it): both must price identically.
        RarityPricing.Config flat = RarityPricing.Config.defaults(S)
                .withCategoryMultiplier(ItemCategory.TOOL, 1.0d)
                .withToolPremium(1.0d);
        RarityPricing noPremium = new RarityPricing(flat);
        assertEquals(noPremium.baseUnitValue(raw), noPremium.baseUnitValue(tool));
        assertEquals(noPremium.sellUnitPrice(raw), noPremium.sellUnitPrice(tool));

        // Turning the tool premium on again re-creates the gap.
        RarityPricing premiumOnly = new RarityPricing(flat.withToolPremium(1.5d));
        assertTrue(premiumOnly.baseUnitValue(tool) > premiumOnly.baseUnitValue(raw));
        assertEquals(Math.round(100 * 1.0 * 1.0 * 1.5), premiumOnly.baseUnitValue(tool));
    }

    @Test
    void sellPriceIsNeverBelowBuyPriceAndCapsHoldForEveryCatalogItem() {
        FreightCatalog catalog = FreightCatalog.defaultCatalog(S);
        assertTrue(catalog.size() > 80);
        for (ItemValueSpec spec : catalog.specs()) {
            long buy = catalog.buyUnitPrice(spec.itemId());
            long sell = catalog.sellUnitPrice(spec.itemId());
            long unit = catalog.unitPrice(spec.itemId());
            assertTrue(buy > 0, spec.itemId() + " buy price must be positive");
            assertTrue(sell >= buy, spec.itemId() + " sell " + sell + " < buy " + buy);
            assertTrue(unit <= S.maxUnitPrice(), spec.itemId() + " unit price over cap");
            assertTrue(sell <= S.maxUnitPrice(), spec.itemId() + " sell price over cap");
            assertTrue(buy <= S.maxUnitPrice(), spec.itemId() + " buy price over cap");
            assertEquals(catalog.pricing().baseUnitValue(spec), unit);
        }

        // Very small unit cap: every price is capped and sell >= buy still holds.
        FreightSettings tiny = withCaps(5L, 1_000L);
        FreightCatalog capped = FreightCatalog.defaultCatalog(tiny);
        boolean anyCapped = false;
        for (ItemValueSpec spec : capped.specs()) {
            long buy = capped.buyUnitPrice(spec.itemId());
            long sell = capped.sellUnitPrice(spec.itemId());
            long unit = capped.unitPrice(spec.itemId());
            assertTrue(buy >= 1L && buy <= 5L, spec.itemId() + " buy " + buy);
            assertTrue(sell >= buy && sell <= 5L, spec.itemId() + " sell " + sell);
            assertTrue(unit >= 1L && unit <= 5L, spec.itemId() + " unit " + unit);
            anyCapped = true;
        }
        assertTrue(anyCapped);
        assertEquals(5L, capped.unitPrice("minecraft:diamond"), "raw value above the cap is clamped");
    }

    @Test
    void unitAndOrderValueAreCappedBySettings() {
        FreightSettings caps = withCaps(10L, 50L);
        FreightCatalog catalog = FreightCatalog.defaultCatalog(caps);
        assertEquals(10L, catalog.unitPrice("minecraft:diamond"));
        assertEquals(10L, catalog.sellUnitPrice("minecraft:diamond"));
        assertTrue(catalog.buyUnitPrice("minecraft:diamond") <= 10L);

        // bread sell = 6 * 1.15 = 6.9 -> 7; iron_ingot sell = 18*1.6*1.15 = 33.12 -> capped 10
        List<OrderLine> small = List.of(OrderLine.of("minecraft:bread", 2));
        assertEquals(2L * catalog.sellUnitPrice("minecraft:bread"), catalog.orderValue(small, PricingSide.VILLAGE_SELLS));
        assertTrue(catalog.orderValue(small, PricingSide.VILLAGE_SELLS) < 50L);

        List<OrderLine> big = List.of(OrderLine.of("minecraft:bread", 30),
                OrderLine.of("minecraft:iron_ingot", 20),
                OrderLine.of("minecraft:diamond", 5));
        assertEquals(50L, catalog.orderValue(big, PricingSide.VILLAGE_SELLS));
        assertEquals(50L, catalog.orderValue(big, PricingSide.VILLAGE_BUYS));
        assertEquals(50L, catalog.orderValue(big), "reference order value is capped too");
        assertEquals(50L, catalog.capOrderValue(999L));
        assertEquals(0L, catalog.capOrderValue(-5L));

        // Zero caps disable prices and order value.
        FreightCatalog zero = FreightCatalog.defaultCatalog(withCaps(0L, 0L));
        assertEquals(0L, zero.unitPrice("minecraft:diamond"));
        assertEquals(0L, zero.sellUnitPrice("minecraft:diamond"));
        assertEquals(0L, zero.buyUnitPrice("minecraft:diamond"));
        assertEquals(0L, zero.orderValue(big, PricingSide.VILLAGE_SELLS));
    }

    @Test
    void orderValueUsesRequestedSideAndIgnoresUnknownItems() {
        FreightCatalog catalog = FreightCatalog.defaultCatalog(S);
        long breadBuy = catalog.buyUnitPrice("minecraft:bread");
        long breadSell = catalog.sellUnitPrice("minecraft:bread");
        assertTrue(breadSell > breadBuy);

        List<OrderLine> lines = List.of(OrderLine.of("minecraft:bread", 10));
        assertEquals(breadBuy * 10L, catalog.orderValue(lines, PricingSide.VILLAGE_BUYS));
        assertEquals(breadSell * 10L, catalog.orderValue(lines, PricingSide.VILLAGE_SELLS));
        assertEquals(catalog.unitPrice("minecraft:bread") * 10L, catalog.orderValue(lines),
                "reference order value uses the capped reference unit price");

        List<OrderLine> mixed = List.of(OrderLine.of("minecraft:bread", 10),
                OrderLine.of("mymod:unobtainium", 99));
        assertEquals(breadSell * 10L, catalog.orderValue(mixed, PricingSide.VILLAGE_SELLS));
        assertEquals(0L, catalog.orderValue(List.of(OrderLine.of("mymod:unobtainium", 3)),
                PricingSide.VILLAGE_BUYS));
        assertEquals(0L, catalog.orderValue(List.of(), PricingSide.VILLAGE_BUYS));
    }

    @Test
    void unknownItemsAreEmptyAndWorthless() {
        FreightCatalog catalog = FreightCatalog.defaultCatalog(S);
        assertTrue(catalog.spec("minecraft:not_a_real_item").isEmpty());
        assertTrue(catalog.spec("").isEmpty());
        assertFalse(catalog.spec(null).isPresent());
        assertFalse(catalog.contains("mymod:unobtainium"));
        assertEquals(0L, catalog.unitPrice("mymod:unobtainium"));
        assertEquals(0L, catalog.unitPrice("mymod:unobtainium", PricingSide.VILLAGE_SELLS));
        assertEquals(0L, catalog.buyUnitPrice("mymod:unobtainium"));
        assertEquals(0L, catalog.sellUnitPrice("mymod:unobtainium"));
        // Known ids are trimmed / case-insensitive.
        assertTrue(catalog.spec("  MINECRAFT:Bread ").isPresent());
        assertEquals(catalog.sellUnitPrice("minecraft:bread"), catalog.sellUnitPrice("  MINECRAFT:Bread "));
    }

    @Test
    void pricingConfigIsValidatedAndMutableThroughWithHelpers() {
        RarityPricing.Config base = RarityPricing.Config.defaults(S);
        assertThrows(IllegalArgumentException.class, () -> base.withFactors(1.2d, 1.0d),
                "sell factor below buy factor would allow arbitrage");
        assertThrows(IllegalArgumentException.class, () -> base.withToolPremium(-0.1d));
        assertThrows(IllegalArgumentException.class, () -> base.withToolPremium(0.5d),
                "a tool premium below 1.0 would make tools cheaper than raw materials");
        assertThrows(IllegalArgumentException.class, () -> base.withToolPremium(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> base.withTierMultiplier(ItemTier.RARE, -1.0d));
        assertThrows(IllegalArgumentException.class, () -> base.withCaps(-1L, 100L));
        assertThrows(IllegalArgumentException.class, () -> base.withCaps(100L, -1L));

        RarityPricing.Config custom = base.withTierMultiplier(ItemTier.COMMON, 2.0d);
        assertEquals(2.0d, custom.tierMultiplier(ItemTier.COMMON));
        assertEquals(base.tierMultiplier(ItemTier.UNCOMMON), custom.tierMultiplier(ItemTier.UNCOMMON));
        // Missing map entries fall back to enum defaults.
        RarityPricing.Config sparse = new RarityPricing.Config(Map.of(), Map.of(), 1.0d, 1.0d, 1.0d, 100L, 100L);
        assertEquals(ItemTier.EPIC.defaultMultiplier(), sparse.tierMultiplier(ItemTier.EPIC));
        assertEquals(ItemCategory.TOOL.defaultMultiplier(), sparse.categoryMultiplier(ItemCategory.TOOL));
    }

    @Test
    void catalogBuilderSupportsCustomAndModdedSpecs() {
        FreightCatalog custom = FreightCatalog.builder(S)
                .pricingConfig(RarityPricing.Config.defaults(S).withFactors(1.0d, 1.3d))
                .add("mymod:relic", ItemTier.EPIC, ItemCategory.OTHER, 100L)
                .build();
        assertEquals(1, custom.size());
        assertTrue(custom.contains("mymod:relic"));
        assertTrue(custom.spec("minecraft:bread").isEmpty());
        // 100 * 4.0 (EPIC) * 1.2 (OTHER) = 480; sell = 480 * 1.3 = 624
        assertEquals(480L, custom.unitPrice("mymod:relic"));
        assertEquals(624L, custom.sellUnitPrice("mymod:relic"));
        assertEquals(480L, custom.buyUnitPrice("mymod:relic"));

        FreightCatalog extended = FreightCatalog.defaultBuilder(S)
                .add("mymod:relic", ItemTier.RARE, ItemCategory.TOOL, 50L)
                .build();
        assertTrue(extended.contains("minecraft:bread"));
        assertTrue(extended.contains("mymod:relic"));
        assertEquals(FreightCatalog.defaultCatalog(S).size() + 1, extended.size());
    }
}
