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
    private static final ThreadLocal<Resolution> RESOLVING = ThreadLocal.withInitial(Resolution::new);

    private static final class Resolution {
        final java.util.Set<Item> active = new java.util.HashSet<>();
        boolean cycle;
    }
    /** Item classes are immutable; avoid walking the superclass chain for every shelf probe. */
    private static final Map<Item, Boolean> TAVERN_DRINK_CLASS_CACHE = new ConcurrentHashMap<>();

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
        Item item = stack.getItem();
        boolean dynamic = isKaleidoscopeTavernDrink(item) && stack.get(DataComponents.FOOD) == null;
        Optional<FoodProfile> cached = dynamic ? null : CACHE.get(item);
        if (cached != null) {
            return cached.orElse(null);
        }
        // Never run mod hooks under a map lock: a serving item can hash to the same bin as its dish.
        Resolution path = RESOLVING.get();
        if (!path.active.add(item)) {
            path.cycle = true;
            return null;
        }
        try {
            if (dynamic) {
                return buildTavernDrink(stack);
            }
            Optional<FoodProfile> built = build(item);
            if (path.cycle && built.isEmpty()) {
                return null; // prevent a transient recursive miss from poisoning the cache
            }
            Optional<FoodProfile> winner = CACHE.putIfAbsent(item, built);
            return (winner == null ? built : winner).orElse(null);
        } finally {
            path.active.remove(item);
            if (path.active.isEmpty()) {
                RESOLVING.remove();
            }
        }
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
            if (isFarmerDrink(item)) {
                return Optional.of(buildFarmerDrink(id, reference));
            }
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

    /** Farmer's Delight drinkable items (milk bottle, melon juice, hot cocoa) have no FOOD component; their effects come from affectConsumer. */
    private static boolean isFarmerDrink(Item item) {
        for (Class<?> type = item.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            if (type.getName().equals("vectorwing.farmersdelight.common.item.DrinkableItem")) {
                return true;
            }
        }
        return false;
    }

    private static FoodProfile buildFarmerDrink(String id, ItemStack reference) {
        String container = "minecraft:glass_bottle";
        try {
            ItemStack remainder = reference.getCraftingRemainingItem();
            String remainderId = stackId(remainder);
            if (remainderId != null) {
                container = remainderId;
            }
        } catch (Throwable ignored) {
        }
        return new FoodProfile(id, 0, 0.0F, true, true, List.of(), container, null, "farmersdelight_drink");
    }

    /** Kaleidoscope Tavern drink bottle/cocktail items are placeable blocks that implement IHasContainer and have no FOOD component. */
    public static boolean isKaleidoscopeTavernDrink(Item item) {
        if (item == null) {
            return false;
        }
        return TAVERN_DRINK_CLASS_CACHE.computeIfAbsent(item, FoodRegistry::detectKaleidoscopeTavernDrink);
    }

    private static boolean detectKaleidoscopeTavernDrink(Item item) {
        for (Class<?> type = item.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            String name = type.getName();
            if (name.equals("com.github.ysbbbbbb.kaleidoscopetavern.item.DrinkBlockItem")
                    || name.equals("com.github.ysbbbbbb.kaleidoscopetavern.item.CocktailBlockItem")) {
                return true;
            }
        }
        return false;
    }

    private static FoodProfile buildTavernDrink(ItemStack stack) {
        String id = stackId(stack);
        if (id == null || !FoodRules.isSupported(id, stack.is(FOOD_BLACKLIST) ? List.of(id) : List.of())) {
            return null;
        }
        List<FoodEffect> effects = tavernEffects(stack);
        String container = tavernContainerId(stack.getItem());
        return new FoodProfile(id, 0, 0.0F, true, true, effects, container, null,
                "kaleidoscope_tavern_drink");
    }

    private static List<FoodEffect> tavernEffects(ItemStack stack) {
        List<FoodEffect> effects = new ArrayList<>();
        try {
            Class<?> listener = Class.forName(
                    "com.github.ysbbbbbb.kaleidoscopetavern.datamap.resources.DrinkEffectDataReloadListener");
            Object rawMap = listener.getField("INSTANCE").get(null);
            if (!(rawMap instanceof Map<?, ?> map)) {
                return effects;
            }
            Object data = map.get(stack.getItem());
            if (data == null) {
                return effects;
            }
            Object rawLists = data.getClass().getMethod("effects").invoke(data);
            if (!(rawLists instanceof List<?> lists) || lists.isEmpty()) {
                return effects;
            }
            int brewLevel = 0;
            try {
                Class<?> bottleClass = Class.forName(
                        "com.github.ysbbbbbb.kaleidoscopetavern.item.BottleBlockItem");
                Object level = bottleClass.getMethod("getBrewLevel", ItemStack.class).invoke(null, stack);
                if (level instanceof Integer value) {
                    brewLevel = value;
                }
            } catch (Throwable ignored) {
            }
            if (brewLevel < 1) {
                return effects;
            }
            int index = Math.min(brewLevel, lists.size()) - 1;
            Object rawEntries = lists.get(index);
            if (!(rawEntries instanceof List<?> entries)) {
                return effects;
            }
            for (Object entry : entries) {
                Object holder = entry.getClass().getMethod("effect").invoke(entry);
                String effectId = null;
                if (holder instanceof net.minecraft.core.Holder<?> effectHolder
                        && effectHolder.value() instanceof net.minecraft.world.effect.MobEffect mobEffect) {
                    effectId = BuiltInRegistries.MOB_EFFECT.getKey(mobEffect).toString();
                }
                if (effectId == null) {
                    continue;
                }
                int duration = ((Number) entry.getClass().getMethod("duration").invoke(entry)).intValue();
                int amplifier = ((Number) entry.getClass().getMethod("amplifier").invoke(entry)).intValue();
                float probability = ((Number) entry.getClass().getMethod("probability").invoke(entry)).floatValue();
                effects.add(new FoodEffect(effectId, duration, amplifier, probability));
            }
        } catch (Throwable ignored) {
        }
        return effects;
    }

    private static String tavernContainerId(Item item) {
        try {
            Object container = item.getClass().getMethod("getContainerItem").invoke(item);
            if (container instanceof Item containerItem && containerItem != net.minecraft.world.item.Items.AIR) {
                return BuiltInRegistries.ITEM.getKey(containerItem).toString();
            }
        } catch (Throwable ignored) {
        }
        return null;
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
