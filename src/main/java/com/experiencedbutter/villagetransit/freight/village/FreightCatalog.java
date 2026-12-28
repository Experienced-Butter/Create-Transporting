package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.OrderLine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Item value catalog used by the village order generator (v0.4-RULES 5.5).
 *
 * <p>Maps item ids to {@link ItemValueSpec} entries and exposes the derived,
 * capped prices. Items that are not in the catalog are "unknown": they never
 * enter the order pool, {@link #spec(String)} returns empty, every unit price
 * query returns {@code 0}, and {@link #orderValue} ignores them.</p>
 *
 * <p>Price caps come from {@link FreightSettings#maxUnitPrice()} and
 * {@link FreightSettings#maxOrderValue()}; tier/category multipliers and the
 * tool processing premium are configurable through
 * {@link RarityPricing.Config} (see {@link Builder#pricingConfig}).</p>
 *
 * <p>Modded items are intentionally not guessed from registry tags here (this
 * package has no Minecraft dependency): the integration layer classifies a
 * modded item (optionally via {@code c:} common tags) and adds an
 * {@link ItemValueSpec} with {@code FreightCatalog.defaultBuilder(settings)},
 * after which the standard templates that mention that item id pick it up.</p>
 */
public final class FreightCatalog {

    private static final List<ItemValueSpec> DEFAULT_SPECS = buildDefaultSpecs();

    private final FreightSettings settings;
    private final RarityPricing pricing;
    private final Map<String, ItemValueSpec> specs;

    private FreightCatalog(FreightSettings settings, RarityPricing pricing, Map<String, ItemValueSpec> specs) {
        this.settings = settings;
        this.pricing = pricing;
        this.specs = Collections.unmodifiableMap(new LinkedHashMap<>(specs));
    }

    /** Empty catalog builder using default pricing config derived from {@code settings}. */
    public static Builder builder(FreightSettings settings) {
        return new Builder(settings, null);
    }

    /** Builder preloaded with the built-in vanilla item specs (for adding modded items). */
    public static Builder defaultBuilder(FreightSettings settings) {
        Builder builder = new Builder(settings, RarityPricing.Config.defaults(settings));
        builder.addAll(DEFAULT_SPECS);
        return builder;
    }

    /** Catalog with the built-in vanilla item specs and default pricing. */
    public static FreightCatalog defaultCatalog(FreightSettings settings) {
        return defaultBuilder(settings).build();
    }

    /** Built-in vanilla item specs, in declaration order. Immutable. */
    public static List<ItemValueSpec> defaultSpecs() {
        return DEFAULT_SPECS;
    }

    public FreightSettings settings() {
        return settings;
    }

    public RarityPricing pricing() {
        return pricing;
    }

    /** Looks up an item spec; unknown / blank / {@code null} returns empty. */
    public Optional<ItemValueSpec> spec(String itemId) {
        return Optional.ofNullable(lookup(itemId));
    }

    private ItemValueSpec lookup(String itemId) {
        if (itemId == null) {
            return null;
        }
        ItemValueSpec direct = specs.get(itemId);
        if (direct != null || itemId.isBlank()) {
            return direct;
        }
        return specs.get(itemId.trim().toLowerCase(Locale.ROOT));
    }

    public boolean contains(String itemId) {
        return lookup(itemId) != null;
    }

    public Collection<ItemValueSpec> specs() {
        return specs.values();
    }

    public int size() {
        return specs.size();
    }

    /** Reference unit price (capped at {@code maxUnitPrice}); {@code 0} for unknown items. */
    public long unitPrice(String itemId) {
        ItemValueSpec spec = lookup(itemId);
        return spec == null ? 0L : pricing.baseUnitValue(spec);
    }

    /** Unit price for the given counter side (capped); {@code 0} for unknown items. */
    public long unitPrice(String itemId, PricingSide side) {
        Objects.requireNonNull(side, "side");
        ItemValueSpec spec = lookup(itemId);
        return spec == null ? 0L : pricing.unitPrice(spec, side);
    }

    /** Village procurement price (收购价); {@code 0} for unknown items. */
    public long buyUnitPrice(String itemId) {
        return unitPrice(itemId, PricingSide.VILLAGE_BUYS);
    }

    /** Village sale price (卖价); {@code 0} for unknown items. */
    public long sellUnitPrice(String itemId) {
        return unitPrice(itemId, PricingSide.VILLAGE_SELLS);
    }

    /**
     * Reference order value: lines valued at {@link #unitPrice(String)} (the
     * capped reference unit price), capped at {@code settings.maxOrderValue()}.
     * Unknown items contribute 0.
     */
    public long orderValue(List<OrderLine> lines) {
        return pricing.orderValue(lines == null ? List.of() : lines, this::spec);
    }

    /**
     * Total value of the given order lines for one pricing side, capped at
     * {@code settings.maxOrderValue()}. Unknown items contribute 0.
     */
    public long orderValue(List<OrderLine> lines, PricingSide side) {
        Objects.requireNonNull(side, "side");
        return pricing.orderValue(lines == null ? List.of() : lines, this::spec, side);
    }

    /** Clamps an already computed amount into {@code [0, maxOrderValue]}. */
    public long capOrderValue(long rawValue) {
        return pricing.capOrderValue(rawValue);
    }

    /** Builder for custom catalogs. {@link #add} replaces an existing entry with the same item id. */
    public static final class Builder {
        private final FreightSettings settings;
        private RarityPricing.Config pricingConfig;
        private final Map<String, ItemValueSpec> specs = new LinkedHashMap<>();

        private Builder(FreightSettings settings, RarityPricing.Config pricingConfig) {
            this.settings = Objects.requireNonNull(settings, "settings");
            this.pricingConfig = pricingConfig;
        }

        /** Replaces the pricing configuration (defaults to {@link RarityPricing.Config#defaults}). */
        public Builder pricingConfig(RarityPricing.Config pricingConfig) {
            this.pricingConfig = Objects.requireNonNull(pricingConfig, "pricingConfig");
            return this;
        }

        public Builder add(ItemValueSpec spec) {
            Objects.requireNonNull(spec, "spec");
            specs.put(spec.itemId(), spec);
            return this;
        }

        public Builder add(String itemId, ItemTier tier, ItemCategory category, long baseUnitPrice) {
            return add(new ItemValueSpec(itemId, tier, category, baseUnitPrice));
        }

        public Builder addAll(Collection<ItemValueSpec> more) {
            Objects.requireNonNull(more, "more");
            for (ItemValueSpec spec : more) {
                add(spec);
            }
            return this;
        }

        public FreightCatalog build() {
            RarityPricing.Config config = pricingConfig != null
                    ? pricingConfig
                    : RarityPricing.Config.defaults(settings);
            return new FreightCatalog(settings, new RarityPricing(config), specs);
        }
    }

    // ------------------------------------------------------------------ built-in vanilla specs

    private static List<ItemValueSpec> buildDefaultSpecs() {
        List<ItemValueSpec> list = new ArrayList<>();
        // --- village produce / crops / wool / fish / saplings
        add(list, "minecraft:wheat", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 4);
        add(list, "minecraft:wheat_seeds", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 2);
        add(list, "minecraft:potato", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 3);
        add(list, "minecraft:carrot", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 3);
        add(list, "minecraft:beetroot", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 3);
        add(list, "minecraft:pumpkin", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 4);
        add(list, "minecraft:sugar_cane", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 3);
        add(list, "minecraft:cactus", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 3);
        add(list, "minecraft:sweet_berries", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 3);
        add(list, "minecraft:glow_berries", ItemTier.UNCOMMON, ItemCategory.VILLAGE_PRODUCE, 5);
        add(list, "minecraft:egg", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 3);
        add(list, "minecraft:oak_sapling", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 2);
        add(list, "minecraft:spruce_sapling", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 2);
        add(list, "minecraft:white_wool", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 4);
        add(list, "minecraft:black_wool", ItemTier.COMMON, ItemCategory.VILLAGE_PRODUCE, 5);
        add(list, "minecraft:red_wool", ItemTier.UNCOMMON, ItemCategory.VILLAGE_PRODUCE, 6);
        add(list, "minecraft:blue_wool", ItemTier.UNCOMMON, ItemCategory.VILLAGE_PRODUCE, 6);
        // --- food
        add(list, "minecraft:apple", ItemTier.COMMON, ItemCategory.FOOD, 4);
        add(list, "minecraft:bread", ItemTier.COMMON, ItemCategory.FOOD, 6);
        add(list, "minecraft:melon_slice", ItemTier.COMMON, ItemCategory.FOOD, 3);
        add(list, "minecraft:beef", ItemTier.COMMON, ItemCategory.FOOD, 6);
        add(list, "minecraft:porkchop", ItemTier.COMMON, ItemCategory.FOOD, 6);
        add(list, "minecraft:mutton", ItemTier.COMMON, ItemCategory.FOOD, 5);
        add(list, "minecraft:chicken", ItemTier.COMMON, ItemCategory.FOOD, 5);
        add(list, "minecraft:rabbit", ItemTier.COMMON, ItemCategory.FOOD, 4);
        add(list, "minecraft:cooked_beef", ItemTier.UNCOMMON, ItemCategory.FOOD, 12);
        add(list, "minecraft:cooked_porkchop", ItemTier.UNCOMMON, ItemCategory.FOOD, 12);
        add(list, "minecraft:cooked_mutton", ItemTier.UNCOMMON, ItemCategory.FOOD, 9);
        add(list, "minecraft:cooked_chicken", ItemTier.UNCOMMON, ItemCategory.FOOD, 10);
        add(list, "minecraft:cooked_rabbit", ItemTier.UNCOMMON, ItemCategory.FOOD, 8);
        add(list, "minecraft:cod", ItemTier.COMMON, ItemCategory.FOOD, 5);
        add(list, "minecraft:salmon", ItemTier.UNCOMMON, ItemCategory.FOOD, 7);
        add(list, "minecraft:tropical_fish", ItemTier.RARE, ItemCategory.FOOD, 22);
        add(list, "minecraft:pufferfish", ItemTier.UNCOMMON, ItemCategory.FOOD, 8);
        // --- raw materials & fuel
        add(list, "minecraft:oak_log", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 4);
        add(list, "minecraft:spruce_log", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 4);
        add(list, "minecraft:jungle_log", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 5);
        add(list, "minecraft:stick", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 1);
        add(list, "minecraft:coal", ItemTier.COMMON, ItemCategory.FUEL, 5);
        add(list, "minecraft:charcoal", ItemTier.COMMON, ItemCategory.FUEL, 4);
        add(list, "minecraft:iron_ingot", ItemTier.UNCOMMON, ItemCategory.RAW_MATERIAL, 18);
        add(list, "minecraft:gold_ingot", ItemTier.RARE, ItemCategory.RAW_MATERIAL, 30);
        add(list, "minecraft:diamond", ItemTier.EPIC, ItemCategory.RAW_MATERIAL, 80);
        add(list, "minecraft:redstone", ItemTier.UNCOMMON, ItemCategory.RAW_MATERIAL, 8);
        add(list, "minecraft:flint", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 4);
        add(list, "minecraft:feather", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 3);
        add(list, "minecraft:leather", ItemTier.UNCOMMON, ItemCategory.RAW_MATERIAL, 10);
        add(list, "minecraft:rabbit_hide", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 5);
        add(list, "minecraft:ink_sac", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 4);
        add(list, "minecraft:sand", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 2);
        add(list, "minecraft:red_sand", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 2);
        add(list, "minecraft:stone", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 2);
        add(list, "minecraft:cobblestone", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 2);
        add(list, "minecraft:andesite", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 2);
        add(list, "minecraft:diorite", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 2);
        add(list, "minecraft:granite", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 2);
        add(list, "minecraft:gravel", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 2);
        add(list, "minecraft:clay", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 4);
        add(list, "minecraft:raw_iron", ItemTier.UNCOMMON, ItemCategory.RAW_MATERIAL, 14);
        add(list, "minecraft:raw_copper", ItemTier.COMMON, ItemCategory.RAW_MATERIAL, 6);
        add(list, "minecraft:raw_gold", ItemTier.RARE, ItemCategory.RAW_MATERIAL, 28);
        // --- processed goods
        add(list, "minecraft:paper", ItemTier.COMMON, ItemCategory.PROCESSED, 4);
        add(list, "minecraft:book", ItemTier.UNCOMMON, ItemCategory.PROCESSED, 12);
        add(list, "minecraft:writable_book", ItemTier.UNCOMMON, ItemCategory.PROCESSED, 16);
        add(list, "minecraft:map", ItemTier.RARE, ItemCategory.PROCESSED, 30);
        add(list, "minecraft:compass", ItemTier.UNCOMMON, ItemCategory.PROCESSED, 16);
        add(list, "minecraft:glass_bottle", ItemTier.COMMON, ItemCategory.PROCESSED, 4);
        add(list, "minecraft:glass", ItemTier.COMMON, ItemCategory.PROCESSED, 3);
        add(list, "minecraft:sandstone", ItemTier.COMMON, ItemCategory.PROCESSED, 3);
        add(list, "minecraft:terracotta", ItemTier.COMMON, ItemCategory.PROCESSED, 4);
        add(list, "minecraft:stone_bricks", ItemTier.COMMON, ItemCategory.PROCESSED, 5);
        add(list, "minecraft:smooth_stone", ItemTier.COMMON, ItemCategory.PROCESSED, 4);
        add(list, "minecraft:white_carpet", ItemTier.COMMON, ItemCategory.PROCESSED, 5);
        add(list, "minecraft:red_dye", ItemTier.COMMON, ItemCategory.PROCESSED, 5);
        add(list, "minecraft:blue_dye", ItemTier.COMMON, ItemCategory.PROCESSED, 5);
        add(list, "minecraft:yellow_dye", ItemTier.COMMON, ItemCategory.PROCESSED, 5);
        add(list, "minecraft:glowstone_dust", ItemTier.UNCOMMON, ItemCategory.PROCESSED, 10);
        add(list, "minecraft:blaze_powder", ItemTier.RARE, ItemCategory.PROCESSED, 22);
        add(list, "minecraft:redstone_lamp", ItemTier.RARE, ItemCategory.PROCESSED, 35);
        add(list, "minecraft:arrow", ItemTier.COMMON, ItemCategory.PROCESSED, 3);
        add(list, "minecraft:bone_meal", ItemTier.COMMON, ItemCategory.PROCESSED, 3);
        add(list, "minecraft:potion", ItemTier.COMMON, ItemCategory.PROCESSED, 6);
        // --- tools & equipment (TOOL: category multiplier + tool processing premium)
        add(list, "minecraft:iron_axe", ItemTier.UNCOMMON, ItemCategory.TOOL, 26);
        add(list, "minecraft:iron_pickaxe", ItemTier.UNCOMMON, ItemCategory.TOOL, 28);
        add(list, "minecraft:iron_shovel", ItemTier.UNCOMMON, ItemCategory.TOOL, 18);
        add(list, "minecraft:iron_hoe", ItemTier.UNCOMMON, ItemCategory.TOOL, 20);
        add(list, "minecraft:shears", ItemTier.UNCOMMON, ItemCategory.TOOL, 16);
        add(list, "minecraft:iron_sword", ItemTier.UNCOMMON, ItemCategory.TOOL, 24);
        add(list, "minecraft:bow", ItemTier.UNCOMMON, ItemCategory.TOOL, 22);
        add(list, "minecraft:water_bucket", ItemTier.UNCOMMON, ItemCategory.TOOL, 14);
        add(list, "minecraft:iron_helmet", ItemTier.UNCOMMON, ItemCategory.TOOL, 26);
        add(list, "minecraft:iron_chestplate", ItemTier.RARE, ItemCategory.TOOL, 48);
        add(list, "minecraft:iron_leggings", ItemTier.RARE, ItemCategory.TOOL, 42);
        add(list, "minecraft:iron_boots", ItemTier.RARE, ItemCategory.TOOL, 26);
        add(list, "minecraft:leather_helmet", ItemTier.UNCOMMON, ItemCategory.TOOL, 12);
        add(list, "minecraft:leather_chestplate", ItemTier.UNCOMMON, ItemCategory.TOOL, 18);
        add(list, "minecraft:leather_leggings", ItemTier.UNCOMMON, ItemCategory.TOOL, 15);
        add(list, "minecraft:leather_boots", ItemTier.UNCOMMON, ItemCategory.TOOL, 10);
        return List.copyOf(list);
    }

    private static void add(List<ItemValueSpec> list, String itemId, ItemTier tier, ItemCategory category,
                            long baseUnitPrice) {
        list.add(new ItemValueSpec(itemId, tier, category, baseUnitPrice));
    }
}
