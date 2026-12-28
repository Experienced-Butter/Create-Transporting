package com.experiencedbutter.villagetransit.food;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Alcohol detection and quality tiers for wine-like drinks, read from the owning mods at runtime:
 * Kaleidoscope's own quality system (QualityUtils / Quality) and Vinery's WineYearComponent.
 * All access is reflective, so the mods stay optional.
 */
public final class FoodQuality {

    public static final TagKey<Item> ALCOHOL_TAG =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("cvtransit", "alcoholic_drinks"));

    private static final String[] ALCOHOL_WORDS = {
            "wine", "cider", "mead", "beer", "ale", "vodka", "whiskey", "whisky", "rum", "brandy",
            "champagne", "moonshine", "sake", "liquor"
    };
    private static final java.util.List<String> DEFAULT_ALCOHOL_WORDS = java.util.List.of(ALCOHOL_WORDS);
    private record AlcoholWordsCache(java.util.List<String> source, java.util.List<String> words) {}
    private static volatile AlcoholWordsCache cachedAlcoholWords;
    private static final java.util.Map<String, Integer> DEFAULT_KALEIDOSCOPE_TIERS = java.util.Map.of(
            "SUPERB", 4, "EXCELLENT", 3, "STANDARD", 2, "POOR", 1);

    private FoodQuality() {
    }

    public static boolean isAlcohol(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        try {
            if (stack.is(ALCOHOL_TAG)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String path = id.getPath();
        java.util.List<String> words = alcoholWords();
        for (int i = 0, size = words.size(); i < size; i++) {
            if (path.contains(words.get(i))) {
                if (!path.contains("vinegar")) {
                    return true;
                }
                break; // Vinegar excludes all keyword matches, not the mod-specific checks below.
            }
        }
        // Vinery's code-driven drinks (eiswein, creepers_crush, bottle_mojang_noir, ...) have no nutrition or
        // saturation and often do not match a wine/cider keyword; treat all zero-fill Vinery foods as alcohol so
        // they get the alcohol floor instead of scoring zero.
        if (id.getNamespace().equals("vinery")) {
            net.minecraft.world.food.FoodProperties food = stack.get(DataComponents.FOOD);
            if (food != null && food.nutrition() == 0 && food.saturation() == 0.0F) {
                return true;
            }
        }
        if (FoodRegistry.isKaleidoscopeTavernDrink(stack.getItem())) {
            return true;
        }
        return vineryComponent(stack) != null;
    }

    /** Quality tier, 1 = ordinary, higher is better; clamped to the configured maximum. */
    public static int qualityTier(ItemStack stack) {
        int maxTier = 4;
        try {
            maxTier = Math.max(1, com.experiencedbutter.villagetransit.config.VTConfig.cateringSettings().qualityMaxTier());
        } catch (Throwable ignored) {
        }
        Integer tier = kaleidoscopeTier(stack);
        if (tier == null) {
            tier = vineryTier(stack);
        }
        return Math.max(1, Math.min(maxTier, tier == null ? 1 : tier));
    }

    private static java.util.List<String> alcoholWords() {
        try {
            java.util.List<? extends String> configured = com.experiencedbutter.villagetransit.config.VTConfig.alcoholWords();
            if (configured != null && !configured.isEmpty()) {
                AlcoholWordsCache cache = cachedAlcoholWords;
                if (cache != null && configured.equals(cache.source())) {
                    return cache.words();
                }
                java.util.List<String> words = new java.util.ArrayList<>();
                for (Object o : configured) {
                    if (o instanceof String s && !s.isBlank()) {
                        words.add(s.toLowerCase(java.util.Locale.ROOT));
                    }
                }
                if (!words.isEmpty()) {
                    java.util.List<String> normalized = java.util.List.copyOf(words);
                    cachedAlcoholWords = new AlcoholWordsCache(
                            java.util.Collections.unmodifiableList(new java.util.ArrayList<>(configured)),
                            normalized);
                    return normalized;
                }
            }
        } catch (Throwable ignored) {
        }
        return DEFAULT_ALCOHOL_WORDS;
    }

    private static java.util.Map<String, Integer> kaleidoscopeTiers() {
        try {
            java.util.Map<String, Integer> configured = com.experiencedbutter.villagetransit.config.VTConfig.kaleidoscopeTiers();
            return configured.isEmpty() ? DEFAULT_KALEIDOSCOPE_TIERS : configured;
        } catch (Throwable ignored) {
            return DEFAULT_KALEIDOSCOPE_TIERS;
        }
    }

    private static Integer kaleidoscopeTier(ItemStack stack) {
        try {
            Class<?> utils = Class.forName("com.github.ysbbbbbb.kaleidoscopecookery.item.quality.QualityUtils");
            Object has = utils.getMethod("hasQuality", ItemStack.class).invoke(null, stack);
            if (!Boolean.TRUE.equals(has)) {
                return null;
            }
            Object quality = utils.getMethod("getQuality", ItemStack.class).invoke(null, stack);
            if (!(quality instanceof Enum<?> value)) {
                return null;
            }
            Integer mapped = kaleidoscopeTiers().get(value.name());
            return mapped;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Vinery's WineYearComponent instance on the stack, or null. */
    private static Object vineryComponent(ItemStack stack) {
        try {
            Class<?> registry = Class.forName("net.satisfy.vinery.core.registry.DataComponentRegistry");
            Object supplier = registry.getField("WINE_YEAR").get(null);
            Object typeObject = supplier.getClass().getMethod("get").invoke(supplier);
            if (!(typeObject instanceof DataComponentType<?> rawType)) {
                return null;
            }
            @SuppressWarnings("unchecked")
            DataComponentType<Object> type = (DataComponentType<Object>) rawType;
            return stack.get(type);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Integer vineryTier(ItemStack stack) {
        Object component = vineryComponent(stack);
        if (component == null) {
            return null;
        }
        try {
            int storedDays = (int) component.getClass().getMethod("storedDays").invoke(component);
            int daysPerYear = Math.max(1, (int) component.getClass().getMethod("daysPerYear").invoke(component));
            int bonusDays = 0;
            try {
                bonusDays = (int) component.getClass().getMethod("bonusDays").invoke(component);
            } catch (Throwable ignored) {
            }
            int years = (Math.max(0, storedDays) + Math.max(0, bonusDays)) / daysPerYear;
            return 1 + Math.max(0, years);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
