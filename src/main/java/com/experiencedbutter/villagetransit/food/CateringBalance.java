package com.experiencedbutter.villagetransit.food;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pure balance rules for the catering system: per-meal value (fill + effects, scaled by recipe complexity and
 * alcohol quality), the alcohol floor, and the fair one-shelf-one-traveller / one-traveller-one-portion round.
 */
public final class CateringBalance {

    /** Tunables, baked from the server config. */
    public record Settings(double fillUnit, double fillCap,
                           double effectDurationUnitSeconds, double effectDurationCapSeconds,
                           double effectTotalCap,
                           double complexityK, double complexityCap,
                           double qualityK, int qualityMaxTier,
                           double alcoholFloor, int maxMealValue, double qualityMaxMultiplier) {
    }

    /** saturation = saturation points restored (FoodProperties.saturation in 1.21.1, e.g. bread = 6.0). */
    public record MealInput(int nutrition, float saturation, List<FoodEffect> effects,
                            double complexity, int qualityTier, boolean alcohol) {
    }

    public record Breakdown(double fill, double fillValue, double effectValue, double complexityMultiplier,
                            double qualityMultiplier, double rawTotal, int finalValue) {
    }

    /** Instant effects are valued per level rather than by duration. */
    public static final Map<String, Double> INSTANT_EFFECT_WEIGHTS = Map.of(
            "minecraft:instant_health", 4.0,
            "minecraft:instant_damage", -4.0,
            "minecraft:saturation", 1.5
    );

    /**
     * Default value per 30 seconds of effect at amplifier 0 (negative for harmful effects). Unknown effects are 0.
     * Overridden by the {@code catering.effectWeightOverrides} config list.
     */
    public static final Map<String, Double> DEFAULT_EFFECT_WEIGHTS = Map.ofEntries(
            Map.entry("minecraft:regeneration", 4.0),
            Map.entry("minecraft:absorption", 2.0),
            Map.entry("minecraft:resistance", 2.5),
            Map.entry("minecraft:fire_resistance", 1.5),
            Map.entry("minecraft:health_boost", 2.0),
            Map.entry("minecraft:strength", 2.5),
            Map.entry("minecraft:speed", 1.5),
            Map.entry("minecraft:haste", 1.5),
            Map.entry("minecraft:luck", 1.5),
            Map.entry("minecraft:water_breathing", 1.0),
            Map.entry("minecraft:night_vision", 1.0),
            Map.entry("minecraft:jump_boost", 1.0),
            Map.entry("minecraft:slow_falling", 1.0),
            Map.entry("minecraft:conduit_power", 1.5),
            Map.entry("minecraft:invisibility", 0.5),
            Map.entry("minecraft:glowing", -0.2),
            Map.entry("minecraft:poison", -2.0),
            Map.entry("minecraft:wither", -3.0),
            Map.entry("minecraft:hunger", -1.5),
            Map.entry("minecraft:weakness", -1.5),
            Map.entry("minecraft:slowness", -1.5),
            Map.entry("minecraft:blindness", -1.5),
            Map.entry("minecraft:nausea", -1.0),
            Map.entry("minecraft:mining_fatigue", -1.0),
            Map.entry("minecraft:levitation", -1.0),
            Map.entry("minecraft:bad_omen", -0.5),
            Map.entry("minecraft:darkness", -0.5)
    );

    // The config passes the full base list back through parseOverrides for each meal. Only the exact
    // built-in entries can reuse this table; edited configs still go through the normal parser.
    private static final Map<String, Double> SORTED_DEFAULT_WEIGHTS;
    private static final List<String> DEFAULT_WEIGHT_ENTRIES;

    static {
        Map<String, Double> sorted = new TreeMap<>(DEFAULT_EFFECT_WEIGHTS);
        sorted.putAll(INSTANT_EFFECT_WEIGHTS);
        SORTED_DEFAULT_WEIGHTS = Collections.unmodifiableMap(sorted);
        List<String> entries = new ArrayList<>(sorted.size());
        sorted.forEach((id, weight) -> entries.add(id + "=" + weight));
        DEFAULT_WEIGHT_ENTRIES = List.copyOf(entries);
    }

    private CateringBalance() {
    }

    public static Breakdown evaluate(MealInput input, Settings cfg) {
        return evaluate(input, cfg, Map.of());
    }

    public static Breakdown evaluate(MealInput input, Settings cfg, Map<String, Double> overrides) {
        double fill = Math.max(0.0, input.nutrition() + input.saturation());
        double fillValue = Math.min(cfg.fillCap(), fill * cfg.fillUnit());

        double effectSum = 0.0;
        List<FoodEffect> effects = input.effects();
        if (effects != null && !effects.isEmpty()) {
            for (FoodEffect effect : effects) {
                effectSum += effectValue(effect, cfg, overrides);
            }
        }
        effectSum = clamp(effectSum, -cfg.effectTotalCap(), cfg.effectTotalCap());

        double complexityMult = 1.0 + cfg.complexityK() * clamp(input.complexity(), 0.0, cfg.complexityCap());
        double qualityMult = 1.0;
        if (input.alcohol()) {
            int maxTier = Math.max(1, cfg.qualityMaxTier());
            int tier = Math.max(1, Math.min(maxTier, input.qualityTier()));
            qualityMult = Math.min(cfg.qualityMaxMultiplier(), 1.0 + cfg.qualityK() * (tier - 1));
        }

        double rawTotal = fillValue * complexityMult * qualityMult + effectSum;
        int value = (int) Math.round(clamp(rawTotal, 0.0, cfg.maxMealValue()));
        if (input.alcohol()) {
            int floor = (int) Math.round(Math.min(cfg.alcoholFloor(), cfg.maxMealValue()));
            value = Math.max(value, Math.max(0, floor));
        }
        return new Breakdown(fill, fillValue, effectSum, complexityMult, qualityMult, rawTotal, value);
    }

    public static double effectValue(FoodEffect effect, Settings cfg, Map<String, Double> overrides) {
        if (effect == null) {
            return 0.0;
        }
        String id = effect.effectId();
        Double weight = overrides != null && overrides.containsKey(id)
                ? overrides.get(id)
                : (INSTANT_EFFECT_WEIGHTS.containsKey(id) ? INSTANT_EFFECT_WEIGHTS.get(id)
                : DEFAULT_EFFECT_WEIGHTS.get(id));
        if (weight == null || weight == 0.0) {
            return 0.0;
        }
        double chance = Math.max(0.0, Math.min(1.0, effect.chance()));
        double amplifierFactor = effect.amplifier() + 1.0;
        if (INSTANT_EFFECT_WEIGHTS.containsKey(id) || effect.durationTicks() <= 1) {
            return weight * amplifierFactor * chance;
        }
        double seconds = effect.durationTicks() / 20.0;
        double units = Math.min(seconds, cfg.effectDurationCapSeconds()) / cfg.effectDurationUnitSeconds();
        return weight * units * amplifierFactor * chance;
    }

    /**
     * Picks the traveller for one shelf in the current feeding round: only travellers not yet served this
     * round, preferring the shelf's own carriage, then the traveller served fewest times, then seat order.
     *
     * @return index into {@code seats}, or -1 when every traveller already ate/drank this round
     */
    public static int pickRider(int[] seatCarriages, int[] timesServed, boolean[] servedThisRound,
                                int shelfCarriage) {
        int best = -1;
        boolean bestSameCarriage = false;
        for (int i = 0; i < seatCarriages.length; i++) {
            if (servedThisRound[i]) {
                continue;
            }
            boolean sameCarriage = shelfCarriage >= 0 && seatCarriages[i] == shelfCarriage;
            // Strictly fewer servings within a carriage priority keeps the first seat on ties.
            if (best == -1 || (sameCarriage && !bestSameCarriage)
                    || (sameCarriage == bestSameCarriage && timesServed[i] < timesServed[best])) {
                best = i;
                bestSameCarriage = sameCarriage;
            }
        }
        return best;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Default effect weights as config list entries ("id=weight"), covering instant and timed effects. */
    public static List<String> defaultEffectWeightEntries() {
        return new ArrayList<>(DEFAULT_WEIGHT_ENTRIES);
    }

    public static Map<String, Double> parseOverrides(List<String> entries) {
        if (entries != null && entries.size() == DEFAULT_WEIGHT_ENTRIES.size()
                && DEFAULT_WEIGHT_ENTRIES.equals(entries)) {
            return new HashMap<>(SORTED_DEFAULT_WEIGHTS);
        }
        Map<String, Double> map = new HashMap<>();
        if (entries == null) {
            return map;
        }
        for (String entry : entries) {
            if (entry == null) {
                continue;
            }
            int eq = entry.indexOf('=');
            if (eq <= 0 || eq == entry.length() - 1) {
                continue;
            }
            try {
                map.put(entry.substring(0, eq).trim(), Double.parseDouble(entry.substring(eq + 1).trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        return map;
    }
}
