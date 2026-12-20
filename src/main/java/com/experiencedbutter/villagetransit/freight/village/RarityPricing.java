package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.OrderLine;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Rarity / category based item pricing (v0.4-RULES 5.5).
 *
 * <p>Raw unit value of an item spec:</p>
 * <pre>
 *   raw = baseUnitPrice
 *       * tierMultiplier(tier)
 *       * categoryMultiplier(category)
 *       * (category == TOOL ? toolPremium : 1.0)
 * </pre>
 *
 * <p>Three prices are derived from the same raw value:</p>
 * <ul>
 *   <li>{@link #baseUnitValue(ItemValueSpec)} = {@code raw} (reference price);</li>
 *   <li>{@link #buyUnitPrice(ItemValueSpec)} = {@code raw * buyFactor} (what a village pays, 收购价);</li>
 *   <li>{@link #sellUnitPrice(ItemValueSpec)} = {@code raw * sellFactor} (what a village charges, 卖价).</li>
 * </ul>
 *
 * <p>All three are rounded half-up and clamped to {@code [0, maxUnitPrice]}
 * taken from {@link FreightSettings#maxUnitPrice()}. {@code sellFactor >= buyFactor}
 * is enforced by {@link Config}, and because the same monotonic rounding and
 * clamping is applied to both, {@code sellUnitPrice >= buyUnitPrice} always
 * holds (no buy-low / sell-back arbitrage). {@link #orderValue} sums the line
 * values for one pricing side and caps the result at {@link FreightSettings#maxOrderValue()}.</p>
 */
public final class RarityPricing {

    /**
     * Immutable pricing configuration. Multipliers are non-negative finite
     * doubles; missing tier/category entries fall back to the enum defaults.
     */
    public record Config(
            Map<ItemTier, Double> tierMultipliers,
            Map<ItemCategory, Double> categoryMultipliers,
            double toolPremium,
            double buyFactor,
            double sellFactor,
            long maxUnitPrice,
            long maxOrderValue
    ) {
        public Config {
            Map<ItemTier, Double> tiers = new EnumMap<>(ItemTier.class);
            for (ItemTier tier : ItemTier.values()) {
                Double configured = tierMultipliers == null ? null : tierMultipliers.get(tier);
                double value = configured == null ? tier.defaultMultiplier() : configured;
                tiers.put(tier, requireNonNegativeFinite(value, "tier multiplier " + tier));
            }
            Map<ItemCategory, Double> categories = new EnumMap<>(ItemCategory.class);
            for (ItemCategory category : ItemCategory.values()) {
                Double configured = categoryMultipliers == null ? null : categoryMultipliers.get(category);
                double value = configured == null ? category.defaultMultiplier() : configured;
                categories.put(category, requireNonNegativeFinite(value, "category multiplier " + category));
            }
            tierMultipliers = java.util.Collections.unmodifiableMap(tiers);
            categoryMultipliers = java.util.Collections.unmodifiableMap(categories);
            if (Double.isNaN(toolPremium) || Double.isInfinite(toolPremium) || toolPremium < 1.0d) {
                throw new IllegalArgumentException(
                        "toolPremium must be a finite number >= 1.0 (1.0 disables the premium)");
            }
            buyFactor = requireNonNegativeFinite(buyFactor, "buyFactor");
            sellFactor = requireNonNegativeFinite(sellFactor, "sellFactor");
            if (sellFactor < buyFactor) {
                throw new IllegalArgumentException("sellFactor (" + sellFactor
                        + ") must be >= buyFactor (" + buyFactor + ") to prevent buy/sell arbitrage");
            }
            if (maxUnitPrice < 0L) {
                throw new IllegalArgumentException("maxUnitPrice must be >= 0");
            }
            if (maxOrderValue < 0L) {
                throw new IllegalArgumentException("maxOrderValue must be >= 0");
            }
        }

        /** Default multipliers plus the unit/order caps from {@code settings}. */
        public static Config defaults(FreightSettings settings) {
            Objects.requireNonNull(settings, "settings");
            return new Config(defaultTierMultipliers(), defaultCategoryMultipliers(),
                    1.35d, 0.85d, 1.15d, settings.maxUnitPrice(), settings.maxOrderValue());
        }

        public static Map<ItemTier, Double> defaultTierMultipliers() {
            Map<ItemTier, Double> map = new EnumMap<>(ItemTier.class);
            for (ItemTier tier : ItemTier.values()) {
                map.put(tier, tier.defaultMultiplier());
            }
            return map;
        }

        public static Map<ItemCategory, Double> defaultCategoryMultipliers() {
            Map<ItemCategory, Double> map = new EnumMap<>(ItemCategory.class);
            for (ItemCategory category : ItemCategory.values()) {
                map.put(category, category.defaultMultiplier());
            }
            return map;
        }

        public double tierMultiplier(ItemTier tier) {
            return tierMultipliers.get(tier);
        }

        public double categoryMultiplier(ItemCategory category) {
            return categoryMultipliers.get(category);
        }

        public Config withTierMultiplier(ItemTier tier, double multiplier) {
            Map<ItemTier, Double> copy = new EnumMap<>(ItemTier.class);
            copy.putAll(tierMultipliers);
            copy.put(Objects.requireNonNull(tier, "tier"), multiplier);
            return new Config(copy, categoryMultipliers, toolPremium, buyFactor, sellFactor,
                    maxUnitPrice, maxOrderValue);
        }

        public Config withCategoryMultiplier(ItemCategory category, double multiplier) {
            Map<ItemCategory, Double> copy = new EnumMap<>(ItemCategory.class);
            copy.putAll(categoryMultipliers);
            copy.put(Objects.requireNonNull(category, "category"), multiplier);
            return new Config(tierMultipliers, copy, toolPremium, buyFactor, sellFactor,
                    maxUnitPrice, maxOrderValue);
        }

        public Config withToolPremium(double toolPremium) {
            return new Config(tierMultipliers, categoryMultipliers, toolPremium, buyFactor, sellFactor,
                    maxUnitPrice, maxOrderValue);
        }

        public Config withFactors(double buyFactor, double sellFactor) {
            return new Config(tierMultipliers, categoryMultipliers, toolPremium, buyFactor, sellFactor,
                    maxUnitPrice, maxOrderValue);
        }

        public Config withCaps(long maxUnitPrice, long maxOrderValue) {
            return new Config(tierMultipliers, categoryMultipliers, toolPremium, buyFactor, sellFactor,
                    maxUnitPrice, maxOrderValue);
        }

        private static double requireNonNegativeFinite(double value, String name) {
            if (Double.isNaN(value) || Double.isInfinite(value) || value < 0.0d) {
                throw new IllegalArgumentException(name + " must be a finite number >= 0");
            }
            return value;
        }
    }

    private final Config config;

    public RarityPricing(Config config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    /** Pricing with default multipliers and caps from {@code settings}. */
    public static RarityPricing fromSettings(FreightSettings settings) {
        return new RarityPricing(Config.defaults(settings));
    }

    public Config config() {
        return config;
    }

    public long maxUnitPrice() {
        return config.maxUnitPrice();
    }

    public long maxOrderValue() {
        return config.maxOrderValue();
    }

    /** Uncapped raw unit value before rounding/capping. */
    public double rawUnitValue(ItemValueSpec spec) {
        Objects.requireNonNull(spec, "spec");
        double value = spec.baseUnitPrice()
                * config.tierMultiplier(spec.tier())
                * config.categoryMultiplier(spec.category());
        if (spec.category() == ItemCategory.TOOL) {
            value *= config.toolPremium();
        }
        return value;
    }

    /** Reference unit price: raw value rounded and capped at {@code maxUnitPrice}. */
    public long baseUnitValue(ItemValueSpec spec) {
        return price(spec, 1.0d);
    }

    /** Price a village pays per unit when procuring (收购价), capped at {@code maxUnitPrice}. */
    public long buyUnitPrice(ItemValueSpec spec) {
        return price(spec, config.buyFactor());
    }

    /** Price a village charges per unit when selling (卖价), capped at {@code maxUnitPrice}. */
    public long sellUnitPrice(ItemValueSpec spec) {
        return price(spec, config.sellFactor());
    }

    /** Unit price for the given counter side, capped at {@code maxUnitPrice}. */
    public long unitPrice(ItemValueSpec spec, PricingSide side) {
        Objects.requireNonNull(side, "side");
        return switch (side) {
            case VILLAGE_BUYS -> buyUnitPrice(spec);
            case VILLAGE_SELLS -> sellUnitPrice(spec);
        };
    }

    /**
     * {@code unitPrice * quantity}, computed in {@code long} arithmetic. The
     * product is not capped here; order totals are capped by {@link #orderValue}.
     * Saturates at {@link Long#MAX_VALUE} instead of overflowing.
     */
    public long lineTotal(ItemValueSpec spec, int quantity, PricingSide side) {
        if (quantity < 0) {
            throw new IllegalArgumentException("quantity must be >= 0");
        }
        return saturatedMultiply(unitPrice(spec, side), quantity);
    }

    /**
     * Sums the value of {@code lines} for the given pricing side and caps the
     * result at {@code maxOrderValue}. Unknown items (lookup empty) contribute
     * 0 and are skipped, so an order can never be valued from an item outside
     * the catalog. {@link PricingSide#VILLAGE_BUYS} uses {@code buyFactor},
     * {@link PricingSide#VILLAGE_SELLS} uses {@code sellFactor}.
     */
    public long orderValue(Collection<OrderLine> lines, Function<String, Optional<ItemValueSpec>> lookup,
                           PricingSide side) {
        Objects.requireNonNull(side, "side");
        return orderValue(lines, lookup, side == PricingSide.VILLAGE_BUYS
                ? config.buyFactor()
                : config.sellFactor());
    }

    /**
     * Reference order value: like {@link #orderValue(Collection, Function, PricingSide)}
     * but every line is valued at {@link #baseUnitValue(ItemValueSpec)} (no
     * buy/sell factor), capped at {@code maxOrderValue}.
     */
    public long orderValue(Collection<OrderLine> lines, Function<String, Optional<ItemValueSpec>> lookup) {
        return orderValue(lines, lookup, 1.0d);
    }

    private long orderValue(Collection<OrderLine> lines, Function<String, Optional<ItemValueSpec>> lookup,
                            double sideFactor) {
        Objects.requireNonNull(lookup, "lookup");
        if (lines == null || lines.isEmpty()) {
            return 0L;
        }
        long max = config.maxOrderValue();
        long sum = 0L;
        for (OrderLine line : lines) {
            if (line == null) {
                continue;
            }
            Optional<ItemValueSpec> spec = lookup.apply(line.itemId());
            if (spec == null || spec.isEmpty()) {
                continue;
            }
            long lineValue = saturatedMultiply(price(spec.get(), sideFactor), line.required());
            if (lineValue >= max || sum >= max - lineValue) {
                return max;
            }
            sum += lineValue;
        }
        return Math.min(sum, max);
    }

    /** Clamps an already computed order value into {@code [0, maxOrderValue]}. */
    public long capOrderValue(long rawValue) {
        if (rawValue <= 0L) {
            return 0L;
        }
        return Math.min(rawValue, config.maxOrderValue());
    }

    private long price(ItemValueSpec spec, double sideFactor) {
        Objects.requireNonNull(spec, "spec");
        long max = config.maxUnitPrice();
        if (max == 0L || spec.baseUnitPrice() == 0L) {
            return 0L;
        }
        double raw = rawUnitValue(spec) * sideFactor;
        if (!(raw > 0.0d)) {
            return 0L;
        }
        double rounded = Math.floor(raw + 0.5d);
        if (rounded >= (double) max) {
            return max;
        }
        return Math.max(1L, (long) rounded);
    }

    private static long saturatedMultiply(long unitPrice, int quantity) {
        if (unitPrice == 0L || quantity == 0) {
            return 0L;
        }
        if (quantity > 0 && unitPrice > Long.MAX_VALUE / quantity) {
            return Long.MAX_VALUE;
        }
        return unitPrice * quantity;
    }
}
