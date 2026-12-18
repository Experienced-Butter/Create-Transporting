package com.experiencedbutter.villagetransit.food;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Applies a FoodProfile to a player: nutrition, saturation and effects. Containers are handled by the caller. */
public final class FoodEating {

    private FoodEating() {
    }

    public static void eat(Player player, FoodProfile profile) {
        eat(player, profile, ItemStack.EMPTY);
    }

    public static void eat(Player player, FoodProfile profile, ItemStack stack) {
        // 1.21.1: FoodData.eat(int, float) expects a saturation *modifier*; FoodProperties.saturation is the
        // saturation points already, so add nutrition first and then the saturation directly (same clamp as vanilla).
        player.getFoodData().eat(profile.nutrition(), 0.0F);
        if (profile.saturation() > 0.0F) {
            player.getFoodData().setSaturation(Math.min(
                    player.getFoodData().getSaturationLevel() + profile.saturation(),
                    (float) player.getFoodData().getFoodLevel()));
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
        if ("vinery_apply_effects".equals(adapter) && invokeCodeEffect(player, stack)) {
            return;
        }
        if ("farmersdelight_drink".equals(adapter) && invokeFarmerDrink(player, stack)) {
            return;
        }
        if ("kaleidoscope_tavern_drink".equals(adapter) && invokeTavernDrink(player, stack)) {
            return;
        }
        for (FoodEffect effect : profile.effects()) {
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

    /** Calls a mod's own code-driven effect hook (Vinery's protected applyEffects(ItemStack, Level, LivingEntity)). */
    private static boolean invokeCodeEffect(Player player, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        try {
            for (Class<?> type = stack.getItem().getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
                try {
                    var method = type.getDeclaredMethod("applyEffects", ItemStack.class,
                            net.minecraft.world.level.Level.class, net.minecraft.world.entity.LivingEntity.class);
                    method.setAccessible(true);
                    method.invoke(stack.getItem(), stack.copy(), player.level(), player);
                    return true;
                } catch (NoSuchMethodException next) {
                    // keep walking up the hierarchy
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** Calls Farmer's Delight's public affectConsumer hook (milk bottle, melon juice, hot cocoa). */
    private static boolean invokeFarmerDrink(Player player, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        try {
            var method = stack.getItem().getClass().getMethod("affectConsumer", ItemStack.class,
                    net.minecraft.world.level.Level.class, LivingEntity.class);
            method.setAccessible(true);
            method.invoke(stack.getItem(), stack.copy(), player.level(), player);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Calls Kaleidoscope Tavern's protected addDrinkEffect hook so brew-level effects are applied normally. */
    private static boolean invokeTavernDrink(Player player, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        try {
            for (Class<?> type = stack.getItem().getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
                try {
                    var method = type.getDeclaredMethod("addDrinkEffect", ItemStack.class,
                            net.minecraft.world.level.Level.class, LivingEntity.class);
                    method.setAccessible(true);
                    method.invoke(stack.getItem(), stack.copy(), player.level(), player);
                    return true;
                } catch (NoSuchMethodException next) {
                    // keep walking up the hierarchy
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
    /** Builds the container stack to hand back after eating, or EMPTY when there is none. */
    public static ItemStack containerOf(FoodProfile profile) {
        if (profile.containerItemId() == null || profile.containerItemId().isBlank()) {
            return ItemStack.EMPTY;
        }
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(profile.containerItemId()));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }
}