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
 * ingredients). Used to make multi-step dishes (Farmer's Delight cooking, Kaleidoscope cookery, baking chains,
 * ...) worth more than plain high-hunger foods. Results are cached per recipe manager (recipe reload replaces
 * the manager, which drops the cache).
 */
public final class FoodComplexity {

    private static final int MAX_DEPTH = 4;
    private static final int MAX_RECIPES_PER_ITEM = 4;
    private static final double PORTION_PREMIUM = 0.5;
    private static final Map<RecipeManager, Index> CACHE = new WeakHashMap<>();

    private static final class Index {
        final Map<Item, List<RecipeHolder<?>>> byResult = new HashMap<>();
        final Map<Item, Double> complexity = new HashMap<>();
    }

    private FoodComplexity() {
    }

    public static double complexityOf(ItemStack stack, MinecraftServer server) {
        if (stack == null || stack.isEmpty() || server == null) {
            return 0.0;
        }
        try {
            FoodProfile profile = FoodRegistry.profile(stack);
            if (profile != null && profile.sourceItemId() != null && !profile.sourceItemId().isBlank()) {
                Item source = BuiltInRegistries.ITEM.get(ResourceLocation.parse(profile.sourceItemId()));
                double base = itemComplexity(source, server);
                int servings = servingsOf(source);
                return base / Math.max(1, servings) + (base > 0.0 ? PORTION_PREMIUM : 0.0);
            }
            return itemComplexity(stack.getItem(), server);
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    public static double itemComplexity(Item item, MinecraftServer server) {
        if (item == null || server == null) {
            return 0.0;
        }
        Index index = index(server.getRecipeManager(), server);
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

    private static Index index(RecipeManager manager, MinecraftServer server) {
        synchronized (CACHE) {
            Index existing = CACHE.get(manager);
            if (existing != null) {
                return existing;
            }
            Index created = new Index();
            for (RecipeHolder<?> holder : manager.getRecipes()) {
                try {
                    ItemStack result = holder.value().getResultItem(server.registryAccess());
                    if (result.isEmpty()) {
                        continue;
                    }
                    created.byResult.computeIfAbsent(result.getItem(), key -> new ArrayList<>()).add(holder);
                } catch (Throwable ignored) {
                }
            }
            CACHE.put(manager, created);
            return created;
        }
    }

    private static double scoreItem(Item item, Index index, int depth, Set<Item> visiting) {
        List<RecipeHolder<?>> recipes = index.byResult.get(item);
        if (recipes == null || recipes.isEmpty() || depth >= MAX_DEPTH || !visiting.add(item)) {
            return 0.0;
        }
        double best = 0.0;
        int checked = 0;
        for (RecipeHolder<?> holder : recipes) {
            if (checked++ >= MAX_RECIPES_PER_ITEM) {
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
        Recipe<?> recipe = holder.value();
        String typeId = String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()));
        double score = stepWeight(typeId);
        NonNullList<Ingredient> ingredients;
        try {
            ingredients = recipe.getIngredients();
        } catch (Throwable ignored) {
            ingredients = NonNullList.create();
        }
        score += 0.25 * ingredients.size();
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
            sub += 0.5 * bestOption;
        }
        return score + Math.min(4.0, sub);
    }

    /** Weight of one processing step by recipe type id. */
    static double stepWeight(String typeId) {
        if (typeId == null) {
            return 1.0;
        }
        String id = typeId.toLowerCase(java.util.Locale.ROOT);
        if (id.startsWith("minecraft:crafting")) {
            return 1.0;
        }
        if (id.startsWith("minecraft:")) {
            return 1.2; // smelting, smoking, campfire, blasting, stonecutting, ...
        }
        if (id.contains("cutting") || id.contains("serving") || id.contains("chopping")) {
            return 1.5;
        }
        if (id.startsWith("farmersdelight:") || id.contains("kaleidoscope") || id.startsWith("kaleidoscope")) {
            return 2.0;
        }
        return 1.5; // other mod cooking / processing recipes
    }

    /** Number of portions a placeable dish provides (FeastBlock.getMaxServings / PlateBlock.getMaxCount). */
    private static int servingsOf(Item item) {
        if (item instanceof BlockItem blockItem) {
            Object block = blockItem.getBlock();
            for (String methodName : new String[]{"getMaxServings", "getMaxCount"}) {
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