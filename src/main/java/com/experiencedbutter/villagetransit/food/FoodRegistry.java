package com.experiencedbutter.villagetransit.food;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.HoneyBottleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MilkBucketItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.SuspiciousStewItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import net.minecraft.world.level.block.CakeBlock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Builds a {@link FoodProfile} for an item stack.
 *
 * <p>Handles vanilla component-driven food, potions, suspicious stew, honey, milk and cake, and detects Vinery's
 * code-driven drink effects. Decision rules stay in {@link FoodRules}.</p>
 */
public final class FoodRegistry {

    public static final TagKey<Item> FOOD_BLACKLIST =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("cvtransit", "food_blacklist"));

    private static final Map<Item, Optional<FoodProfile>> CACHE = new ConcurrentHashMap<>();

    private FoodRegistry() {
    }

    public static boolean isSupportedFood(ItemStack stack) {
        return profile(stack) != null;
    }

    public static FoodProfile profile(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        // Packaged food only exists inside Create item vaults; it is never edible/placeable/dispensable.
        if (Packaging.isPackaged(stack)) {
            return null;
        }
        return CACHE.computeIfAbsent(stack.getItem(), FoodRegistry::build).orElse(null);
    }

    private static Optional<FoodProfile> build(Item item) {
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        ItemStack reference = item.getDefaultInstance();
        boolean tagged = reference.is(FOOD_BLACKLIST);
        if (!FoodRules.isSupported(id, tagged ? List.of(id) : List.of())) {
            return Optional.empty();
        }

        if (item instanceof PotionItem) {
            List<FoodEffect> effects = new ArrayList<>();
            PotionContents contents = reference.get(DataComponents.POTION_CONTENTS);
            if (contents != null) {
                for (MobEffectInstance instance : contents.getAllEffects()) {
                    effects.add(new FoodEffect(
                            BuiltInRegistries.MOB_EFFECT.getKey(instance.getEffect().value()).toString(),
                            instance.getDuration(), instance.getAmplifier(), 1.0F));
                }
            }
            return Optional.of(new FoodProfile(id, 0, 0.0F, false, true, effects,
                    "minecraft:glass_bottle", null, null));
        }
        if (item instanceof SuspiciousStewItem) {
            FoodProperties food = reference.get(DataComponents.FOOD);
            List<FoodEffect> effects = new ArrayList<>();
            SuspiciousStewEffects stew = reference.get(DataComponents.SUSPICIOUS_STEW_EFFECTS);
            if (stew != null) {
                for (SuspiciousStewEffects.Entry entry : stew.effects()) {
                    effects.add(new FoodEffect(
                            BuiltInRegistries.MOB_EFFECT.getKey(entry.effect().value()).toString(),
                            entry.duration(), 0, 1.0F));
                }
            }
            String converts = food == null ? null : food.usingConvertsTo().map(FoodRegistry::stackId).orElse(null);
            return Optional.of(new FoodProfile(id,
                    food == null ? 6 : food.nutrition(),
                    food == null ? 7.2F : food.saturation(),
                    food != null && food.canAlwaysEat(), false, effects,
                    FoodRules.pickContainer(converts, "minecraft:bowl", null), null, null));
        }
        if (item instanceof HoneyBottleItem) {
            FoodProperties food = reference.get(DataComponents.FOOD);
            return Optional.of(new FoodProfile(id,
                    food == null ? 6 : food.nutrition(),
                    food == null ? 1.2F : food.saturation(), false, true, List.of(),
                    "minecraft:glass_bottle", null, "honey"));
        }
        if (item instanceof MilkBucketItem) {
            return Optional.of(new FoodProfile(id, 0, 0.0F, false, true, List.of(),
                    "minecraft:bucket", null, "milk"));
        }
        if (item instanceof BlockItem blockItem && blockItem.getBlock() instanceof CakeBlock) {
            return Optional.of(new FoodProfile(id, 2, 0.1F, false, false, List.of(), null, null, null));
        }

        FoodProperties food = reference.get(DataComponents.FOOD);
        if (food == null) {
            if (item instanceof BlockItem blockItem) {
                // Placeable dish: Portion A resolves it to the single-serving item (Farmer's Delight feast etc.).
                ItemStack serving = servingItemOf(blockItem);
                FoodProfile base = serving.isEmpty() ? null : profile(serving);
                if (base != null) {
                    return Optional.of(base.withSource(id));
                }
            }
            return Optional.empty();
        }
        List<FoodEffect> effects = new ArrayList<>();
        for (FoodProperties.PossibleEffect possible : food.effects()) {
            MobEffectInstance instance = possible.effect();
            effects.add(new FoodEffect(
                    BuiltInRegistries.MOB_EFFECT.getKey(instance.getEffect().value()).toString(),
                    instance.getDuration(), instance.getAmplifier(), possible.probability()));
        }
        boolean drink = hasDrinkSuperclass(item);
        String container = FoodRules.pickContainer(food.usingConvertsTo().map(FoodRegistry::stackId).orElse(null), null, null);
        String adapter = hasVineryEffectHook(item) ? "vinery_apply_effects" : null;
        return Optional.of(new FoodProfile(id, food.nutrition(), food.saturation(), food.canAlwaysEat(), drink,
                effects, container, null, adapter));
    }

    private static ItemStack servingItemOf(BlockItem blockItem) {
        try {
            var method = blockItem.getBlock().getClass().getMethod("getServingItem", net.minecraft.world.level.block.state.BlockState.class);
            Object result = method.invoke(blockItem.getBlock(), blockItem.getBlock().defaultBlockState());
            return result instanceof ItemStack stack ? stack : ItemStack.EMPTY;
        } catch (Throwable notAPlaceableDish) {
            return ItemStack.EMPTY;
        }
    }

    private static String stackId(ItemStack stack) {
        return stack == null || stack.isEmpty() ? null
                : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static boolean hasDrinkSuperclass(Item item) {
        for (Class<?> type = item.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            if (type.getSimpleName().contains("Drinkable") || type.getName().contains("vinery")) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasVineryEffectHook(Item item) {
        for (Class<?> type = item.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            if (type.getName().startsWith("net.satisfy.vinery")) {
                return true;
            }
        }
        return false;
    }
}