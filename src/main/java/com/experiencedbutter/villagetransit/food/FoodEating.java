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
        player.getFoodData().eat(profile.nutrition(), profile.saturation());
        if (profile.hasCodeDrivenEffects()) {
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

    /** Builds the container stack to hand back after eating, or EMPTY when there is none. */
    public static ItemStack containerOf(FoodProfile profile) {
        if (profile.containerItemId() == null || profile.containerItemId().isBlank()) {
            return ItemStack.EMPTY;
        }
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(profile.containerItemId()));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }
}