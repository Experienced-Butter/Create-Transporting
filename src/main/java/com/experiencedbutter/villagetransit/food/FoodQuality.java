package com.experiencedbutter.villagetransit.food;

import net.minecraft.core.component.DataComponentType;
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
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        for (String word : ALCOHOL_WORDS) {
            if (path.contains(word) && !path.contains("vinegar")) {
                return true;
            }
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
            return switch (value.name()) {
                case "SUPERB" -> 4;
                case "EXCELLENT" -> 3;
                case "STANDARD" -> 2;
                case "POOR" -> 1;
                default -> null;
            };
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