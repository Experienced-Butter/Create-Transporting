package com.experiencedbutter.villagetransit.food;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.lang.reflect.Method;

/** Applies a FoodProfile to a player: nutrition, saturation and effects. Containers are handled by the caller. */
public final class FoodEating {

    private static final ClassValue<Method> VINERY_EFFECTS = effectHook("applyEffects", false);
    private static final ClassValue<Method> FARMER_DRINK = effectHook("affectConsumer", true);
    private static final ClassValue<Method> TAVERN_DRINK = effectHook("addDrinkEffect", false);

    private FoodEating() {
    }

    public static void eat(Player player, FoodProfile profile) {
        eat(player, profile, ItemStack.EMPTY);
    }

    public static void eat(Player player, FoodProfile profile, ItemStack stack) {
        // 1.21.1: FoodData.eat(int, float) expects a saturation *modifier*; FoodProperties.saturation is the
        // saturation points already, so add nutrition first and then the saturation directly (same clamp as vanilla).
        player.getFoodData().eat(profile.nutrition(), 0.0F);
        float saturation = profile.saturation();
        if (saturation > 0.0F) {
            var foodData = player.getFoodData();
            foodData.setSaturation(Math.min(foodData.getSaturationLevel() + saturation,
                    (float) foodData.getFoodLevel()));
        }
        String adapter = profile.effectAdapter();
        if ("honey".equals(adapter)) {
            player.removeEffect(net.minecraft.world.effect.MobEffects.POISON);
            return;
        }
        if ("milk".equals(adapter)) {
            player.removeAllEffects();
            return;
        }
        if ("vinery_apply_effects".equals(adapter) && invokeEffect(VINERY_EFFECTS, player, stack)) {
            return;
        }
        if ("farmersdelight_drink".equals(adapter) && invokeEffect(FARMER_DRINK, player, stack)) {
            return;
        }
        if ("kaleidoscope_tavern_drink".equals(adapter) && invokeEffect(TAVERN_DRINK, player, stack)) {
            return;
        }
        var effects = profile.effects();
        if (effects.isEmpty()) {
            return;
        }
        for (FoodEffect effect : effects) {
            if (player.getRandom().nextFloat() > effect.chance()) {
                continue;
            }
            MobEffect mobEffect = BuiltInRegistries.MOB_EFFECT.get(ResourceLocation.parse(effect.effectId()));
            if (mobEffect != null) {
                player.addEffect(new MobEffectInstance(
                        BuiltInRegistries.MOB_EFFECT.wrapAsHolder(mobEffect),
                        effect.durationTicks(), effect.amplifier()));
            }
        }
    }

    /** Cache only hook resolution by item class, including missing methods, never a drink or its effects. */
    private static ClassValue<Method> effectHook(String name, boolean publicOnly) {
        return new ClassValue<>() {
            @Override
            protected Method computeValue(Class<?> itemClass) {
                for (Class<?> type = itemClass; type != null && type != Object.class; type = type.getSuperclass()) {
                    try {
                        Method method = publicOnly
                                ? type.getMethod(name, ItemStack.class, Level.class, LivingEntity.class)
                                : type.getDeclaredMethod(name, ItemStack.class, Level.class, LivingEntity.class);
                        method.setAccessible(true);
                        return method;
                    } catch (NoSuchMethodException missing) {
                        // Farmer's Delight's public lookup already includes inherited methods. Vinery
                        // and Tavern use protected hooks, so try the next declaring class for those.
                        if (publicOnly) {
                            return null;
                        }
                    }
                }
                return null;
            }
        };
    }

    /** A missing or failing hook falls back to the profile's data-driven effects for this meal. */
    private static boolean invokeEffect(ClassValue<Method> hook, Player player, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        try {
            var item = stack.getItem();
            Method method = hook.get(item.getClass());
            if (method == null) {
                return false;
            }
            method.invoke(item, stack.copy(), player.level(), player);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Builds the container stack to hand back after eating, or EMPTY when there is none. */
    public static ItemStack containerOf(FoodProfile profile) {
        String containerId = profile.containerItemId();
        if (containerId == null || containerId.isBlank()) {
            return ItemStack.EMPTY;
        }
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(containerId));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }
}
