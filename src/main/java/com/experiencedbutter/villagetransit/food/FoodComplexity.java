package com.experiencedbutter.villagetransit.food;

import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Estimates the preparation complexity of a food from the recipe graph (recursively expanding intermediate
 * ingredients). All tuning values come from the {@code catering.complexity*} config options; results are cached
 * per recipe manager + settings (recipe reload replaces the manager, config changes replace the settings and
 * drop the cache).
 */
public final class FoodComplexity {

    /** Config-driven complexity tunables. */
    public record Settings(int maxDepth, int maxRecipesPerItem, double portionPremium,
                           double ingredientWeight, double subRecipeWeight, double subRecipeCap,
                           double stepCrafting, double stepSmelting, double stepCutting, double stepCooking,
                           double stepOther) {
        public static final Settings DEFAULTS = new Settings(4, 4, 0.5, 0.25, 0.5, 4.0,
                1.0, 1.2, 1.5, 2.0, 1.5);
    }

    private static final Map<RecipeManager, Index> CACHE = new WeakHashMap<>();
    private static final String[] SERVING_METHODS = {"getMaxServings", "getMaxCount"};

    private static final class Index {
        final Settings settings;
        final Map<Item, List<RecipeHolder<?>>> byResult = new HashMap<>();
        /** Recipes producing non-food block items (storage blocks, wood, feast blocks); not used as ingredient recipes. */
        final Map<Item, List<RecipeHolder<?>>> blockByResult = new HashMap<>();
        final Map<Item, Double> complexity = new HashMap<>();
        final Map<String, Double> stepWeights = new HashMap<>();

        Index(Settings settings) {
            this.settings = settings;
        }
    }

    private FoodComplexity() {
    }

    public static double complexityOf(ItemStack stack, MinecraftServer server) {
        if (stack == null || stack.isEmpty() || server == null) {
            return 0.0;
        }
        try {
            Settings settings = settings();
            FoodProfile profile = FoodRegistry.profile(stack);
            if (profile != null && profile.sourceItemId() != null && !profile.sourceItemId().isBlank()) {
                Item source = BuiltInRegistries.ITEM.get(ResourceLocation.parse(profile.sourceItemId()));
                double base = itemComplexity(source, server, settings);
                int servings = servingsOf(source);
                return base / Math.max(1, servings) + (base > 0.0 ? settings.portionPremium() : 0.0);
            }
            return itemComplexity(stack.getItem(), server, settings);
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    private static Settings settings() {
        try {
            return com.experiencedbutter.villagetransit.config.VTConfig.complexitySettings();
        } catch (Throwable ignored) {
            return Settings.DEFAULTS;
        }
    }

    public static double itemComplexity(Item item, MinecraftServer server) {
        return itemComplexity(item, server, settings());
    }

    public static double itemComplexity(Item item, MinecraftServer server, Settings settings) {
        if (item == null || server == null) {
            return 0.0;
        }
        Index index = index(server.getRecipeManager(), server, settings);
        synchronized (index) {
            Double cached = index.complexity.get(item);
            if (cached != null) {
                return cached;
            }
            double value = scoreItem(item, index, 0, new HashSet<>());
            index.complexity.put(item, value);
            return value;
        }
    }

    private static Index index(RecipeManager manager, MinecraftServer server, Settings settings) {
        synchronized (CACHE) {
            Index existing = CACHE.get(manager);
            if (existing != null && existing.settings.equals(settings)) {
                return existing;
            }
            Index created = new Index(settings);
            for (RecipeHolder<?> holder : manager.getRecipes()) {
                try {
                    ItemStack result = holder.value().getResultItem(server.registryAccess());
                    if (result.isEmpty()) {
                        continue;
                    }
                    try {
                        // ignore storage-unpacking recipes (hay block -> 9 wheat, log -> 4 planks, ...): raw materials
                        // must not inherit complexity from their compressed block form
                        if (holder.value().getIngredients().size() == 1 && result.getCount() > 1) {
                            continue;
                        }
                    } catch (Throwable ignored) {
                    }
                    boolean plainBlock = result.getItem() instanceof BlockItem && FoodRegistry.profile(result) == null;
                    (plainBlock ? created.blockByResult : created.byResult)
                            .computeIfAbsent(result.getItem(), key -> new ArrayList<>()).add(holder);
                } catch (Throwable ignored) {
                }
            }
            CACHE.put(manager, created);
            return created;
        }
    }

    private static double scoreItem(Item item, Index index, int depth, Set<Item> visiting) {
        Settings settings = index.settings;
        boolean plainBlock = item instanceof BlockItem && FoodRegistry.profile(new ItemStack(item)) == null;
        List<RecipeHolder<?>> recipes = (plainBlock ? index.blockByResult : index.byResult).get(item);
        if (recipes == null || recipes.isEmpty() || depth >= Math.max(1, settings.maxDepth())
                || !visiting.add(item)) {
            return 0.0;
        }
        double best = 0.0;
        int checked = 0;
        for (RecipeHolder<?> holder : recipes) {
            if (checked++ >= Math.max(1, settings.maxRecipesPerItem())) {
                break;
            }
            double score = scoreRecipe(holder, index, depth, visiting);
            if (score > best) {
                best = score;
            }
        }
        visiting.remove(item);
        return best;
    }

    private static double scoreRecipe(RecipeHolder<?> holder, Index index, int depth, Set<Item> visiting) {
        Settings settings = index.settings;
        Recipe<?> recipe = holder.value();
        String typeId = String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()));
        double score = index.stepWeights.computeIfAbsent(typeId, key -> stepWeight(key, settings));
        NonNullList<Ingredient> ingredients;
        try {
            ingredients = recipe.getIngredients();
        } catch (Throwable ignored) {
            ingredients = NonNullList.create();
        }
        score += settings.ingredientWeight() * ingredients.size();
        double sub = 0.0;
        for (Ingredient ingredient : ingredients) {
            if (ingredient == null) {
                continue;
            }
            ItemStack[] options;
            try {
                options = ingredient.getItems();
            } catch (Throwable ignored) {
                continue;
            }
            double bestOption = 0.0;
            int seen = 0;
            for (ItemStack option : options) {
                if (option.isEmpty() || seen++ >= 3) {
                    continue;
                }
                double child = scoreItem(option.getItem(), index, depth + 1, visiting);
                if (child > bestOption) {
                    bestOption = child;
                }
            }
            sub += settings.subRecipeWeight() * bestOption;
        }
        return score + Math.min(Math.max(0.0, settings.subRecipeCap()), sub);
    }

    /** Weight of one processing step by recipe type id (thresholds/values from config). */
    static double stepWeight(String typeId, Settings settings) {
        if (typeId == null) {
            return settings.stepCrafting();
        }
        String id = typeId.toLowerCase(java.util.Locale.ROOT);
        if (id.startsWith("minecraft:crafting")) {
            return settings.stepCrafting();
        }
        if (id.startsWith("minecraft:")) {
            return settings.stepSmelting();
        }
        if (id.contains("cutting") || id.contains("serving") || id.contains("chopping")) {
            return settings.stepCutting();
        }
        if (id.startsWith("farmersdelight:") || id.contains("kaleidoscope") || id.startsWith("kaleidoscope")) {
            return settings.stepCooking();
        }
        return settings.stepOther();
    }

    /** Number of portions a placeable dish provides (FeastBlock.getMaxServings / PlateBlock.getMaxCount). */
    private static int servingsOf(Item item) {
        if (item instanceof BlockItem blockItem) {
            Object block = blockItem.getBlock();
            for (String methodName : SERVING_METHODS) {
                try {
                    Object result = block.getClass().getMethod(methodName).invoke(block);
                    if (result instanceof Integer servings && servings > 0) {
                        return servings;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return 1;
    }
}
